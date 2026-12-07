/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.format.PlayerInputState;
import io.github.thexykril.reizo.core.playback.InputTrack;
import io.github.thexykril.reizo.fabric.capture.InputCapture;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The recorded player's keys and clicks for HUD widgets during a replay: keystrokes show the keys
 * they held, clicks per second count their clicks over the last second of replay time (so pausing,
 * seeking, speed and exports all show what the player did then). The viewer's own keys and clicks
 * do not count while a recording with inputs plays. Recordings made before inputs were recorded
 * leave the widgets live. Client thread only.
 */
public final class HudInputs {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo");

  private static InputTrack track;
  private static boolean reflectionFailed;
  private static Field keystrokesKeys;
  private static Method attackClicks;
  private static Method useClicks;

  private HudInputs() {}

  static void setTrack(InputTrack t) {
    track = t;
  }

  /** The running replay's inputs, or null. */
  public static InputTrack track() {
    return track;
  }

  /** Whether widgets show recorded inputs now: a replay with recorded inputs runs. */
  public static boolean active() {
    InputTrack t = track;
    return t != null && !t.isEmpty() && ReplayPlayback.isActive();
  }

  private static double nowMs() {
    ReplayServer server = ReplayPlayback.current();
    return server == null ? 0 : server.replayTimeMs();
  }

  private static long clockBase = Long.MIN_VALUE;
  private static double clockLastMs;

  /**
   * A millisecond clock for widgets that time things ({@link System#currentTimeMillis()}): in a
   * replay it runs with the replay's time, so a combo or a hit lasts as long as it did for the
   * player whether the replay is paused, sped up or exported slower than real time. A seek back
   * moves it an hour ahead, so what was shown before the seek expires instead of lingering. The
   * real clock outside a replay.
   */
  public static synchronized long millis(long realMillis) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null) {
      clockBase = Long.MIN_VALUE;
      return realMillis;
    }
    double now = server.replayTimeMs();
    if (clockBase == Long.MIN_VALUE) {
      clockBase = realMillis - (long) now;
    } else if (now < clockLastMs) {
      clockBase += (long) (clockLastMs - now) + 3_600_000L;
    }
    clockLastMs = now;
    return clockBase + (long) now;
  }

  /**
   * Sets a reach widget to the recorded player's last hit: calls {@code show} with the reach and
   * returns the {@link #millis} time of that hit, or returns {@code Long.MIN_VALUE} and shows
   * nothing when there was none.
   */
  public static long lastReach(java.util.function.Consumer<Float> show) {
    double now = nowMs();
    int i = track.lastReach(now);
    if (i < 0) {
      return Long.MIN_VALUE;
    }
    show.accept(track.attackReach(i));
    return millis(System.currentTimeMillis()) - Math.round(now - track.attackTimeMs(i));
  }

  /** Whether a key binding is down: the recorded state in a replay, else {@code live}. */
  public static boolean isDown(KeyMapping key, boolean live) {
    if (!active()) {
      return live;
    }
    int bit = InputCapture.bit(Minecraft.getInstance(), key);
    return bit != 0 && (track.held(nowMs()) & bit) != 0;
  }

  /**
   * Replaces a widget's list of click times ({@link System#nanoTime()} stamps) with the recorded
   * clicks of the last second, placed as far before {@code nowNanos} as they were before the
   * replay's current time.
   */
  public static void fillClicks(List<Long> clicks, int button, long nowNanos) {
    if (clicks == null) {
      return;
    }
    double now = nowMs();
    int[] times = track.clicks(button, now, InputTrack.CPS_WINDOW_MS);
    clicks.clear();
    for (int t : times) {
      clicks.add(nowNanos - Math.round((now - t) * 1_000_000d));
    }
  }

  /** The {@link System#nanoTime()} stamp of the last recorded click, or {@code fallback}. */
  public static long lastClickNanos(long nowNanos, long fallback) {
    double now = nowMs();
    int[] a = track.clicks(PlayerInputState.ATTACK, now, InputTrack.CPS_WINDOW_MS * 60);
    int[] u = track.clicks(PlayerInputState.USE, now, InputTrack.CPS_WINDOW_MS * 60);
    int last = Math.max(a.length > 0 ? a[a.length - 1] : -1, u.length > 0 ? u[u.length - 1] : -1);
    return last < 0 ? fallback : nowNanos - Math.round((now - last) * 1_000_000d);
  }

  /**
   * Fills a keystrokes widget's click lists (its private key state, read by reflection because
   * its type is not visible) with the recorded clicks.
   */
  @SuppressWarnings("unchecked")
  public static void fillKeystrokes(Object hud, long nowNanos) {
    if (reflectionFailed) {
      return;
    }
    try {
      if (keystrokesKeys == null) {
        Field f = hud.getClass().getDeclaredField("keys");
        f.setAccessible(true);
        Class<?> state = f.getType();
        Method a = state.getMethod("getAttackClicks");
        Method u = state.getMethod("getUseClicks");
        a.setAccessible(true);
        u.setAccessible(true);
        attackClicks = a;
        useClicks = u;
        keystrokesKeys = f;
      }
      Object keys = keystrokesKeys.get(hud);
      if (keys == null) {
        return;
      }
      fillClicks((List<Long>) attackClicks.invoke(keys), PlayerInputState.ATTACK, nowNanos);
      fillClicks((List<Long>) useClicks.invoke(keys), PlayerInputState.USE, nowNanos);
    } catch (ReflectiveOperationException | RuntimeException e) {
      reflectionFailed = true;
      LOGGER.warn("Keystrokes widget changed shape; its clicks stay live in replays", e);
    }
  }
}
