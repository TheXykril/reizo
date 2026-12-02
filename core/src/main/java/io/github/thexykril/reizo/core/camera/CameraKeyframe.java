/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import java.util.Objects;

/**
 * A camera pose at a replay time. {@code curve} and {@code ease} shape the move from this keyframe
 * to the next one; {@link Curve#PATH} and {@link Ease#PATH} use the path's own settings. {@code
 * smoothOutMs} is how long the camera glides onto the path when the path takes over from another
 * camera (a shot ends) during this keyframe's stretch (ADR 0026); 0 cuts.
 */
public record CameraKeyframe(
    long timeMs,
    double x,
    double y,
    double z,
    float yaw,
    float pitch,
    float roll,
    float fov,
    Curve curve,
    Ease ease,
    long smoothOutMs) {

  public static final float DEFAULT_FOV = 70f;

  /** The shape of the move to the next keyframe. */
  public enum Curve {
    /** The path's setting. */
    PATH,
    /** A smooth spline through the neighbouring keyframes. */
    SMOOTH,
    /** A straight line. */
    LINEAR,
    /** Stay here until the next keyframe, then jump (a cut). */
    HOLD
  }

  /** The timing of the move to the next keyframe. */
  public enum Ease {
    /** The path's setting. */
    PATH,
    /** Constant speed. */
    NONE,
    /** Starts slow. */
    IN,
    /** Ends slow. */
    OUT,
    /** Starts and ends slow. */
    IN_OUT;

    /** Applies this easing to a segment fraction in [0, 1]. PATH is treated as NONE. */
    public double apply(double t) {
      return switch (this) {
        case IN -> t * t * t;
        case OUT -> 1 - Math.pow(1 - t, 3);
        case IN_OUT -> t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
        default -> t;
      };
    }
  }

  public CameraKeyframe {
    if (timeMs < 0) {
      throw new IllegalArgumentException("timeMs < 0");
    }
    if (!(fov > 1 && fov < 179)) {
      throw new IllegalArgumentException("fov out of range: " + fov);
    }
    curve = Objects.requireNonNullElse(curve, Curve.PATH);
    ease = Objects.requireNonNullElse(ease, Ease.PATH);
    smoothOutMs = Math.max(0, Math.min(CameraShot.MAX_SMOOTH_MS, smoothOutMs));
  }

  /** A keyframe with its own motion that cuts onto the path. */
  public CameraKeyframe(
      long timeMs,
      double x,
      double y,
      double z,
      float yaw,
      float pitch,
      float roll,
      float fov,
      Curve curve,
      Ease ease) {
    this(timeMs, x, y, z, yaw, pitch, roll, fov, curve, ease, 0);
  }

  /** A keyframe that follows the path's curve and easing. */
  public CameraKeyframe(
      long timeMs, double x, double y, double z, float yaw, float pitch, float roll, float fov) {
    this(timeMs, x, y, z, yaw, pitch, roll, fov, Curve.PATH, Ease.PATH);
  }

  /** The same pose and motion at another time. */
  public CameraKeyframe at(long newTimeMs) {
    return new CameraKeyframe(newTimeMs, x, y, z, yaw, pitch, roll, fov, curve, ease, smoothOutMs);
  }

  /** The same pose with another motion to the next keyframe. */
  public CameraKeyframe withMotion(Curve newCurve, Ease newEase) {
    return new CameraKeyframe(
        timeMs, x, y, z, yaw, pitch, roll, fov, newCurve, newEase, smoothOutMs);
  }

  /** The same keyframe gliding onto the path over {@code ms} (0 cuts). */
  public CameraKeyframe withSmoothOut(long ms) {
    return new CameraKeyframe(timeMs, x, y, z, yaw, pitch, roll, fov, curve, ease, ms);
  }

  /** Another pose at the same time, keeping this keyframe's motion. */
  public CameraKeyframe withPose(
      double nx, double ny, double nz, float nyaw, float npitch, float nroll, float nfov) {
    return new CameraKeyframe(
        timeMs, nx, ny, nz, nyaw, npitch, nroll, nfov, curve, ease, smoothOutMs);
  }
}
