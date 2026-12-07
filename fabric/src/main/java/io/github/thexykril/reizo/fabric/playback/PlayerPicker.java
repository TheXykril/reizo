/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.fabric.compat.Compat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Finds the player under a point of the picture, for the right-click player menu: the crosshair in
 * a replay, or the cursor over the editor's viewer. Generous on purpose: far players are small, so
 * their box grows with distance. Client thread only.
 */
public final class PlayerPicker {
  /** How far a player can be picked, in blocks. */
  private static final double REACH = 160;

  private PlayerPicker() {}

  /**
   * The player at a point of the world picture, given as fractions of its width ({@code u}, 0 =
   * left) and height ({@code v}, 0 = top); null when there is none. The camera player is never
   * picked, and neither is the player the camera looks out of.
   */
  public static Player at(Minecraft mc, double u, double v) {
    Vec3[] ray = ray(mc, u, v);
    if (ray == null) {
      return null;
    }
    Vec3 from = ray[0];
    Vec3 to = from.add(ray[1].scale(REACH));
    Player best = null;
    double bestDistance = Double.MAX_VALUE;
    boolean pov = ReplayCamera.mode() == ReplayCamera.Mode.POV;
    for (Player p : mc.level.players()) {
      if (p == mc.player || (pov && p == mc.getCameraEntity()) || p.isSpectator()) {
        continue;
      }
      double distance = from.distanceTo(p.position());
      AABB box = p.getBoundingBox().inflate(0.25 + distance * 0.012);
      var hit = box.contains(from) ? java.util.Optional.of(from) : box.clip(from, to);
      if (hit.isPresent()) {
        double d = from.distanceToSqr(hit.get());
        if (d < bestDistance) {
          bestDistance = d;
          best = p;
        }
      }
    }
    return best;
  }

  /**
   * The camera's eye and the unit direction through a point of the world picture ({@code u},
   * {@code v} as in {@link #at}); null outside a world.
   */
  public static Vec3[] ray(Minecraft mc, double u, double v) {
    double[] pose = Compat.cameraPose(mc);
    if (pose == null || mc.level == null) {
      return null;
    }
    Vec3 from = new Vec3(pose[0], pose[1], pose[2]);
    double yaw = Math.toRadians(pose[3]);
    double pitch = Math.toRadians(pose[4]);
    Vec3 forward =
        new Vec3(
            -Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
    Vec3 up = right.cross(forward);
    float fov = ReplayEditor.fovNow();
    if (Float.isNaN(fov)) {
      fov = mc.options.fov().get().floatValue();
    }
    double tan = Math.tan(Math.toRadians(fov) / 2);
    double aspect =
        mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight());
    double nx = (2 * u - 1) * tan * aspect;
    double ny = (1 - 2 * v) * tan;
    Vec3 dir = forward.add(right.scale(nx)).add(up.scale(ny)).normalize();
    return new Vec3[] {from, dir};
  }
}
