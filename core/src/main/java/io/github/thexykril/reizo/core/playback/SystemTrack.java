/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.SystemState;
import java.util.ArrayList;
import java.util.List;

/**
 * The recording computer's memory use and battery over time, from {@link FrameType#PLAYER_SYSTEM}
 * samples, for the memory and battery HUD widgets in a replay. A sample holds until the next one.
 */
public final class SystemTrack {
  private final int[] time;
  private final SystemState[] states;

  private SystemTrack(int[] time, SystemState[] states) {
    this.time = time;
    this.states = states;
  }

  /**
   * Collects the samples from a recording's frames, in stream order; unreadable ones are skipped.
   */
  public static SystemTrack of(List<Frame> frames) {
    List<Integer> times = new ArrayList<>();
    List<SystemState> states = new ArrayList<>();
    for (Frame f : frames) {
      if (f.type() != FrameType.PLAYER_SYSTEM) {
        continue;
      }
      try {
        states.add(SystemState.decode(f.payload()));
        times.add(f.timeMs());
      } catch (FormatException e) {
        // skipped
      }
    }
    return new SystemTrack(
        times.stream().mapToInt(Integer::intValue).toArray(), states.toArray(new SystemState[0]));
  }

  /** True when the recording has no samples (made before they were recorded). */
  public boolean isEmpty() {
    return time.length == 0;
  }

  /** The state at a time: the last sample at or before it, else the first; null without samples. */
  public SystemState at(double timeMs) {
    if (time.length == 0) {
      return null;
    }
    int lo = 0;
    int hi = time.length - 1;
    int found = 0;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      if (time[mid] <= timeMs) {
        found = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return states[found];
  }
}
