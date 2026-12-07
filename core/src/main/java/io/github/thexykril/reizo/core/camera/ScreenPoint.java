/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

/**
 * Where a point of the world shows in the picture of a camera (ADR 0032), for titles pinned to a
 * player. Minecraft's angles: yaw 0 looks to +z, yaw 90 to -x; pitch 90 looks down.
 */
public final class ScreenPoint {
  private ScreenPoint() {}

  /**
   * The point's place in the picture as {u, v, distance}: u from 0 (left) to 1 (right), v from 0
   * (top) to 1 (bottom), distance along the view in blocks. Null when the point is behind the
   * camera. Points outside the picture give values outside 0..1.
   *
   * @param fov vertical field of view in degrees
   * @param aspect picture width / height
   */
  public static double[] of(
      double camX,
      double camY,
      double camZ,
      double yaw,
      double pitch,
      double roll,
      double fov,
      double aspect,
      double x,
      double y,
      double z) {
    double ya = Math.toRadians(yaw);
    double pa = Math.toRadians(pitch);
    double fx = -Math.sin(ya) * Math.cos(pa);
    double fy = -Math.sin(pa);
    double fz = Math.cos(ya) * Math.cos(pa);
    double rx = -Math.cos(ya);
    double rz = -Math.sin(ya);
    // up = right x forward
    double ux = -rz * fy;
    double uy = rz * fx - rx * fz;
    double uz = rx * fy;
    double dx = x - camX;
    double dy = y - camY;
    double dz = z - camZ;
    double depth = dx * fx + dy * fy + dz * fz;
    if (depth <= 0.05) {
      return null;
    }
    double sx = dx * rx + dz * rz;
    double sy = dx * ux + dy * uy + dz * uz;
    // NaN (no roll set) counts as none.
    if (roll != 0 && Double.isFinite(roll)) {
      double r = Math.toRadians(roll);
      double c = Math.cos(r);
      double s = Math.sin(r);
      double nx = sx * c + sy * s;
      sy = -sx * s + sy * c;
      sx = nx;
    }
    double tan = Math.tan(Math.toRadians(Math.max(1, Math.min(179, fov))) / 2);
    double nx = sx / depth / (tan * aspect);
    double ny = sy / depth / tan;
    return new double[] {(nx + 1) / 2, (1 - ny) / 2, depth};
  }
}
