/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.camera.CameraPath;
import io.github.thexykril.reizo.core.camera.CameraShake;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Turns a camera path pose towards the player its keyframe aims at, and adds the hand-held shake
 * (ADR 0028). Client thread only.
 */
public final class PathAim {
  private PathAim() {}

  /** The pose with aim and shake applied; the pose itself when neither applies. */
  public static CameraKeyframe apply(CameraPath path, CameraKeyframe k, long timeMs) {
    if (k == null) {
      return null;
    }
    float yaw = k.yaw();
    float pitch = k.pitch();
    float roll = k.roll();
    CameraPath.Aim aim = path.aimAt(timeMs);
    if (!aim.to().isEmpty() || !aim.from().isEmpty()) {
      float partial = partialTick();
      double[] from = angles(aim.from(), k, partial);
      double[] to = angles(aim.to(), k, partial);
      double t = aim.blend();
      yaw = (float) (from[0] + wrap(to[0] - from[0]) * t);
      pitch = (float) (from[1] + (to[1] - from[1]) * t);
    }
    if (k.shake() > 0) {
      double[] s = CameraShake.at(timeMs, k.shake());
      yaw += (float) s[0];
      pitch += (float) s[1];
      roll += (float) s[2];
    }
    if (yaw == k.yaw() && pitch == k.pitch() && roll == k.roll()) {
      return k;
    }
    return k.withPose(k.x(), k.y(), k.z(), yaw, Math.max(-90, Math.min(90, pitch)), roll, k.fov());
  }

  /** Yaw and pitch from the pose towards an aim's player; the pose's own for none or a missing one. */
  private static double[] angles(String aim, CameraKeyframe k, float partial) {
    Entity e = aim.isEmpty() ? null : target(aim);
    if (e == null) {
      return new double[] {k.yaw(), k.pitch()};
    }
    // A little below the eyes: head and shoulders sit in the middle of the picture.
    Vec3 at = e.getEyePosition(partial).add(0, -0.25, 0);
    double dx = at.x - k.x();
    double dy = at.y - k.y();
    double dz = at.z - k.z();
    return new double[] {
      Math.toDegrees(Math.atan2(-dx, dz)), Math.toDegrees(-Math.atan2(dy, Math.hypot(dx, dz)))
    };
  }

  /**
   * How far the player the path aims at is from a pose, for the focus pull (ADR 0031); 0 when the
   * path aims at no one there now.
   */
  public static float distance(CameraPath path, CameraKeyframe k, long timeMs) {
    if (k == null) {
      return 0;
    }
    CameraPath.Aim aim = path.aimAt(timeMs);
    String name = aim.blend() >= 0.5 ? aim.to() : aim.from();
    Entity e = name.isEmpty() ? null : target(name);
    if (e == null) {
      return 0;
    }
    Vec3 at = e.getEyePosition(partialTick());
    return (float) Math.sqrt(
        (at.x - k.x()) * (at.x - k.x())
            + (at.y - k.y()) * (at.y - k.y())
            + (at.z - k.z()) * (at.z - k.z()));
  }

  /** The player an aim names, or null while they are not there. */
  public static Entity target(String aim) {
    Minecraft mc = Minecraft.getInstance();
    if (CameraKeyframe.AIM_RECORDED.equals(aim)) {
      return ReplayCamera.find(mc, null);
    }
    java.util.UUID id = ReplayCamera.parse(aim);
    return id == null ? null : ReplayCamera.find(mc, id);
  }

  private static float partialTick() {
    return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
  }

  private static double wrap(double d) {
    d = (d + 180) % 360;
    if (d < 0) {
      d += 360;
    }
    return d - 180;
  }
}
