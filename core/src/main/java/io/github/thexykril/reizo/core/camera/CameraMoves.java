/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import java.util.ArrayList;
import java.util.List;

/**
 * Ready-made camera moves round a player (ADR 0028): each makes ordinary camera path keyframes,
 * aimed at the player, which can then be edited like any others.
 */
public final class CameraMoves {
  /** A camera move. */
  public enum Move {
    /** A full circle round the player. */
    ORBIT(8_000),
    /** Pushes in towards the player. */
    DOLLY_IN(4_000),
    /** Pulls back away from the player. */
    DOLLY_OUT(4_000),
    /** Pushes in while widening the lens, so the player stays the same size and the world warps. */
    DOLLY_ZOOM(4_000),
    /** Rises up and away, looking down at the player. */
    CRANE_UP(5_000),
    /** Sweeps past the player from ahead of them to behind them. */
    FLY_BY(4_000);

    /** How long the move lasts unless told otherwise. */
    public final long defaultMs;

    Move(long defaultMs) {
      this.defaultMs = defaultMs;
    }
  }

  private CameraMoves() {}

  /**
   * The keyframes of a move.
   *
   * @param subject the player's eye position
   * @param subjectYaw the player's facing (Minecraft yaw, degrees)
   * @param camera where the camera is now; moves start from it (orbit and fly-by keep its distance)
   * @param fov the camera's field of view now
   * @param aim the player as a keyframe aim ({@link CameraKeyframe#AIM_RECORDED} or a UUID)
   */
  public static List<CameraKeyframe> make(
      Move move,
      double[] subject,
      double subjectYaw,
      double[] camera,
      float fov,
      long startMs,
      long lengthMs,
      String aim,
      String aimName) {
    long len = Math.max(500, lengthMs);
    double dx = camera[0] - subject[0];
    double dz = camera[2] - subject[2];
    double flat = Math.hypot(dx, dz);
    double dist = Math.sqrt(flat * flat + Math.pow(camera[1] - subject[1], 2));
    List<CameraKeyframe> out = new ArrayList<>();
    switch (move) {
      case ORBIT -> {
        double radius = clamp(flat, 3, 14);
        double height = clamp(camera[1] - subject[1], -1, 8);
        double start = flat < 1e-3 ? Math.toRadians(subjectYaw + 180) : Math.atan2(dz, dx);
        int steps = 8;
        for (int k = 0; k <= steps; k++) {
          double a = start + 2 * Math.PI * k / steps;
          double[] p = {
            subject[0] + Math.cos(a) * radius,
            subject[1] + height,
            subject[2] + Math.sin(a) * radius
          };
          out.add(
              key(
                  startMs + len * k / steps,
                  p,
                  subject,
                  fov,
                  aim,
                  aimName,
                  CameraKeyframe.Ease.NONE,
                  CameraKeyframe.Curve.SMOOTH));
        }
      }
      case DOLLY_IN, DOLLY_OUT, DOLLY_ZOOM -> {
        double[] near = lerp(subject, camera, Math.max(0.35, 1.8 / Math.max(dist, 1e-3)));
        double[] far = lerp(subject, camera, 2.2);
        double[] to = move == Move.DOLLY_OUT ? far : near;
        float endFov = fov;
        if (move == Move.DOLLY_ZOOM) {
          // Keep the player the same size: tan(fov/2) * distance stays constant.
          double d1 = Math.max(dist, 1e-3);
          double d2 = Math.max(distance(to, subject), 1e-3);
          double half = Math.atan(Math.tan(Math.toRadians(fov / 2)) * d1 / d2);
          endFov = (float) clamp(Math.toDegrees(2 * half), 10, 150);
        }
        out.add(
            key(
                startMs,
                camera,
                subject,
                fov,
                aim,
                aimName,
                CameraKeyframe.Ease.IN_OUT,
                CameraKeyframe.Curve.LINEAR));
        out.add(
            key(
                startMs + len,
                to,
                subject,
                endFov,
                aim,
                aimName,
                CameraKeyframe.Ease.IN_OUT,
                CameraKeyframe.Curve.LINEAR));
      }
      case CRANE_UP -> {
        double[] back = flat < 1e-3 ? new double[] {0, 0} : new double[] {dx / flat, dz / flat};
        double[] top = {camera[0] + back[0] * 2, camera[1] + 6, camera[2] + back[1] * 2};
        out.add(
            key(
                startMs,
                camera,
                subject,
                fov,
                aim,
                aimName,
                CameraKeyframe.Ease.IN_OUT,
                CameraKeyframe.Curve.SMOOTH));
        out.add(
            key(
                startMs + len,
                top,
                subject,
                fov,
                aim,
                aimName,
                CameraKeyframe.Ease.IN_OUT,
                CameraKeyframe.Curve.SMOOTH));
      }
      case FLY_BY -> {
        double r = Math.toRadians(subjectYaw);
        double[] fwd = {-Math.sin(r), Math.cos(r)};
        double[] side = {Math.cos(r), Math.sin(r)}; // the player's left
        double off = clamp(flat, 2, 6);
        double reach = 10;
        double[] a = {
          subject[0] + fwd[0] * reach + side[0] * off,
          subject[1] + 1,
          subject[2] + fwd[1] * reach + side[1] * off
        };
        double[] b = {
          subject[0] - fwd[0] * reach + side[0] * off,
          subject[1] + 1,
          subject[2] - fwd[1] * reach + side[1] * off
        };
        out.add(
            key(
                startMs,
                a,
                subject,
                fov,
                aim,
                aimName,
                CameraKeyframe.Ease.NONE,
                CameraKeyframe.Curve.LINEAR));
        out.add(
            key(
                startMs + len,
                b,
                subject,
                fov,
                aim,
                aimName,
                CameraKeyframe.Ease.NONE,
                CameraKeyframe.Curve.LINEAR));
      }
    }
    return out;
  }

  /** A keyframe at {@code p} looking at {@code at}. */
  private static CameraKeyframe key(
      long t,
      double[] p,
      double[] at,
      float fov,
      String aim,
      String aimName,
      CameraKeyframe.Ease ease,
      CameraKeyframe.Curve curve) {
    double dx = at[0] - p[0];
    double dy = at[1] - p[1];
    double dz = at[2] - p[2];
    float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
    float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.hypot(dx, dz)));
    return new CameraKeyframe(
        t, p[0], p[1], p[2], yaw, pitch, 0, fov, curve, ease, 0, aim, aimName, 0);
  }

  private static double[] lerp(double[] a, double[] b, double t) {
    return new double[] {
      a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t
    };
  }

  private static double distance(double[] a, double[] b) {
    return Math.sqrt(
        Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2));
  }

  private static double clamp(double v, double lo, double hi) {
    return Math.max(lo, Math.min(hi, v));
  }
}
