/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.PlayerScreenState;
import java.util.ArrayList;
import java.util.List;

/**
 * The recorded mouse over an open inventory or container screen, smooth between samples. The mouse
 * is sampled once a tick and written only when it moved, so drawing each sample as it arrives made
 * the pointer (and the hovered slot) step 20 times a second. Here it glides: a sample that follows
 * a gap was still at the previous position one tick earlier (else that tick would have been
 * written), so the move is spread over that last tick only.
 */
public final class ScreenMouseTrack {
  private static final double TICK_MS = 50;

  private final int[] time;
  private final float[] x;
  private final float[] y;
  private final PlayerScreenState[] screen;

  private ScreenMouseTrack(List<Integer> t, List<PlayerScreenState> s) {
    int n = t.size();
    time = new int[n];
    x = new float[n];
    y = new float[n];
    screen = new PlayerScreenState[n];
    for (int i = 0; i < n; i++) {
      time[i] = t.get(i);
      screen[i] = s.get(i);
      x[i] = s.get(i).mouseX();
      y[i] = s.get(i).mouseY();
    }
  }

  /** The screen samples of a script's timeline. */
  public static ScreenMouseTrack of(List<ReplayScript.Entry> timeline) {
    List<Integer> times = new ArrayList<>();
    List<PlayerScreenState> states = new ArrayList<>();
    for (ReplayScript.Entry e : timeline) {
      if (e.kind() != ReplayScript.Kind.PLAYER_SCREEN) {
        continue;
      }
      try {
        PlayerScreenState s = PlayerScreenState.decode(e.bytes());
        // A server switch can restart the times; keep them in order.
        if (!times.isEmpty() && e.timeMs() < times.get(times.size() - 1)) {
          continue;
        }
        times.add(e.timeMs());
        states.add(s);
      } catch (FormatException ignored) {
        // Playback skips it too.
      }
    }
    return new ScreenMouseTrack(times, states);
  }

  /** Samples in the track. */
  public int size() {
    return time.length;
  }

  /**
   * The mouse at a replay time as {x, y} window fractions, or null when no sample is due yet. Moves
   * between two samples of the same open screen are smooth; a new screen starts where it was.
   */
  public float[] at(double timeMs) {
    int i = indexAt(timeMs);
    if (i < 0) {
      return null;
    }
    if (i + 1 < time.length
        && screen[i].open()
        && screen[i + 1].open()
        && screen[i + 1].sameScreen(screen[i])) {
      double end = time[i + 1];
      double start = Math.max(time[i], end - TICK_MS);
      if (timeMs > start) {
        float f = (float) Math.min(1, (timeMs - start) / (end - start));
        return new float[] {x[i] + (x[i + 1] - x[i]) * f, y[i] + (y[i + 1] - y[i]) * f};
      }
    }
    return new float[] {x[i], y[i]};
  }

  /** The last sample at or before a time, or -1. */
  private int indexAt(double timeMs) {
    int lo = 0;
    int hi = time.length - 1;
    int found = -1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      if (time[mid] <= timeMs) {
        found = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return found;
  }
}
