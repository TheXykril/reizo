/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

/**
 * The glide at the end of a shot that has {@link CameraShot#smoothOutMs()} (ADR 0026): over the
 * shot's last part the camera moves from the shot's own view to the view of whatever films next,
 * arriving exactly where the shot ends, so the cut lands on the same picture. It adds no time and
 * depends only on the replay time, so playback, seeks and exports show the same frames.
 */
public final class ShotBlend {
  private ShotBlend() {}

  /**
   * How far the glide out of {@code shot} is at {@code timeMs}: eased from 0 where it starts to 1
   * where the shot ends; NaN outside the glide (or for no shot, or one that cuts).
   */
  public static double amount(CameraShot shot, long timeMs) {
    if (shot == null) {
      return Double.NaN;
    }
    long glide = shot.smoothOutEffectiveMs();
    long start = shot.endMs() - glide;
    if (glide <= 0 || timeMs < start || timeMs >= shot.endMs()) {
      return Double.NaN;
    }
    return ease((timeMs - start) / (double) glide);
  }

  /** The pose {@code t} of the way from {@code a} to {@code b}: x, y, z, yaw, pitch. */
  public static double[] between(double[] a, double[] b, double t) {
    return new double[] {
      lerp(a[0], b[0], t),
      lerp(a[1], b[1], t),
      lerp(a[2], b[2], t),
      lerpAngle(a[3], b[3], t),
      lerp(a[4], b[4], t)
    };
  }

  /** Ease in and out (cubic): slow off the old view, slow onto the new one. */
  static double ease(double t) {
    return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
  }

  /** Between two values. */
  public static double lerp(double a, double b, double t) {
    return a + (b - a) * t;
  }

  /** Between two angles in degrees the short way round. */
  static double lerpAngle(double a, double b, double t) {
    double d = ((b - a) % 360 + 540) % 360 - 180;
    return a + d * t;
  }
}
