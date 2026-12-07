/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.PlayerAttackState;
import io.github.thexykril.reizo.core.format.PlayerInputState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The recorded player's keys and clicks over time, from the {@link FrameType#PLAYER_INPUT} samples,
 * for HUD widgets that show keystrokes and clicks per second in a replay, and their attacks ({@link
 * FrameType#PLAYER_ATTACK}) for the reach widget. A sample holds until the next one. Recordings
 * made before inputs were recorded have none ({@link #isEmpty()}, {@link #hasAttacks()}).
 */
public final class InputTrack {
  /** The window clicks per second count over. */
  public static final int CPS_WINDOW_MS = 1000;

  private static final InputTrack EMPTY =
      new InputTrack(new int[0], new int[0], new int[0], new int[0], new int[0], new float[0]);

  private final int[] time;
  private final int[] held;
  private final int[] attackClicks;
  private final int[] useClicks;
  private final int[] attackTime;
  private final float[] attackReach;

  private InputTrack(
      int[] time,
      int[] held,
      int[] attackClicks,
      int[] useClicks,
      int[] attackTime,
      float[] attackReach) {
    this.time = time;
    this.held = held;
    this.attackClicks = attackClicks;
    this.useClicks = useClicks;
    this.attackTime = attackTime;
    this.attackReach = attackReach;
  }

  /** A track without samples. */
  public static InputTrack empty() {
    return EMPTY;
  }

  /**
   * Collects the samples from a recording's frames, in stream order; unreadable ones are skipped.
   */
  public static InputTrack of(List<Frame> frames) {
    List<int[]> samples = new ArrayList<>();
    List<Integer> attacks = new ArrayList<>();
    List<Integer> uses = new ArrayList<>();
    // Frame times never decrease across a stream, so attacks stay in time order.
    List<Integer> hitTimes = new ArrayList<>();
    List<Float> hitReach = new ArrayList<>();
    for (Frame f : frames) {
      if (f.type() == FrameType.PLAYER_ATTACK) {
        try {
          float reach = PlayerAttackState.decode(f.payload()).reach();
          hitTimes.add(f.timeMs());
          hitReach.add(reach);
        } catch (FormatException e) {
          // skipped
        }
        continue;
      }
      if (f.type() != FrameType.PLAYER_INPUT) {
        continue;
      }
      try {
        PlayerInputState s = PlayerInputState.decode(f.payload());
        samples.add(new int[] {f.timeMs(), s.held()});
        if ((s.clicks() & PlayerInputState.ATTACK) != 0) {
          attacks.add(f.timeMs());
        }
        if ((s.clicks() & PlayerInputState.USE) != 0) {
          uses.add(f.timeMs());
        }
      } catch (FormatException e) {
        // skipped: the rest of the track still works
      }
    }
    // Stream order is time order within a recording; sort anyway so lookups can bisect.
    samples.sort((a, b) -> Integer.compare(a[0], b[0]));
    int[] t = new int[samples.size()];
    int[] h = new int[samples.size()];
    for (int i = 0; i < t.length; i++) {
      t[i] = samples.get(i)[0];
      h[i] = samples.get(i)[1];
    }
    int[] at = hitTimes.stream().mapToInt(Integer::intValue).toArray();
    float[] reach = new float[at.length];
    for (int i = 0; i < at.length; i++) {
      reach[i] = hitReach.get(i);
    }
    return new InputTrack(t, h, sorted(attacks), sorted(uses), at, reach);
  }

  private static int[] sorted(List<Integer> times) {
    int[] out = times.stream().mapToInt(Integer::intValue).toArray();
    Arrays.sort(out);
    return out;
  }

  /** True when the recording has no input samples (made before inputs were recorded). */
  public boolean isEmpty() {
    return time.length == 0;
  }

  /** True when the recording has attacks (made by a Reizo that records them). */
  public boolean hasAttacks() {
    return attackTime.length > 0;
  }

  /**
   * The index of the last attack with a known reach at or before a time, or -1. Read it with {@link
   * #attackTimeMs} and {@link #attackReach}.
   */
  public int lastReach(double timeMs) {
    for (int i = lastAtOrBefore(attackTime, timeMs); i >= 0; i--) {
      if (attackReach[i] > 0) {
        return i;
      }
    }
    return -1;
  }

  /** When attack {@code i} happened, in replay milliseconds. */
  public int attackTimeMs(int i) {
    return attackTime[i];
  }

  /** How far attack {@code i} reached, in blocks. */
  public float attackReach(int i) {
    return attackReach[i];
  }

  /** The keys held at a time (a {@link PlayerInputState} bit set), none before the first sample. */
  public int held(double timeMs) {
    int i = lastAtOrBefore(time, timeMs);
    return i < 0 ? 0 : held[i];
  }

  /**
   * The times of the clicks of a button ({@link PlayerInputState#ATTACK} or {@link
   * PlayerInputState#USE}) in {@code (timeMs - windowMs, timeMs]}, oldest first.
   */
  public int[] clicks(int button, double timeMs, int windowMs) {
    int[] all = button == PlayerInputState.USE ? useClicks : attackClicks;
    int to = lastAtOrBefore(all, timeMs) + 1;
    int from = lastAtOrBefore(all, timeMs - windowMs) + 1;
    return Arrays.copyOfRange(all, from, Math.max(from, to));
  }

  /** The index of the last value at or before {@code t}, or -1. */
  private static int lastAtOrBefore(int[] sorted, double t) {
    int lo = 0;
    int hi = sorted.length - 1;
    int found = -1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      if (sorted[mid] <= t) {
        found = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return found;
  }
}
