/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

/**
 * Converts between Minecraft's field of view (vertical, in degrees) and the focal length a
 * full-frame camera (24 mm tall sensor) would need for the same picture (ADR 0031).
 */
public final class Lens {
  /** Height of a full-frame sensor in millimetres. */
  public static final double SENSOR_MM = 24;

  /** Focal lengths offered as presets, in millimetres. */
  public static final int[] PRESETS = {14, 24, 35, 50, 85, 135};

  private Lens() {}

  /** The focal length in millimetres for a vertical field of view in degrees. */
  public static double mmOf(double fovDegrees) {
    double f = Math.max(1, Math.min(179, fovDegrees));
    return SENSOR_MM / 2 / Math.tan(Math.toRadians(f) / 2);
  }

  /** The vertical field of view in degrees for a focal length in millimetres. */
  public static double fovOf(double mm) {
    return Math.toDegrees(2 * Math.atan(SENSOR_MM / 2 / Math.max(0.5, mm)));
  }
}
