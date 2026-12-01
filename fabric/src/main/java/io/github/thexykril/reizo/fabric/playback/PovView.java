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

/**
 * The recorded player's view in POV, as they saw it: each frame the camera is put exactly where the
 * recording says their eyes were and looking where they looked at the replay's time, instead of
 * following their entity, whose movement is smoothed like other players'. Only the camera moves;
 * the entity is left alone. The recorded field of view (sprinting, zoom) and perspective (F5)
 * follow too. Each part has a setting; with them off POV shows the smoothed entity, as before.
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
    // The track is the recording player's own: other players' POV follows their entity.
    return track != null
        && ReplayPlayback.isActive()
        && ReplayCamera.mode() == ReplayCamera.Mode.POV
        && camera != null
        && isRecordedPlayer(camera)
        && camera != mc.player
        && camera == mc.getCameraEntity();
  }

  private static boolean isRecordedPlayer(Entity e) {
    ReplayServer server = ReplayPlayback.current();
    return server != null && server.view() != null && e.getId() == server.view().recordedEntityId();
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
    if (!config.povExactMovement || !PovHands.showing()) {
      return;
    }
    float[] look = track.look(now);
    if (look != null) {
      // The hand sways from the camera player's look: keep it with the view. Other players' yaw is
      // wrapped to -180..180 but the recorded one is not; stay continuous, or the hand, which sways
      // by the gap between the yaw and where it trailed, swings round to the middle.
      float mine = near(mc.player.getYRot(), look[0]);
      mc.player.setYRot(mine);
      mc.player.setXRot(look[1]);
      mc.player.yRotO = mine;
      mc.player.xRotO = look[1];
    }
  }

  /**
   * Where the camera goes this frame in first-person POV, as {x, y, z, yaw, pitch}, or null to leave
   * it where the game put it. Only the camera moves: the viewed player's entity is left alone, so
   * nothing in the world changes in the middle of drawing it.
   */
  public static double[] cameraPose(Entity camera) {
    if (!inPov(camera)
        || !RecorderClient.get().config().povExactMovement
        || Minecraft.getInstance().options.getCameraType() != CameraType.FIRST_PERSON) {
      return null;
    }
    double now = nowMs();
    if (Double.isNaN(now)) {
      return null;
    }
    double[] pos = track.position(now);
    float[] look = track.look(now);
    if (pos == null || look == null) {
      return null;
    }
    // Far off means the entity is not this sample's player (another world, a seek in progress).
    if (camera.distanceToSqr(pos[0], pos[1], pos[2]) > 16 * 16) {
      return null;
    }
    framesPlaced++;
    return new double[] {
      pos[0], pos[1] + camera.getEyeHeight(), pos[2], near(camera.getYRot(), look[0]), look[1]
    };
  }

  /** The angle equal to {@code yaw} (mod 360) that is nearest {@code from}. */
  static float near(float from, float yaw) {
    return from + net.minecraft.util.Mth.wrapDegrees(yaw - from);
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
