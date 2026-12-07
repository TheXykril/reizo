/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.camera.CameraShot;
import io.github.thexykril.reizo.core.camera.ShotBlend;
import io.github.thexykril.reizo.fabric.compat.Compat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Glides the camera out of a camera-track shot that has a smooth-out (ADR 0026): over the shot's
 * last part the camera moves to the view of whatever films next (a player's eyes, the follow
 * camera, the camera path) and arrives there exactly when the shot ends. The player whose eyes the
 * camera moves into or out of fades as the camera nears their head. Render thread only.
 */
public final class CameraBlend {
  /** Closer than this to the player's eyes their body is gone. */
  private static final double FADE_NEAR = 0.3;

  /** Further than this their body is fully there. */
  private static final double FADE_FAR = 3.2;

  /** How far the glide is this frame (NaN for none). */
  private static double amount = Double.NaN;

  private static float nextFov = Float.NaN;
  private static Entity fadeEntity;
  private static double[] cameraAt;

  private CameraBlend() {}

  /**
   * The camera pose for this frame once the camera has been placed, or null to leave it where it
   * is. Called at the end of the camera setup, every frame.
   */
  public static double[] afterCamera(Minecraft mc, float partialTick) {
    amount = Double.NaN;
    fadeEntity = null;
    cameraAt = null;
    nextFov = Float.NaN;
    ReplayServer server = ReplayPlayback.current();
    if (server == null || mc.level == null) {
      return null;
    }
    long now = server.replayTimeMs();
    CameraShot shot = ReplayEditor.shotAt(server, now);
    double a = ShotBlend.amount(shot, now);
    if (Double.isNaN(a)) {
      return null;
    }
    CameraShot next = ReplayEditor.shotAt(server, shot.endMs());
    double[] from = Compat.cameraPose(mc);
    double[] to = poseOf(mc, server, next, now, partialTick);
    if (from == null || to == null) {
      return null;
    }
    amount = a;
    double[] out = ShotBlend.between(from, to, a);
    cameraAt = out;
    // The player whose eyes the glide leaves or reaches.
    if (shot.kind() == CameraShot.Kind.POV) {
      fadeEntity = ReplayCamera.find(mc, ReplayCamera.parse(shot.target()));
    } else if (next != null && next.kind() == CameraShot.Kind.POV) {
      fadeEntity = ReplayCamera.find(mc, ReplayCamera.parse(next.target()));
    } else if (next == null && ReplayCamera.wanted() == ReplayCamera.Mode.POV) {
      fadeEntity = ReplayCamera.find(mc, ReplayCamera.wantedTarget());
    }
    return out;
  }

  /** Where the camera that films from {@code next} on is now: x, y, z, yaw, pitch; or null. */
  private static double[] poseOf(
      Minecraft mc, ReplayServer server, CameraShot next, long now, float partialTick) {
    ReplayCamera.Mode mode;
    Entity who;
    if (next == null) {
      // The live camera films after the track.
      mode = ReplayCamera.wanted();
      who = mode == ReplayCamera.Mode.FREE ? null : ReplayCamera.find(mc, ReplayCamera.wantedTarget());
    } else if (next.kind() == CameraShot.Kind.PATH) {
      CameraKeyframe k = ReplayEditor.pathAt(server, now);
      if (k == null) {
        return null;
      }
      nextFov = k.fov();
      return new double[] {k.x(), k.y(), k.z(), k.yaw(), k.pitch()};
    } else {
      mode = next.kind() == CameraShot.Kind.FOLLOW ? ReplayCamera.Mode.FOLLOW : ReplayCamera.Mode.POV;
      who = ReplayCamera.find(mc, ReplayCamera.parse(next.target()));
    }
    switch (mode) {
      case POV -> {
        // Into the recorded player's view: end on their field of view too, so it does not jump.
        float fov = who == null ? Float.NaN : PovView.recordedFov(who);
        if (!Float.isNaN(fov)) {
          nextFov = fov;
        }
        return who == null ? null : eyes(who, partialTick);
      }
      case FOLLOW -> {
        return who == null
            ? null
            : FollowCamera.poseNow(
                who, next == null ? FollowCamera.defaultStyle() : next.follow(), partialTick);
      }
      default -> {
        return mc.player == null ? null : eyes(mc.player, partialTick);
      }
    }
  }

