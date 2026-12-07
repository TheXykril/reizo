/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.thexykril.reizo.core.timeline.Sequence;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import io.github.thexykril.reizo.fabric.ui.EditorView;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * Makes the clip pictures for parts of the replay nobody has played yet (ADR 0022). While the
 * editor sits paused and untouched, it quietly steps the replay through the clips' missing
 * seconds, pictures each, and goes back to where the playhead was. The editor covers the viewer
 * with the picture it showed before, so nothing seems to move. Any click, key or scroll stops it at
 * once and puts the playhead back.
 */
public final class FilmstripFill {
  /** How long the editor must sit untouched before the fill starts. */
  static final long IDLE_NANOS = 1_500_000_000L;

  /** Frames drawn after a seek lands before its picture is taken (chunks catch up). */
  static final int SETTLE_FRAMES = 4;

  /** Off in tests that measure the playhead; on by default. */
  private static volatile boolean enabled = !Boolean.getBoolean("reizo.noFilmstripFill");

  private static long lastTouchNanos = System.nanoTime();
  private static boolean active;
  private static long home = -1;
  /** The time a stopped fill seeks back to, until that seek lands; -1 when not returning. */
  private static volatile long returningTo = -1;
  private static long returnNanos;
  /** When the editor last drew the cover over the viewer; for tests. */
  private static volatile long coverDrawnNanos;
  private static long startNanos;
  private static long seekNanos;
  private static final java.util.Set<Long> attempted = new java.util.HashSet<>();
  private static String replay;
  private static long nextStep = -1;
  private static long target = -1;
  private static int settled;
  private static int made;

  private static volatile byte[] cover;
  private static final AtomicInteger coverVersion = new AtomicInteger();
  private static volatile boolean coverPending;

  private FilmstripFill() {}

  public static void setEnabled(boolean on) {
    enabled = on;
    if (!on) {
      stop();
    }
  }

  /** The user did something: stop and put the playhead back. */
  public static void touch() {
    lastTouchNanos = System.nanoTime();
    stop();
  }

  /**
   * The replay time to show on the playhead and time bars: while the fill steps the replay through
   * other seconds, the time the user left it at, so the bars do not race to the end and back.
   */
  public static long shownTime(ReplayServer server) {
    long h = home;
    if (active && h >= 0) {
      return h;
    }
    long back = returningTo;
    return back >= 0 ? back : server.replayTimeMs();
  }

  /**
   * Whether world sounds are muted: while the fill steps through the replay and until its seek
   * back lands, so the seconds it pictures are not heard.
   */
  public static boolean quiet() {
    return active || returningTo >= 0;
  }

  /** The editor drew the cover over the viewer this frame. */
  public static void coverDrawn() {
    coverDrawnNanos = System.nanoTime();
  }

  /** Whether the editor has drawn the cover since the running fill started; for tests. */
  public static boolean coverShownSinceStart() {
    return active && coverDrawnNanos - startNanos > 0;
  }

  /** Whether the fill is running (the editor shows its cover and a note). */
  public static boolean active() {
    return active;
  }

  /** Pictures made by the fill since the editor opened; for tests. */
  public static int made() {
    return made;
  }

  /** The picture shown over the viewer while the fill runs (PNG), or null. */
  public static byte[] cover() {
    return active ? cover : null;
  }

  public static int coverVersion() {
    return coverVersion.get();
  }

