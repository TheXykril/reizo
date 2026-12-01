/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.LocalPlayerState;
import io.github.thexykril.reizo.core.format.PlayerViewState;
import java.util.ArrayList;
import java.util.List;

/**
 * The recorded player's view over time, for looking through their eyes exactly as they did: the
 * position from the per-tick {@link FrameType#LOCAL_PLAYER} samples and the look, field of view and
 * perspective from the per-frame {@link FrameType#PLAYER_VIEW} samples. Recordings made before the
 * view was recorded only have the ticks; their look comes from those.
 *
 * <p>Samples are only written when something changed, so a gap between two samples means the value
 * held still: it moves only over the last tick (or frame) before the next sample, the way the
 * player saw it.
 */
public final class ViewTrack {
  /** One tick: the game moves the player once per 50 ms and draws the frames in between. */
  private static final double TICK_MS = 50;

  /** About one rendered frame: a view sample is reached over this. */
  private static final double FRAME_MS = 16;

  /** A move further than this in one tick is a teleport: shown at once, not glided. */
  private static final double TELEPORT_BLOCKS = 8;

  private final int[] tickTime;
  private final double[] x;
  private final double[] y;
  private final double[] z;
  private final float[] tickYaw;
  private final float[] tickPitch;

  private final int[] viewTime;
  private final float[] viewYaw;
  private final float[] viewPitch;
  private final float[] viewFov;
  private final byte[] perspective;
  private Float baseFov;

  private ViewTrack(
      List<LocalPlayerState> ticks,
      List<Integer> tickTimes,
      List<PlayerViewState> views,
      List<Integer> viewTimes) {
    int n = ticks.size();
    tickTime = new int[n];
    x = new double[n];
    y = new double[n];
    z = new double[n];
    tickYaw = new float[n];
    tickPitch = new float[n];
    for (int i = 0; i < n; i++) {
      LocalPlayerState s = ticks.get(i);
      tickTime[i] = tickTimes.get(i);
      x[i] = s.x();
      y[i] = s.y();
      z[i] = s.z();
      tickYaw[i] = s.yRot();
      tickPitch[i] = s.xRot();
    }
    int m = views.size();
    viewTime = new int[m];
    viewYaw = new float[m];
    viewPitch = new float[m];
    viewFov = new float[m];
    perspective = new byte[m];
    for (int i = 0; i < m; i++) {
      PlayerViewState v = views.get(i);
      viewTime[i] = viewTimes.get(i);
      viewYaw[i] = v.yRot();
      viewPitch[i] = v.xRot();
      viewFov[i] = v.fov();
      perspective[i] = (byte) v.perspective();
    }
  }

  /**
   * Collects the samples from a recording's frames, in stream order. Unreadable ones are skipped.
   */
  public static ViewTrack of(List<Frame> frames) {
    List<LocalPlayerState> ticks = new ArrayList<>();
    List<Integer> tickTimes = new ArrayList<>();
    List<PlayerViewState> views = new ArrayList<>();
    List<Integer> viewTimes = new ArrayList<>();
    for (Frame f : frames) {
      try {
        if (f.type() == FrameType.LOCAL_PLAYER) {
          ticks.add(LocalPlayerState.decode(f.payload()));
          tickTimes.add(f.timeMs());
        } else if (f.type() == FrameType.PLAYER_VIEW) {
          views.add(PlayerViewState.decode(f.payload()));
          viewTimes.add(f.timeMs());
        }
      } catch (FormatException e) {
        // skipped: the rest of the track still works
      }
    }
    return new ViewTrack(ticks, tickTimes, views, viewTimes);
  }

  /** True when the recording has per-frame view samples (made by a Reizo that records them). */
  public boolean hasView() {
    return viewTime.length > 0;
  }

  /** The player's position (feet) at a time, or null before the first sample. */
  public double[] position(double timeMs) {
    int i = indexAt(tickTime, timeMs);
    if (i < 0) {
      return null;
    }
    if (i == tickTime.length - 1) {
      return new double[] {x[i], y[i], z[i]};
    }
    int j = i + 1;
    double dx = x[j] - x[i];
    double dy = y[j] - y[i];
    double dz = z[j] - z[i];
    if (dx * dx + dy * dy + dz * dz > TELEPORT_BLOCKS * TELEPORT_BLOCKS) {
      return new double[] {x[i], y[i], z[i]};
    }
    double f = progress(tickTime[i], tickTime[j], timeMs, TICK_MS);
    return new double[] {x[i] + dx * f, y[i] + dy * f, z[i] + dz * f};
  }

