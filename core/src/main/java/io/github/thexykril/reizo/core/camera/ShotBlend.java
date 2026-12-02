/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

/**
 * The glide into a shot that has {@link CameraShot#smoothInMs()} (ADR 0026). Fed once a frame with
 * the shot filming and the camera pose it gives; while a glide runs, it hands back a pose between
 * the last view before the shot and the shot's own, eased in and out.
 *
 * <p>A glide starts only when playback runs into the shot (the replay time moved on a little since
 * the last frame). A seek or a jump into the middle of a shot shows the shot as it is.
 */
public final class ShotBlend {
  /** Frames further apart than this in replay time are a seek, not playback. */
  static final long MAX_STEP_MS = 1_000;

  private String lastKey;
  private long lastMs = Long.MIN_VALUE;
  private double[] lastPose;
  private double lastFov = Double.NaN;

  private double[] fromPose;
  private double fromFov = Double.NaN;
  private long startMs;
  private long lengthMs;
  private double amount = 1;

  /**
   * The pose to show this frame.
   *
   * @param shot the shot filming now, or null for the live camera (never blended)
   * @param timeMs the replay time of this frame
   * @param pose x, y, z, yaw, pitch the camera has without the glide
   * @return the pose to use: {@code pose} itself when no glide runs
   */
  public double[] pose(CameraShot shot, long timeMs, double[] pose) {
    String key = keyOf(shot);
    boolean playedOn =
        lastMs != Long.MIN_VALUE && timeMs >= lastMs && timeMs - lastMs <= MAX_STEP_MS;
    if (!playedOn) {
      fromPose = null; // a seek: show the shot as it is
    } else if (key != null && !key.equals(lastKey)) {
      long glide = shot.smoothInEffectiveMs();
      if (glide > 0 && lastPose != null && timeMs - shot.startMs() < glide) {
        fromPose = lastPose;
        fromFov = lastFov;
        startMs = shot.startMs();
        lengthMs = glide;
      } else {
        fromPose = null;
      }
    } else if (key == null && lastKey != null) {
      fromPose = null; // back to the live camera
    }
    lastKey = key;
    lastMs = timeMs;
    double[] out = pose;
    amount = 1;
    if (fromPose != null) {
      double t = (timeMs - startMs) / (double) lengthMs;
      if (t >= 1 || t < 0) {
        fromPose = null;
      } else {
        amount = ease(t);
        out =
            new double[] {
              lerp(fromPose[0], pose[0], amount),
              lerp(fromPose[1], pose[1], amount),
              lerp(fromPose[2], pose[2], amount),
              lerpAngle(fromPose[3], pose[3], amount),
              lerp(fromPose[4], pose[4], amount)
            };
      }
    }
    lastPose = out.clone();
    return out;
  }

  /**
   * The field of view to show this frame, given the one the camera has without the glide. Uses the
   * glide's progress from the last {@link #pose} call.
   */
  public double fov(double fov) {
    double out = fov;
    if (fromPose != null && amount < 1 && !Double.isNaN(fromFov) && !Double.isNaN(fov)) {
      out = lerp(fromFov, fov, amount);
    }
    lastFov = out;
    return out;
  }

  /**
   * Whether a frame of {@code shot} at {@code timeMs} would be part of a glide, without counting it
   * as a frame.
   */
  public boolean gliding(CameraShot shot, long timeMs) {
    if (shot == null
        || lastMs == Long.MIN_VALUE
        || timeMs < lastMs
        || timeMs - lastMs > MAX_STEP_MS) {
      return false;
    }
    if (keyOf(shot).equals(lastKey)) {
      return fromPose != null && timeMs - startMs < lengthMs;
    }
    long glide = shot.smoothInEffectiveMs();
    return glide > 0 && lastPose != null && timeMs - shot.startMs() < glide;
  }

  private static String keyOf(CameraShot shot) {
    return shot == null ? null : shot.startMs() + "/" + shot.kind() + "/" + shot.target();
  }

  /** Whether a glide is under way. */
  public boolean active() {
    return fromPose != null && amount < 1;
  }

  /** Forgets everything, as at the start of a replay or after a world change. */
  public void reset() {
    lastKey = null;
    lastMs = Long.MIN_VALUE;
    lastPose = null;
    lastFov = Double.NaN;
    fromPose = null;
    amount = 1;
  }

  /** Ease in and out (cubic): slow off the old view, slow onto the new one. */
  static double ease(double t) {
    return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
  }

  private static double lerp(double a, double b, double t) {
    return a + (b - a) * t;
  }

  /** Between two angles in degrees the short way round. */
  static double lerpAngle(double a, double b, double t) {
    double d = ((b - a) % 360 + 540) % 360 - 180;
    return a + d * t;
  }
}