  /** The field of view for this frame, given the one the camera has without the glide. */
  public static float fov(float fov) {
    if (Double.isNaN(amount)) {
      return fov;
    }
    float to = Float.isNaN(nextFov) ? Minecraft.getInstance().options.fov().get() : nextFov;
    return (float) ShotBlend.lerp(fov, to, amount);
  }

  /**
   * Whether a POV shot is being left by a glide now (or will be this frame): the camera leaves the
   * player's eyes, so the game shows their body meanwhile.
   */
  public static boolean glidingOutOfPov() {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || ReplayCamera.mode() != ReplayCamera.Mode.POV) {
      return false;
    }
    long now = server.replayTimeMs();
    CameraShot shot = ReplayEditor.shotAt(server, now);
    return shot != null
        && shot.kind() == CameraShot.Kind.POV
        && !Double.isNaN(ShotBlend.amount(shot, now));
  }

  /**
   * How much of an entity's body to draw this frame: 1 for all of it, less as a gliding camera
   * nears the eyes of the player it moves into or out of, 0 when it is at them.
   */
  public static float fade(Entity entity) {
    if (entity == null || entity != fadeEntity || cameraAt == null) {
      return 1;
    }
    var eye = entity.getEyePosition();
    double d =
        Math.sqrt(
            Math.pow(cameraAt[0] - eye.x, 2)
                + Math.pow(cameraAt[1] - eye.y, 2)
                + Math.pow(cameraAt[2] - eye.z, 2));
    double t = (d - FADE_NEAR) / (FADE_FAR - FADE_NEAR);
    t = Math.max(0, Math.min(1, t));
    // Half linear, half eased: gradual across the whole range, soft at both ends.
    return (float) (0.5 * t + 0.5 * t * t * (3 - 2 * t));
  }

  /** Where an entity's eyes are and where it looks: x, y, z, yaw, pitch. */
  public static double[] eyes(Entity entity, float partialTick) {
    double[] exact = PovView.exactEyes(entity);
    if (exact != null) {
      return exact;
    }
    var p = entity.getEyePosition(partialTick);
    return new double[] {
      p.x, p.y, p.z, entity.getViewYRot(partialTick), entity.getViewXRot(partialTick)
    };
  }

  private static double[] lastPlaced;
  private static long lastPlacedMs = Long.MIN_VALUE;
  private static double fastest;

  /**
   * Called once the camera is placed for a frame: notes how fast it moved since the last frame, in
   * blocks per second of replay time.
   */
  public static void framePlaced(Minecraft mc) {
    double[] p = Compat.cameraPose(mc);
    ReplayServer server = ReplayPlayback.current();
    if (p == null || server == null) {
      lastPlaced = null;
      return;
    }
    long now = server.replayTimeMs();
    if (lastPlaced != null && now > lastPlacedMs) {
      double step =
          Math.sqrt(
              Math.pow(p[0] - lastPlaced[0], 2)
                  + Math.pow(p[1] - lastPlaced[1], 2)
                  + Math.pow(p[2] - lastPlaced[2], 2));
      fastest = Math.max(fastest, step * 1000.0 / (now - lastPlacedMs));
    }
    lastPlaced = p;
    lastPlacedMs = now;
  }

  /**
   * The fastest the camera moved between two frames since the last call, in blocks per second of
   * replay time. For tests: a cut or a one-frame flicker is far faster than any glide or follow.
   */
  public static double takeFastest() {
    double s = fastest;
    fastest = 0;
    return s;
  }

  /** Forgets the glide, as after a world change. */
  public static void reset() {
    amount = Double.NaN;
    fadeEntity = null;
    cameraAt = null;
  }
}
