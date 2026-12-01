/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Camera modes in a replay, in the order the camera key cycles through them. Client thread only.
 *
 * <ul>
 *   <li>{@link Mode#FREE}: the spectator camera, flown with the normal movement keys.
 *   <li>{@link Mode#POV}: the recorded player's own view (first person).
 *   <li>{@link Mode#FOLLOW}: a camera that glides behind the recorded player ({@link
 *       FollowCamera}).
 * </ul>
 */
public final class ReplayCamera {
  public enum Mode {
    FREE,
    POV,
    FOLLOW
  }

  private static Mode mode = Mode.FREE;

  /**
   * The mode the user chose. {@link #mode} falls back to FREE while the recorded player is missing
   * (a world change, a respawn, a backwards seek); this brings the chosen view back once they are
   * there again.
   */
  private static Mode wanted = Mode.FREE;

  private ReplayCamera() {}

  public static Mode mode() {
    return mode;
  }

  /** Switches to the next mode. Returns the new mode. */
  public static Mode cycle(Minecraft mc) {
    Mode next = Mode.values()[(wanted.ordinal() + 1) % Mode.values().length];
    set(mc, next);
    return mode;
  }

  /** Applies a mode. POV and FOLLOW fall back to FREE while the recorded player is not present. */
  public static void set(Minecraft mc, Mode chosen) {
    wanted = chosen;
    apply(mc, chosen);
  }

  /** The mode the user chose, even while it waits for the recorded player to come back. */
  public static Mode wanted() {
    return wanted;
  }

  private static void apply(Minecraft mc, Mode chosen) {
    Entity target = recordedPlayer(mc);
    mode = target == null ? Mode.FREE : chosen;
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
        FollowCamera.reset();
        mc.setCameraEntity(target);
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
      }
    }
  }

  /** Called every client tick during a replay: keeps the camera valid as entities come and go. */
  public static void tick(Minecraft mc) {
    if (wanted == Mode.FREE || mc.player == null) {
      return;
    }
    Entity camera = mc.getCameraEntity();
    Entity target = recordedPlayer(mc);
    boolean newPlayer = mc.player != lastPlayer;
    lastPlayer = mc.player;
    if (newPlayer) {
      // A login or respawn made a new camera player and the game looks through it again: not the
      // user leaving the view.
      mode = Mode.FREE;
    }
    if (mode != Mode.FREE && camera == mc.player) {
      // Left the player's view some other way (for example vanilla spectator controls).
      set(mc, Mode.FREE);
      return;
    }
    if (target == null) {
      if (mode != Mode.FREE) {
        apply(mc, Mode.FREE); // e.g. after a world change, until the player is shown again
      }
    } else if (camera != target || mode != wanted) {
      // The recorded player is back, or their entity was replaced (respawn, world change, seek).
      if (mode == Mode.FREE) {
        // Waiting in free view: put the free camera where the player is, so leaving the view
        // later does not drop the camera in a far corner of another world.
        mc.player.snapTo(target.getX(), target.getEyeY() - mc.player.getEyeHeight(), target.getZ(),
            target.getYRot(), target.getXRot());
      }
      apply(mc, wanted);
    }
  }

  private static Object lastPlayer;

  /**
   * The world was rebuilt (backwards seek, server switch): the view is free until the recorded
   * player is back, then the chosen view returns.
   */
  public static void worldRebuilt() {
    mode = Mode.FREE;
    lastPlayer = null;
    FollowCamera.reset();
  }

  /** Back to the default when a replay ends or starts. */
  public static void reset() {
    mode = Mode.FREE;
    wanted = Mode.FREE;
    lastPlayer = null;
    FollowCamera.reset();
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
