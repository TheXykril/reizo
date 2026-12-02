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
  private static long picks;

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
    // Gliding out of the view, the camera leaves the player's head (ADR 0026).
    if (config.povRecordedPerspective && !CameraBlend.glidingOutOfPov()) {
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
    double[] pose = pose(camera);
    if (pose != null) {
      framesPlaced++;
    }
    return pose;
  }

  private static double[] pose(Entity camera) {
    if (!inPov(camera)
        || !RecorderClient.get().config().povExactMovement
        || Minecraft.getInstance().options.getCameraType() != CameraType.FIRST_PERSON) {
      return null;
    }
    return trackEyes(camera);
  }

  /**
   * Where the POV camera puts the recorded player's eyes now, as {x, y, z, yaw, pitch}, whatever
   * the camera does: a glide into or out of their view starts or ends exactly there, so the view
   * does not jump when POV begins or ends (ADR 0026). Null for another entity or without exact
   * movement.
   */
  public static double[] exactEyes(Entity entity) {
    if (track == null
        || entity == null
        || !ReplayPlayback.isActive()
        || !isRecordedPlayer(entity)
        || !RecorderClient.get().config().povExactMovement) {
      return null;
    }
    return trackEyes(entity);
  }

  private static double[] trackEyes(Entity camera) {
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
    return new double[] {
      pos[0], pos[1] + camera.getEyeHeight(), pos[2], near(camera.getYRot(), look[0]), look[1]
    };
  }

  /**
   * Where the recorded player was now, as {x, y, z (feet), yaw, pitch}, from the recording alone:
   * for the camera to wait at while their entity is not there yet (a world change). Null without a
   * recorded view.
   */
  public static double[] recordedPoseNow() {
    double now = nowMs();
    if (track == null || Double.isNaN(now)) {
      return null;
    }
    double[] pos = track.position(now);
    float[] look = track.look(now);
    if (pos == null || look == null) {
      return null;
    }
    return new double[] {pos[0], pos[1], pos[2], look[0], look[1]};
  }

  /**
   * Where the recorded player looked now, as {yaw, pitch}, when POV follows the recording exactly
   * and {@code viewed} is the recorded player; else null.
   */
  public static float[] exactLook(Entity viewed) {
    if (!inPov(viewed) || !RecorderClient.get().config().povExactMovement) {
      return null;
    }
    double now = nowMs();
    return Double.isNaN(now) ? null : track.look(now);
  }

  private static Boolean mayBuildBefore;

  /**
   * Every client tick of a replay. In POV the camera may "build", as the viewed player could: the
   * game, and client mods that draw their own outlines, show a spectator's block outline only on
   * chests, furnaces and the like.
   */
  public static void tick(Minecraft mc) {
    net.minecraft.client.player.LocalPlayer me = mc.player;
    if (me == null) {
      mayBuildBefore = null;
      return;
    }
    if (active()) {
      if (mayBuildBefore == null) {
        mayBuildBefore = me.getAbilities().mayBuild;
      }
      me.getAbilities().mayBuild = true;
      if (mc.getCameraEntity() instanceof net.minecraft.world.entity.player.Player viewed) {
        viewed.getAbilities().mayBuild = true;
      }
    } else if (mayBuildBefore != null) {
      me.getAbilities().mayBuild = mayBuildBefore;
      mayBuildBefore = null;
    }
  }

  /** Times the game's pick was redone from the POV camera (for tests). */
  public static long picks() {
    return picks;
  }

  /**
   * Redoes the game's pick (what the crosshair is on) in POV from where the camera is and where it
   * looks, with the viewed player's reach. The game picks from the viewed entity, whose look trails
   * the recorded one, so outlines and "looking at" displays were off or missing. Called after the
   * game's own pick.
   */
  public static void pick(Minecraft mc, float partialTick) {
    Entity camera = mc.getCameraEntity();
    if (!active()
        || mc.level == null
        || !(camera instanceof net.minecraft.world.entity.player.Player viewed)) {
      return;
    }
    double[] pose = pose(camera);
    net.minecraft.world.phys.Vec3 from;
    net.minecraft.world.phys.Vec3 dir;
    if (pose != null) {
      from = new net.minecraft.world.phys.Vec3(pose[0], pose[1], pose[2]);
      dir = net.minecraft.world.phys.Vec3.directionFromRotation((float) pose[4], (float) pose[3]);
    } else {
      from = camera.getEyePosition(partialTick);
      dir = camera.getViewVector(partialTick);
    }
    double blockRange = viewed.blockInteractionRange();
    double entityRange = viewed.entityInteractionRange();
    double max = Math.max(blockRange, entityRange);
    net.minecraft.world.phys.Vec3 to = from.add(dir.scale(max));
    net.minecraft.world.phys.HitResult block =
        mc.level.clip(
            new net.minecraft.world.level.ClipContext(
                from,
                to,
                net.minecraft.world.level.ClipContext.Block.OUTLINE,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                camera));
    double reachSq = max * max;
    if (block.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
      reachSq = block.getLocation().distanceToSqr(from);
    }
    Entity me = mc.player;
    net.minecraft.world.phys.EntityHitResult entity =
        net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(
            camera,
            from,
            to,
            camera.getBoundingBox().expandTowards(dir.scale(max)).inflate(1),
            e -> e != me && !e.isSpectator() && e.isPickable(),
            reachSq);
    net.minecraft.world.phys.HitResult hit;
    if (entity != null
        && entity.getLocation().distanceToSqr(from) < reachSq
        && entity.getLocation().closerThan(from, entityRange)) {
      hit = entity;
    } else if (block.getType() != net.minecraft.world.phys.HitResult.Type.MISS
        && block.getLocation().closerThan(from, blockRange)) {
      hit = block;
    } else {
      hit =
          net.minecraft.world.phys.BlockHitResult.miss(
              to, net.minecraft.core.Direction.UP, net.minecraft.core.BlockPos.containing(to));
    }
    mc.hitResult = hit;
    mc.crosshairPickEntity = hit == entity ? entity.getEntity() : null;
    picks++;
  }

  /**
   * Whether the block outline shows in POV: on a block the viewed player looks at, unless the HUD
   * is hidden, as for the player (the game hides it for a spectator camera).
   */
  public static boolean blockOutline(Minecraft mc) {
    return active()
        && mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b
        && b.getType() != net.minecraft.world.phys.HitResult.Type.MISS
        && !io.github.thexykril.reizo.fabric.compat.Compat.hudHidden(mc);
  }

  /**
   * The viewed player's game mode in POV (survival when the replay does not know it), for mods
   * that ask the local player's, which is the spectator camera; null outside POV.
   */
  public static net.minecraft.world.level.GameType viewedGameMode() {
    if (!active()
        || !(Minecraft.getInstance().getCameraEntity()
            instanceof net.minecraft.client.player.AbstractClientPlayer viewed)) {
      return null;
    }
    ReplayServer server = ReplayPlayback.current();
    var hud = server == null ? null : server.hud();
    if (hud != null && isRecordedPlayer(viewed)) {
      // The recording player's own game mode, as their HUD recorded it.
      return net.minecraft.world.level.GameType.byId(hud.gameMode());
    }
    net.minecraft.world.level.GameType mode = viewed.gameMode();
    return mode == null ? net.minecraft.world.level.GameType.SURVIVAL : mode;
  }

  /**
   * The factor for the hand's field of view in POV: below 1 while the recorded player zoomed in,
   * so the hand zooms with the view as it did for them; 1 otherwise.
   */
  public static float handZoom() {
    Minecraft mc = Minecraft.getInstance();
    if (!inPov(mc.getCameraEntity()) || !RecorderClient.get().config().povRecordedFov) {
      return 1;
    }
    double now = nowMs();
    return Double.isNaN(now) ? 1 : track.zoom(now);
  }

  /** The angle equal to {@code yaw} (mod 360) that is nearest {@code from}. */
  static float near(float from, float yaw) {
    return from + net.minecraft.util.Mth.wrapDegrees(yaw - from);
  }

  /** The recorded field of view in POV, or NaN to leave it to the game. */
  private static float lastFov = Float.NaN;
  private static long lastFovNanos;

  /** How long the last recorded field of view holds while POV waits for the player again. */
  private static final long FOV_HOLD_NANOS = 3_000_000_000L;

  public static float fovNow() {
    Minecraft mc = Minecraft.getInstance();
    if (!RecorderClient.get().config().povRecordedFov) {
      lastFov = Float.NaN;
      return Float.NaN;
    }
    double now =
        inPov(mc.getCameraEntity()) || ReplayCamera.waitingForRecordedPov() ? nowMs() : Double.NaN;
    if (Double.isNaN(now)) {
      // A world change: the recorded player is gone for a moment and the camera waits for them.
      // Keep their field of view instead of jumping to the viewer's and back.
      if (!Float.isNaN(lastFov)
          && ReplayPlayback.isActive()
          && ReplayCamera.mode() == ReplayCamera.Mode.POV
          && System.nanoTime() - lastFovNanos < FOV_HOLD_NANOS) {
        return lastFov;
      }
      lastFov = Float.NaN;
      return Float.NaN;
    }
    float fov = scaledFov(now);
    if (!Float.isNaN(fov)) {
      lastFov = fov;
      lastFovNanos = System.nanoTime();
    }
    return fov;
  }

  /** The recorded field of view at {@code now}, with the viewer's FOV effects setting applied. */
  private static float scaledFov(double now) {
    float fov = track.fov(now);
    float base = track.baseFov();
    if (!Float.isNaN(fov) && !Float.isNaN(base) && fov > base) {
      // Sprinting and speed widen the view by the viewer's FOV effects setting, as in the game.
      double scale = Minecraft.getInstance().options.fovEffectScale().get();
      fov = (float) (base + (fov - base) * scale);
    }
    return fov;
  }

  /**
   * The field of view POV will have on {@code entity} now, before POV has begun: for a glide into
   * their view to end on it. NaN for another entity or when POV keeps the viewer's own.
   */
  public static float recordedFov(Entity entity) {
    if (track == null
        || !ReplayPlayback.isActive()
        || !isRecordedPlayer(entity)
        || !RecorderClient.get().config().povRecordedFov) {
      return Float.NaN;
    }
    double now = nowMs();
    return Double.isNaN(now) ? Float.NaN : scaledFov(now);
  }
}
