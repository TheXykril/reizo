/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import io.github.thexykril.reizo.core.camera.CameraShot;
import io.github.thexykril.reizo.core.camera.CameraShots;
import io.github.thexykril.reizo.fabric.playback.ReplayCamera;
import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import io.github.thexykril.reizo.fabric.playback.ReplayEntityHider;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import io.github.thexykril.reizo.fabric.playback.ReplayServer;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/**
 * What the right-click player menu does (ADR 0025): follow a player, look through their eyes, hide
 * them, or put a shot of them on the camera track. Shared by the replay view and the editor.
 * Client thread only.
 */
public final class PlayerActions {
  /** How long a shot added from the menu is, at most (it stops at the next shot). */
  static final long SHOT_MS = 10_000;

  private PlayerActions() {}

  /** The player's id for the camera: null for the recorded player. */
  public static UUID targetOf(Minecraft mc, Entity player) {
    return ReplayCamera.isRecordedPlayer(mc, player) ? null : player.getUUID();
  }

  /** The player's name, for menus and the track. */
  public static String name(Entity player) {
    return player.getName().getString();
  }

  /** Whether the live camera is on this player in this mode now. */
  public static boolean isOn(Minecraft mc, Entity player, ReplayCamera.Mode mode) {
    return ReplayCamera.mode() == mode
        && !ReplayCamera.directed()
        && ReplayCamera.currentTarget(mc) == player;
  }

  /** Puts the live camera on a player: the camera track's preview stops so the choice shows. */
  public static void view(Minecraft mc, Entity player, ReplayCamera.Mode mode) {
    ReplayEditor.setPathPlaying(false);
    ReplayCamera.set(mc, mode, targetOf(mc, player));
    RecorderKeys.status(
        mc,
        Component.translatable(
            mode == ReplayCamera.Mode.FOLLOW ? "reizo.player.following" : "reizo.player.viewing",
            name(player)));
  }

  /** Back to the free camera where the camera is now. */
  public static void free(Minecraft mc) {
    ReplayEditor.setPathPlaying(false);
    ReplayCamera.leaveToFree(mc);
    RecorderKeys.status(mc, Component.translatable("reizo.replay.camera.free"));
  }

  /** Hides the player from now on, or shows them again. */
  public static void toggleHidden(Minecraft mc, Entity player) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null) {
      return;
    }
    long now = Math.min(server.replayTimeMs(), server.script().durationMs());
    boolean hidden = ReplayEntityHider.toggle(player, now);
    RecorderKeys.status(
        mc,
        Component.translatable(
            hidden ? "reizo.hide.hidden" : "reizo.hide.shown", player.getDisplayName()));
  }

  /**
   * Adds a shot of the player to the camera track from now, up to {@link #SHOT_MS} long and not
   * over the next shot. Inside a shot, the new one takes over the rest of it. Returns the shot, or
   * null when there is no room.
   */
  /**
   * Adds a title about a player at the playhead (ADR 0032): a name tag that follows them, or a
   * lower-third card with their name. Returns the title, or null outside a project.
   */
  public static io.github.thexykril.reizo.core.timeline.Title addPlayerTitle(
      Minecraft mc, Entity player, io.github.thexykril.reizo.core.timeline.Title.Preset preset) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || ReplayEditor.project() == null) {
      return null;
    }
    var seq = ReplayEditor.sequence();
    long duration = seq.isEmpty() ? server.script().durationMs() : seq.durationMs();
    long now = Math.max(0, ReplayEditor.videoNow());
    long start = Math.min(now, Math.max(0, duration - 500));
    boolean tag = preset == io.github.thexykril.reizo.core.timeline.Title.Preset.NAME_TAG;
    long length = Math.min(tag ? 6000 : 4000, Math.max(500, duration - start));
    UUID id = targetOf(mc, player);
    var title =
        preset
            .make(name(player), start, length)
            .withPin(
                tag
                    ? (id == null
                        ? io.github.thexykril.reizo.core.timeline.Title.PIN_RECORDED
                        : id.toString())
                    : "");
    var items = new java.util.ArrayList<>(ReplayEditor.titles());
    items.add(title);
    ReplayEditor.setTitles(items, true);
    RecorderKeys.status(
        mc,
        Component.translatable(
            tag ? "reizo.player.name_tag_added" : "reizo.player.lower_third_added", name(player)));
    return title;
  }

  public static CameraShot addShot(Minecraft mc, Entity player, CameraShot.Kind kind) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || ReplayEditor.project() == null) {
      return null;
    }
    long duration = server.script().durationMs();
    long now = Math.min(server.replayTimeMs(), duration);
    return addShotAt(mc, now, duration, player, kind);
  }

  /** Adds a shot at a replay time; see {@link #addShot}. */
  public static CameraShot addShotAt(
      Minecraft mc, long replayMs, long durationMs, Entity player, CameraShot.Kind kind) {
    CameraShots track = ReplayEditor.shots();
    long[] room = track.room(replayMs, SHOT_MS, durationMs);
    if (room == null) {
      RecorderKeys.status(mc, Component.translatable("reizo.shot.no_room"));
      return null;
    }
    UUID who = player == null ? null : targetOf(mc, player);
    CameraShot shot =
        new CameraShot(
            room[0],
            room[1],
            kind,
            who == null ? "" : who.toString(),
            player == null ? "" : name(player),
            0,
            io.github.thexykril.reizo.fabric.playback.FollowCamera.defaultStyle());
    ReplayEditor.setShots(track.place(shot), true);
    ReplayEditor.setPathPlaying(true);
    RecorderKeys.status(
        mc,
        Component.translatable(
            "reizo.shot.added." + kind.name().toLowerCase(java.util.Locale.ROOT),
            shot.targetName()));
    return shot;
  }

  /**
   * Puts a ready-made camera move round the player on the camera path from now (ADR 0028) and
   * previews it.
   */
  public static void addMove(
      Minecraft mc, Entity player, io.github.thexykril.reizo.core.camera.CameraMoves.Move move) {
    var keys = ReplayEditor.addMove(mc, move, player);
    if (keys.isEmpty()) {
      return;
    }
    RecorderKeys.status(
        mc,
        Component.translatable(
            "reizo.move.added",
            Component.translatable("reizo.move." + move.name().toLowerCase(java.util.Locale.ROOT)),
            name(player)));
  }
}
