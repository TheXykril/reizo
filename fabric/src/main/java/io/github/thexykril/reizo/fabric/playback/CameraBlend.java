/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.ShotBlend;
import io.github.thexykril.reizo.fabric.compat.Compat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Glides the camera into camera-track shots that have a smooth-in (ADR 0026): from follow into a
 * player's eyes, from the path onto a player, and so on. Render thread only.
 */
public final class CameraBlend {
  private static final ShotBlend BLEND = new ShotBlend();

  private CameraBlend() {}

  /**
   * The camera pose for this frame once the camera has been placed, or null to leave it where it
   * is. Called at the end of the camera setup, every frame.
   */
  public static double[] afterCamera(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || mc.level == null) {
      BLEND.reset();
      return null;
    }
    double[] pose = Compat.cameraPose(mc);
    if (pose == null) {
      return null;
    }
    double[] out = BLEND.pose(ReplayEditor.shotNow(), server.replayTimeMs(), pose);
    return out == pose ? null : out;
  }

  /** The field of view for this frame, given the one the camera has without the glide. */
  public static float fov(float fov) {
    if (ReplayPlayback.current() == null) {
      return fov;
    }
    return (float) BLEND.fov(fov);
  }

  /**
   * Whether the camera is gliding into a player's eyes now (or starts to this frame). The player's
   * body is shown meanwhile, as the camera is still outside it.
   */
  public static boolean glidingIntoPov() {
    ReplayServer server = ReplayPlayback.current();
    return server != null
        && ReplayCamera.mode() == ReplayCamera.Mode.POV
        && BLEND.gliding(ReplayEditor.shotNow(), server.replayTimeMs());
  }

  /** Where an entity's eyes are and where it looks: x, y, z, yaw, pitch. */
  public static double[] eyes(Entity entity, float partialTick) {
    var p = entity.getEyePosition(partialTick);
    return new double[] {
      p.x, p.y, p.z, entity.getViewYRot(partialTick), entity.getViewXRot(partialTick)
    };
  }

  /** Forgets the glide, as after a world change. */
  public static void reset() {
    BLEND.reset();
  }
}
