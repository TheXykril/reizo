/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.camera.CameraPath;
import io.github.thexykril.reizo.core.camera.ScreenPoint;
import io.github.thexykril.reizo.fabric.compat.Compat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Moves camera path keyframes by dragging their gizmos in the editor's viewer (ADR 0035): along
 * the ground (the keyframe's height stays), or up and down with Shift. One undo step per drag.
 * Only the position changes; the keyframe keeps its angles, time and the rest. Client thread only.
 */
public final class PathDrag {
  /** How near the cursor must be to a keyframe's gizmo, in picture pixels. */
  public static final double PICK_PX = 14;

  /** Farthest a drag moves a keyframe from the camera, in blocks. */
  private static final double MAX_DISTANCE = 256;

  private static CameraKeyframe dragged;

  /** The hit point's offset from the keyframe, so it does not jump to the cursor. */
  private static Vec3 grab = Vec3.ZERO;

  private static boolean vertical;

  private PathDrag() {}

  /** Time of the keyframe being dragged, or -1. */
  public static long draggedTime() {
    return dragged == null ? -1 : dragged.timeMs();
  }

  public static boolean active() {
    return dragged != null;
  }

  /**
   * The keyframe whose gizmo is at a point of the picture ({@code u}, {@code v} as fractions;
   * {@code widthPx} x {@code heightPx} its size), or null. Only while the path shows.
   */
  public static CameraKeyframe at(Minecraft mc, double u, double v, double widthPx, double heightPx) {
    ReplayServer server = ReplayPlayback.current();
    double[] pose = Compat.cameraPose(mc);
    if (server == null || pose == null || !PathVisualizer.isVisible() || heightPx <= 0) {
      return null;
    }
    CameraPath path = ReplayEditor.pathHere(server);
    float fov = ReplayEditor.fovNow();
    if (Float.isNaN(fov)) {
      fov = mc.options.fov().get().floatValue();
    }
    CameraKeyframe best = null;
    double bestPx = PICK_PX;
    for (CameraKeyframe k : path.keyframes()) {
      double[] p =
          ScreenPoint.of(
              pose[0], pose[1], pose[2], pose[3], pose[4], 0, fov, widthPx / heightPx, k.x(), k.y(),
              k.z());
      // The camera standing on the keyframe (looking through it) cannot grab it.
      if (p == null || p[2] < 0.5) {
        continue;
      }
      double px = Math.hypot((p[0] - u) * widthPx, (p[1] - v) * heightPx);
      if (px < bestPx) {
        bestPx = px;
        best = k;
      }
    }
    return best;
  }

  /** Starts dragging the keyframe at a point of the picture. Returns whether one was there. */
  public static boolean start(
      Minecraft mc, double u, double v, double widthPx, double heightPx, boolean up) {
    CameraKeyframe k = at(mc, u, v, widthPx, heightPx);
    if (k == null) {
      return false;
    }
    dragged = k;
    vertical = up;
    Vec3 hit = hit(mc, u, v, k, up);
    grab = hit == null ? Vec3.ZERO : new Vec3(k.x(), k.y(), k.z()).subtract(hit);
    ReplayEditor.recordUndo();
    return true;
  }

  /** Moves the dragged keyframe under a point of the picture. */
  public static void drag(Minecraft mc, double u, double v) {
    if (dragged == null) {
      return;
    }
    Vec3 hit = hit(mc, u, v, dragged, vertical);
    if (hit == null) {
      return;
    }
    Vec3 to = hit.add(grab);
    CameraKeyframe moved =
        vertical
            ? dragged.withPose(
                dragged.x(),
                to.y,
                dragged.z(),
                dragged.yaw(),
                dragged.pitch(),
                dragged.roll(),
                dragged.fov())
            : dragged.withPose(
                to.x,
                dragged.y(),
                to.z,
                dragged.yaw(),
                dragged.pitch(),
                dragged.roll(),
                dragged.fov());
    ReplayEditor.updateKeyframe(moved, false);
  }

  /** Ends the drag. */
  public static void stop() {
    dragged = null;
  }

  /**
   * Where the ray through a picture point meets the drag plane: the keyframe's height for a
   * ground drag, or the upright plane through the keyframe that faces the camera for Shift.
   */
  private static Vec3 hit(Minecraft mc, double u, double v, CameraKeyframe k, boolean up) {
    Vec3[] ray = PlayerPicker.ray(mc, u, v);
    if (ray == null) {
      return null;
    }
    Vec3 from = ray[0];
    Vec3 dir = ray[1];
    Vec3 point = new Vec3(k.x(), k.y(), k.z());
    Vec3 normal;
    if (up) {
      Vec3 flat = new Vec3(point.x - from.x, 0, point.z - from.z);
      if (flat.lengthSqr() < 1e-6) {
        return null;
      }
      normal = flat.normalize();
    } else {
      normal = new Vec3(0, 1, 0);
    }
    double denom = dir.dot(normal);
    if (Math.abs(denom) < 1e-4) {
      return null;
    }
    double t = point.subtract(from).dot(normal) / denom;
    if (t <= 0 || t > MAX_DISTANCE) {
      return null;
    }
    return from.add(dir.scale(t));
  }
}
