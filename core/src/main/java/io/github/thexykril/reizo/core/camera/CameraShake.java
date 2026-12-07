/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

/**
 * Hand-held camera shake (ADR 0028): a slow, smooth wander of the camera's angles, as if someone
 * held it. A function of replay time only, so the preview and every export of the same moment shake
 * the same way, at any frame rate.
 */
public final class CameraShake {
  /** Largest yaw, pitch and roll swing at full strength, in degrees. */
  private static final double YAW = 1.6;

  private static final double PITCH = 1.2;
  private static final double ROLL = 0.8;

  private CameraShake() {}

  /**
   * The shake at a replay time as {yaw, pitch, roll} offsets in degrees.
   *
   * @param amount strength, 0 (none) to 1
   */
  public static double[] at(long timeMs, double amount) {
    if (!(amount > 0)) {
      return new double[3];
    }
    double a = Math.min(1, amount);
    double t = timeMs / 1000.0;
    return new double[] {
      a * YAW * wander(t, 0.37, 0.91, 1.73, 0.0),
      a * PITCH * wander(t, 0.43, 1.07, 2.11, 1.3),
      a * ROLL * wander(t, 0.29, 0.83, 1.51, 2.7)
    };
  }

  /**
   * Smooth noise in about [-1, 1]: three sines at frequencies (Hz) that never line up, so the
   * pattern does not visibly repeat.
   */
  private static double wander(double t, double f1, double f2, double f3, double phase) {
    double tau = 2 * Math.PI;
    return 0.55 * Math.sin(tau * f1 * t + phase)
        + 0.3 * Math.sin(tau * f2 * t + phase * 1.7)
        + 0.15 * Math.sin(tau * f3 * t + phase * 2.3);
  }
}
