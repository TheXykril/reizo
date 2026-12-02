/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.CameraShot;
import io.github.thexykril.reizo.fabric.compat.Compat;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Camera modes in a replay. Client thread only.
 *
 * <ul>
 *   <li>{@link Mode#FREE}: the spectator camera, flown with the normal movement keys.
 *   <li>{@link Mode#POV}: a player's own view (first person).
 *   <li>{@link Mode#FOLLOW}: a camera that glides behind a player ({@link FollowCamera}).
 * </ul>
 *
 * <p>Two things choose the mode. The <em>live</em> camera is what the viewer picked (the
 * right-click player menu, the camera key, Shift to leave a player). While the camera track plays
 * ({@link ReplayEditor#isPathPlaying()}: the editor's preview, and always in an export), the track's
 * shot at the current time decides instead (ADR 0025).
 */
public final class ReplayCamera {
  public enum Mode {
    FREE,
    POV,
    FOLLOW
  }

  private static Mode mode = Mode.FREE;

  /** The player the camera is on now; null in free mode or for the recorded player. */
  private static UUID modeTarget;

  /**
   * The live mode the user chose. {@link #mode} falls back to FREE while the player is missing (a
   * world change, a respawn, a backwards seek); this brings the chosen view back once they are there
   * again.
   */
  private static Mode wanted = Mode.FREE;

  /** The player the live camera is on; null for the recorded player. */
  private static UUID wantedTarget;

  private static Object lastPlayer;

  private ReplayCamera() {}

  public static Mode mode() {
    return mode;
  }

  /** Switches the live camera to the next mode on the recorded player. Returns the new mode. */
  public static Mode cycle(Minecraft mc) {
    Mode next = Mode.values()[(wanted.ordinal() + 1) % Mode.values().length];
    set(mc, next);
    return mode;
  }

  /** Puts the live camera in a mode on the recorded player. */
  public static void set(Minecraft mc, Mode chosen) {
    set(mc, chosen, null);
  }

  /**
   * Puts the live camera in a mode on a player ({@code target} null for the recorded player). POV
   * and FOLLOW fall back to FREE while that player is not present.
   */
  public static void set(Minecraft mc, Mode chosen, UUID target) {
    if (chosen == Mode.FREE && wanted != Mode.FREE) {
      placeFreeCameraHere(mc);
    }
    wanted = chosen;
    wantedTarget = chosen == Mode.FREE ? null : target;
    if (!directed()) {
      apply(mc, chosen, wantedTarget);
    }
  }

  /** The live mode the user chose, even while it waits for the player to come back. */
  public static Mode wanted() {
    return wanted;
  }

  /** The player the live camera follows or looks through; null for the recorded player. */
  public static UUID wantedTarget() {
    return wantedTarget;
  }

  /** Whether the camera looks through the recorded player's eyes (their HUD and screens show). */
  public static boolean povOfRecordedPlayer() {
    return mode == Mode.POV && modeTarget == null;
  }

  /** The player the camera is on right now, or null in free mode. */
  public static Entity currentTarget(Minecraft mc) {
    return mode == Mode.FREE ? null : find(mc, modeTarget);
  }

  /**
   * Leaves a player's view for the free camera where the camera is now, so nothing jumps: what
   * Shift does in spectator mode.
   */
  public static void leaveToFree(Minecraft mc) {
    set(mc, Mode.FREE);
  }

  /** Whether the camera track decides the camera right now (not the live camera). */
  public static boolean directed() {
    return ReplayEditor.shotNow() != null;
  }

  private static void placeFreeCameraHere(Minecraft mc) {
    double[] pose = Compat.cameraPose(mc);
    if (pose != null && mc.player != null && mode != Mode.FREE) {
      mc.player.snapTo(
          pose[0], pose[1] - mc.player.getEyeHeight(), pose[2], (float) pose[3], (float) pose[4]);
      mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }
  }

  private static void apply(Minecraft mc, Mode chosen, UUID who) {
    Entity target = chosen == Mode.FREE ? null : find(mc, who);
    mode = target == null ? Mode.FREE : chosen;
    modeTarget = target == null ? null : who;
    switch (mode) {
      case FREE -> {
        mc.setCameraEntity(mc.player);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
      }
      case POV -> {
        mc.setCameraEntity(target);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
      }
      case FOLLOW -> {
        FollowCamera.begin(target);
        mc.setCameraEntity(target);
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
      }
    }
  }

  /** Called every client tick during a replay: keeps the camera valid as entities come and go. */
  public static void tick(Minecraft mc) {
    if (mc.player == null) {
      return;
    }
    boolean newPlayer = mc.player != lastPlayer;
    lastPlayer = mc.player;
    if (newPlayer) {
      // A login or respawn made a new camera player and the game looks through it again: not the
      // user leaving the view.
      mode = Mode.FREE;
      modeTarget = null;
    } else if (!directed() && mode != Mode.FREE && mc.getCameraEntity() == mc.player) {
      // Left the player's view some other way (for example vanilla spectator controls).
      set(mc, Mode.FREE);
      return;
    }
    sync(mc);
  }

  /**
   * Once a frame (and each tick): puts the camera where the camera track or the live camera wants
   * it, so cuts between shots land on the exact frame in exports.
   */
  public static void sync(Minecraft mc) {
    syncMode(mc);
    // Gliding out of a player's eyes the camera leaves their head: show their body (fading in as
    // the camera moves away, ADR 0026) instead of the first-person view.
    boolean outside = mode == Mode.POV && CameraBlend.glidingOutOfPov();
    if (outside && mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
      mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
      povSeenFromOutside = true;
    } else if (!outside && povSeenFromOutside) {
      povSeenFromOutside = false;
      if (mode == Mode.POV) {
        mc.options.setCameraType(CameraType.FIRST_PERSON);
      }
    }
  }

  /** Whether the camera type was set to third person for a glide out of POV. */
  private static boolean povSeenFromOutside;

  private static void syncMode(Minecraft mc) {
    waitingPov = false;
    if (mc.player == null || mc.level == null) {
      return;
    }
    CameraShot shot = ReplayEditor.shotNow();
    Mode want;
    UUID who;
    if (shot == null) {
      want = wanted;
      who = wantedTarget;
    } else if (shot.kind() == CameraShot.Kind.PATH) {
      want = Mode.FREE;
      who = null;
    } else {
      want = shot.kind() == CameraShot.Kind.FOLLOW ? Mode.FOLLOW : Mode.POV;
      who = parse(shot.target());
    }
    if (want == Mode.FREE) {
      if (mode != Mode.FREE || mc.getCameraEntity() != mc.player) {
        apply(mc, Mode.FREE, null);
      }
      return;
    }
    Entity target = find(mc, who);
    Entity camera = mc.getCameraEntity();
    waitingPov = target == null && want == Mode.POV && who == null;
    if (target == null) {
      if (mode != Mode.FREE) {
        apply(mc, Mode.FREE, null); // e.g. after a world change, until the player is shown again
      }
      if (waitingPov) {
        // The world arrives before the recorded player's entity: wait where the recording says
        // their eyes are, looking where they looked, so the view does not jump when they appear.
        double[] pose = PovView.recordedPoseNow();
        if (pose != null) {
          mc.player.snapTo(pose[0], pose[1], pose[2], (float) pose[3], (float) pose[4]);
          mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        }
      }
    } else if (camera != target || mode != want) {
      if (mode == Mode.FREE && shot == null) {
        // Waiting in free view: put the free camera where the player is, so leaving the view
        // later does not drop the camera in a far corner of another world.
        mc.player.snapTo(
            target.getX(),
            target.getEyeY() - mc.player.getEyeHeight(),
            target.getZ(),
            target.getYRot(),
            target.getXRot());
      }
      apply(mc, want, who);
    }
  }

  /**
   * The world was rebuilt (backwards seek, server switch): the view is free until the player is
   * back, then the chosen view returns.
   */
  public static void worldRebuilt() {
    CameraBlend.reset();
    mode = Mode.FREE;
    modeTarget = null;
    lastPlayer = null;
    FollowCamera.reset();
  }

  /** Back to the default when a replay ends or starts. */
  public static void reset() {
    CameraBlend.reset();
    povSeenFromOutside = false;
    mode = Mode.FREE;
    modeTarget = null;
    wanted = Mode.FREE;
    wantedTarget = null;
    lastPlayer = null;
    FollowCamera.reset();
  }

  /** A shot's player as a UUID; null (the recorded player) when empty or unreadable. */
  public static UUID parse(String target) {
    if (target == null || target.isEmpty()) {
      return null;
    }
    try {
      return UUID.fromString(target);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  private static boolean waitingPov;

  /** Whether the recorded player's view is wanted but their entity is not there yet. */
  public static boolean waitingForRecordedPov() {
    return waitingPov && ReplayPlayback.isActive() && mode == Mode.FREE;
  }

  /** Whether an entity is the recorded player. */
  public static boolean isRecordedPlayer(Minecraft mc, Entity e) {
    ReplayServer server = ReplayPlayback.current();
    return e != null
        && server != null
        && server.view() != null
        && e.getId() == server.view().recordedEntityId();
  }

  /**
   * A player in the replay by UUID, or the recorded player for null. Never the camera player, which
   * may carry the same UUID as the recorded one.
   */
  public static Entity find(Minecraft mc, UUID who) {
    if (mc.level == null) {
      return null;
    }
    if (who == null) {
      return recordedPlayer(mc);
    }
    for (Player p : mc.level.players()) {
      if (p != mc.player && who.equals(p.getUUID())) {
        return p;
      }
    }
    return null;
  }

  private static Entity recordedPlayer(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || server.view() == null || mc.level == null) {
      return null;
    }
    Entity e = mc.level.getEntity(server.view().recordedEntityId());
    return e instanceof Player ? e : null;
  }
}
