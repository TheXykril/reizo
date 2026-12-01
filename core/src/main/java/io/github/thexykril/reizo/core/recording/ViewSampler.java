/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.recording;

import io.github.thexykril.reizo.core.format.PlayerViewState;

/**
 * Decides which rendered frames' views to record: those that changed, at most one every {@link
 * #MIN_INTERVAL_NANOS} (a perspective change is always written). Every frame is offered, so a
 * change held back is written on a later frame.
 */
public final class ViewSampler {
  /** About 125 samples a second at most: finer than a tick, small on disk. */
  public static final long MIN_INTERVAL_NANOS = 8_000_000L;

  private static final float ANGLE_EPSILON = 0.001f;
  private static final float FOV_EPSILON = 0.01f;

  private PlayerViewState last;
  private long lastNanos;

  /** Returns the state to record for this frame, or null. */
  public PlayerViewState sample(long nanos, PlayerViewState now) {
    if (last != null) {
      boolean perspectiveChanged = now.perspective() != last.perspective();
      if (!perspectiveChanged && nanos - lastNanos < MIN_INTERVAL_NANOS) {
        return null;
      }
      if (!perspectiveChanged
          && Math.abs(now.yRot() - last.yRot()) < ANGLE_EPSILON
          && Math.abs(now.xRot() - last.xRot()) < ANGLE_EPSILON
          && Math.abs(now.fov() - last.fov()) < FOV_EPSILON) {
        return null;
      }
    }
    last = now;
    lastNanos = nanos;
    return now;
  }

  /** Writes the next frame whatever it shows (a new recording or segment starts). */
  public void reset() {
    last = null;
  }
}