  /** Called every frame right after the world is drawn. */
  public static void afterWorld(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null) {
      active = false;
      returningTo = -1;
      return;
    }
    long back = returningTo;
    if (back >= 0
        && (Math.abs(server.replayTimeMs() - back) <= 60
            || System.nanoTime() - returnNanos > 3_000_000_000L)) {
      returningTo = -1;
    }
    String id = String.valueOf(ReplayPlayback.metadata() == null ? null : ReplayPlayback.metadata().id);
    if (!id.equals(replay)) {
      replay = id;
      attempted.clear();
      made = 0;
    }
    boolean editor = mc.screen instanceof EditorView;
    if (!editor || ExportSession.isExporting() || server.clock().isRunning()) {
      if (active) {
        stop();
      }
      if (!editor) {
        lastTouchNanos = System.nanoTime();
      }
      return;
    }
    if (!enabled || mc.level == null || server.isReconfiguring()) {
      return;
    }
    if (!active) {
      if (System.nanoTime() - lastTouchNanos < IDLE_NANOS || nextMissing(server) < 0) {
        return;
      }
      start(mc, server);
      return;
    }
    if (coverPending || ClipThumbnails.busy()) {
      return;
    }
    if (target >= 0) {
      if (Math.abs(server.replayTimeMs() - target) > 60) {
        // The seek has not landed yet; give up on this second if it never does.
        if (System.nanoTime() - seekNanos > 3_000_000_000L) {
          target = -1;
        }
        return;
      }
      if (++settled < SETTLE_FRAMES) {
        return;
      }
      if (ClipThumbnails.captureNow(mc, target / ClipThumbnails.STEP_MS)) {
        made++;
        target = -1;
      }
      return;
    }
    long next = nextMissing(server);
    if (next < 0) {
      stop();
      return;
    }
    target = next;
    settled = 0;
    seekNanos = System.nanoTime();
    attempted.add(nextStep);
    ReplayPlayback.seekTo(target);
  }

  private static void start(Minecraft mc, ReplayServer server) {
    active = true;
    startNanos = System.nanoTime();
    home = server.replayTimeMs();
    // The camera stays as the user left it, as it does when they play the replay.
    target = -1;
    coverPending = true;
    Screenshot.takeScreenshot(mc.getMainRenderTarget(), FilmstripFill::storeCover);
  }

  private static void storeCover(NativeImage image) {
    int w;
    int h;
    int[] abgr;
    try (image) {
      w = image.getWidth();
      h = image.getHeight();
      abgr = image.getPixelsABGR();
    }
    CompletableFuture.runAsync(
        () -> {
          try {
            cover = ClipThumbnails.encode(abgr, w, h, BlendPreview.WIDTH);
            coverVersion.incrementAndGet();
          } catch (IOException | RuntimeException e) {
            cover = null;
          } finally {
            coverPending = false;
          }
        });
  }

  /** Stops the fill and puts the playhead back. */
  public static void stop() {
    if (!active) {
      return;
    }
    active = false;
    target = -1;
    if (home >= 0 && ReplayPlayback.current() != null) {
      returnNanos = System.nanoTime();
      returningTo = home;
      ReplayPlayback.seekTo(home);
    }
    home = -1;
  }

  /**
   * The middle of the first second inside the clips without a picture, or -1. Seconds near the
   * playhead come first, so the clips in view fill first.
   */
  static long nextMissing(ReplayServer server) {
    Sequence seq = ReplayEditor.sequence();
    long duration = server.script().durationMs();
    long step = ClipThumbnails.STEP_MS;
    long from = Math.max(0, server.replayTimeMs() / step);
    long last = Math.max(0, (duration - 1) / step);
    long best = -1;
    long bestDistance = Long.MAX_VALUE;
    for (long s = 0; s <= last; s++) {
      if (ClipThumbnails.has(s) || attempted.contains(s)) {
        continue;
      }
      long mid = Math.min(duration - 1, s * step + step / 2);
      if (!seq.isEmpty() && !inClips(seq, mid)) {
        continue;
      }
      long distance = Math.abs(s - from);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = Math.max(server.script().startMs(), mid);
        nextStep = s;
      }
    }
    return best;
  }

  private static boolean inClips(Sequence seq, long replayMs) {
    for (int i = 0; i < seq.size(); i++) {
      Sequence.Clip c = seq.clip(i);
      if (replayMs >= c.inMs() && replayMs < c.outMs()) {
        return true;
      }
    }
    return false;
  }
}
