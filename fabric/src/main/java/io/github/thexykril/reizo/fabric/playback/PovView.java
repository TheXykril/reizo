/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.format.PlayerViewState;
import io.github.thexykril.reizo.core.playback.ViewTrack;
import io.github.thexykril.reizo.fabric.ClientConfig;
import io.github.thexykril.reizo.fabric.RecorderClient;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The recorded player's view in POV, as they saw it: before the camera is placed each frame, the
 * recorded player is put exactly where the recording says they were and looking where they looked
 * at the replay's time, instead of gliding there the way other players' movement is smoothed. The
 * recorded field of view (sprinting, zoom) and perspective (F5) follow too. Each part has a
 * setting; with them off POV shows the smoothed entity, as before.
 */
public final class PovView {
  private static ViewTrack track;
  private static long framesPlaced;

  private PovView() {}

  /** The replay's view track (null when no replay runs). */
  static void setTrack(ViewTrack t) {
    track = t;
  }

  /** Frames on which the recorded player was placed from the recording (for tests). */
  public static long framesPlaced() {
    return framesPlaced;
  }

  /** The track of the running replay, or null. */
  public static ViewTrack track() {
    return track;
  }

  private static double nowMs() {
    ReplayServer server = ReplayPlayback.current();
    return server == null ? Double.NaN : server.replayTimeMs();
  }

  /** Whether a replay is in POV, looking through the recorded player. */
  public static boolean active() {
    Minecraft mc = Minecraft.getInstance();
    return ReplayPlayback.isActive()
        && ReplayCamera.mode() == ReplayCamera.Mode.POV
        && mc.getCameraEntity() instanceof net.minecraft.world.entity.player.Player target
        && target != mc.player;
  }

  /** Whether POV is on and looking through the recorded player. */
  private static boolean inPov(Entity camera) {
    Minecraft mc = Minecraft.getInstance();
    return track != null
        && ReplayPlayback.isActive()
        && ReplayCamera.mode() == ReplayCamera.Mode.POV
        && camera != null
        && camera != mc.player
        && camera == mc.getCameraEntity();
  }

  /** Called before the camera is placed for a frame. */
  public static void beforeCamera(Entity camera) {
    if (!inPov(camera)) {
      return;
    }
    ClientConfig config = RecorderClient.get().config();
    double now = nowMs();
    if (Double.isNaN(now)) {
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    if (config.povRecordedPerspective) {
      CameraType want =
          switch (track.perspective(now)) {
            case PlayerViewState.THIRD_PERSON_BACK -> CameraType.THIRD_PERSON_BACK;
            case PlayerViewState.THIRD_PERSON_FRONT -> CameraType.THIRD_PERSON_FRONT;
            default -> CameraType.FIRST_PERSON;
          };
      if (mc.options.getCameraType() != want) {
        mc.options.setCameraType(want);
      }
    }
    if (!config.povExactMovement) {
      return;
    }
    double[] pos = track.position(now);
    float[] look = track.look(now);
    if (pos == null || look == null) {
      return;
    }
    // Far off means the entity is not this sample's player (another world, a seek in progress).
    if (camera.distanceToSqr(pos[0], pos[1], pos[2]) > 16 * 16) {
      return;
    }
    // The recorded yaw is not wrapped, but the entity's comes from packets in -180..180: keep each
    // entity's yaw continuous, or the hand, which sways by the gap between the yaw and where it
    // was, swings round to the middle of the screen.
    float yaw = near(camera.getYRot(), look[0]);
    place(camera, pos, new float[] {yaw, look[1]});
    framesPlaced++;
    if (PovHands.showing()) {
      // The hand sways from the camera player's look: keep it with the view.
      float mine = near(mc.player.getYRot(), look[0]);
      mc.player.setYRot(mine);
      mc.player.setXRot(look[1]);
      mc.player.yRotO = mine;
      mc.player.xRotO = look[1];
    }
  }

  /** The angle equal to {@code yaw} (mod 360) that is nearest {@code from}. */
  static float near(float from, float yaw) {
    return from + net.minecraft.util.Mth.wrapDegrees(yaw - from);
  }

  private static void place(Entity e, double[] pos, float[] look) {
    e.setPos(pos[0], pos[1], pos[2]);
    e.setOldPosAndRot(new Vec3(pos[0], pos[1], pos[2]), look[0], look[1]);
    e.setYRot(look[0]);
    e.setXRot(look[1]);
    if (e instanceof LivingEntity living) {
      living.setYHeadRot(look[0]);
      living.yHeadRotO = look[0];
    }
  }

  /** The recorded field of view in POV, or NaN to leave it to the game. */
  public static float fovNow() {
    Minecraft mc = Minecraft.getInstance();
    if (!inPov(mc.getCameraEntity()) || !RecorderClient.get().config().povRecordedFov) {
      return Float.NaN;
    }
    double now = nowMs();
    return Double.isNaN(now) ? Float.NaN : track.fov(now);
  }
}