  /** Where the player looked at a time, as {yaw, pitch}, or null before the first sample. */
  public float[] look(double timeMs) {
    if (hasView()) {
      int i = indexAt(viewTime, timeMs);
      if (i >= 0) {
        return lookBetween(viewTime, viewYaw, viewPitch, i, timeMs, FRAME_MS);
      }
    }
    int i = indexAt(tickTime, timeMs);
    return i < 0 ? null : lookBetween(tickTime, tickYaw, tickPitch, i, timeMs, TICK_MS);
  }

  /** The field of view the player saw at a time, in degrees, or NaN when not recorded. */
  public float fov(double timeMs) {
    int i = indexAt(viewTime, timeMs);
    if (i < 0) {
      return Float.NaN;
    }
    if (i == viewTime.length - 1) {
      return viewFov[i];
    }
    double f = progress(viewTime[i], viewTime[i + 1], timeMs, FRAME_MS);
    return (float) (viewFov[i] + (viewFov[i + 1] - viewFov[i]) * f);
  }

  /**
   * The player's usual field of view: the one held longest in the recording (to the degree), or NaN
   * when not recorded. A view much narrower than this is a zoom.
   */
  public float baseFov() {
    if (baseFov == null) {
      java.util.Map<Integer, Long> held = new java.util.HashMap<>();
      for (int i = 0; i < viewTime.length; i++) {
        long until = i + 1 < viewTime.length ? viewTime[i + 1] : viewTime[i] + (long) TICK_MS;
        held.merge(Math.round(viewFov[i]), Math.max(1, until - viewTime[i]), Long::sum);
      }
      baseFov =
          held.entrySet().stream()
              .max(java.util.Map.Entry.comparingByValue())
              .map(e -> (float) e.getKey())
              .orElse(Float.NaN);
    }
    return baseFov;
  }

  /**
   * How much a zoom narrows the view at a time, as a factor for the hand's field of view: 1 without
   * a zoom (sprinting, a speed effect or a drawn bow keep the hand as it is, as in the game), less
   * when the player zoomed in.
   */
  public float zoom(double timeMs) {
    float base = baseFov();
    float now = fov(timeMs);
    if (Float.isNaN(base) || Float.isNaN(now) || base <= 0) {
      return 1;
    }
    // A drawn bow narrows the view to 0.85 of it; only narrower than that is a zoom.
    return Math.min(1, now / base / 0.85f);
  }

  /** The perspective (a {@link PlayerViewState} constant) at a time, or -1 when not recorded. */
  public int perspective(double timeMs) {
    int i = indexAt(viewTime, timeMs);
    return i < 0 ? -1 : perspective[i];
  }

  private static float[] lookBetween(
      int[] times, float[] yaw, float[] pitch, int i, double timeMs, double window) {
    if (i == times.length - 1) {
      return new float[] {yaw[i], pitch[i]};
    }
    double f = progress(times[i], times[i + 1], timeMs, window);
    // Shortest way round, so a sample wrapped to -180..180 does not spin the view.
    double dYaw = wrapDegrees(yaw[i + 1] - yaw[i]);
    return new float[] {
      (float) (yaw[i] + dYaw * f), (float) (pitch[i] + (pitch[i + 1] - pitch[i]) * f)
    };
  }

  /** How far from sample a (0) to sample b (1) the value is: it holds, then moves over a window. */
  private static double progress(int a, int b, double timeMs, double window) {
    double start = Math.max(a, b - window);
    if (timeMs <= start || b <= start) {
      return timeMs >= b ? 1 : 0;
    }
    return Math.min(1, (timeMs - start) / (b - start));
  }

  /** Index of the last sample at or before the time, or -1. */
  private static int indexAt(int[] times, double timeMs) {
    int lo = 0;
    int hi = times.length - 1;
    int found = -1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      if (times[mid] <= timeMs) {
        found = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return found;
  }

  private static double wrapDegrees(double d) {
    d %= 360;
    if (d >= 180) {
      d -= 360;
    } else if (d < -180) {
      d += 360;
    }
    return d;
  }
}
