/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.camera.CameraShot;
import io.github.thexykril.reizo.core.camera.CameraTake;
import io.github.thexykril.reizo.fabric.compat.Compat;
import io.github.thexykril.reizo.fabric.ui.PlayerActions;
import io.github.thexykril.reizo.fabric.ui.RecorderKeys;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Directing while the replay plays (ADR 0030): a camera <em>take</em> records the camera as it is
 * flown and turns it into path keyframes; <em>multicam</em> cuts between cameras with the number
 * keys and writes each cut onto the camera track. Client thread only.
 */
public final class LiveDirector {
  private static CameraTake take;

  private static boolean multicam;

  /** The shot multicam is writing now, or null before the first cut. */
  private static CameraShot open;

  private LiveDirector() {}

  public static boolean recordingTake() {
    return take != null;
  }

  public static boolean multicamOn() {
    return multicam;
  }

  /** Starts a take from the playhead, or ends the one running. */
  public static void toggleTake(Minecraft mc) {
    if (take != null) {
      endTake(mc);
      return;
    }
    ReplayServer server = ReplayPlayback.current();
    if (server == null || ReplayEditor.project() == null) {
      return;
    }
    if (multicam) {
      endMulticam(mc);
    }
    // The take films what the viewer shows: the live camera, not the track's preview.
    ReplayEditor.setPathPlaying(false);
    take = new CameraTake();
    server.setPaused(false);
    RecorderKeys.status(mc, Component.translatable("reizo.take.started"));
  }

  /** Arms multicam from the playhead, or ends it. */
  public static void toggleMulticam(Minecraft mc) {
    if (multicam) {
      endMulticam(mc);
      return;
    }
    ReplayServer server = ReplayPlayback.current();
    if (server == null || ReplayEditor.project() == null) {
      return;
    }
    if (take != null) {
      endTake(mc);
    }
    multicam = true;
    open = null;
    ReplayEditor.recordUndo();
    server.setPaused(false);
    RecorderKeys.status(mc, Component.translatable("reizo.multicam.started"));
  }

  /**
   * Cuts to camera {@code number} (1 the camera path, 2 to 9 the players in the camera list order);
   * {@code pov} looks through the player's eyes instead of following them. Returns whether it cut.
   */
  public static boolean cut(Minecraft mc, int number, boolean pov) {
    ReplayServer server = ReplayPlayback.current();
    if (!multicam || server == null) {
      return false;
    }
    CameraShot.Kind kind;
    Entity who = null;
    if (number <= 1) {
      kind = CameraShot.Kind.PATH;
    } else {
      List<Player> players = players(mc);
      if (number - 2 >= players.size()) {
        return false;
      }
      who = players.get(number - 2);
      kind = pov ? CameraShot.Kind.POV : CameraShot.Kind.FOLLOW;
    }
    long now = Math.min(server.replayTimeMs(), server.script().durationMs());
    if (open != null && now > open.startMs()) {
      ReplayEditor.setShots(ReplayEditor.shots().place(open.withTiming(open.startMs(), now)), false);
    }
    var id = who == null ? null : PlayerActions.targetOf(mc, who);
    open =
        new CameraShot(
            now,
            now + CameraShot.MIN_MS,
            kind,
            id == null ? "" : id.toString(),
            who == null ? "" : PlayerActions.name(who),
            0,
            FollowCamera.defaultStyle());
    ReplayEditor.setShots(ReplayEditor.shots().place(open), false);
    ReplayEditor.setPathPlaying(true);
    RecorderKeys.status(
        mc,
        Component.translatable(
            "reizo.multicam.cut",
            number,
            who == null ? Component.translatable("reizo.shot.path") : who.getName()));
    return true;
  }

  /** The players multicam numbers from 2, the recorded player first. */
  public static List<Player> players(Minecraft mc) {
    if (mc.level == null) {
      return List.of();
    }
    return mc.level.players().stream()
        .<Player>map(p -> p)
        .filter(p -> p != mc.player && !p.isSpectator())
        .sorted(
            java.util.Comparator.<Player, Boolean>comparing(
                    p -> !ReplayCamera.isRecordedPlayer(mc, p))
                .thenComparing(p -> p.getName().getString().toLowerCase(java.util.Locale.ROOT)))
        .limit(8)
        .toList();
  }

  /** Every frame: samples the take, grows the open multicam shot, ends either on a pause. */
  static void frame(Minecraft mc, ReplayServer server) {
    if (take == null && !multicam) {
      return;
    }
    if (server.isManual()) {
      return;
    }
    boolean running = server.clock().isRunning();
    long now = Math.min(server.replayTimeMs(), server.script().durationMs());
    if (take != null) {
      if (!running || now >= server.script().durationMs()) {
        endTake(mc);
        return;
      }
      double[] pose = Compat.cameraPose(mc);
      if (pose != null) {
        float roll = ReplayEditor.rollNow();
        float fov = ReplayEditor.fovNow();
        take.add(
            new CameraKeyframe(
                now,
                pose[0],
                pose[1],
                pose[2],
                (float) pose[3],
                (float) pose[4],
                Float.isNaN(roll) ? 0 : roll,
                Float.isNaN(fov) ? mc.options.fov().get().floatValue() : fov));
      }
    }
    if (multicam) {
      if (!running || now >= server.script().durationMs()) {
        endMulticam(mc);
        return;
      }
      if (open != null && now + CameraShot.MIN_MS > open.endMs()) {
        // Keep the shot just ahead of the playhead, so the camera shows it now.
        CameraShot grown = open.withTiming(open.startMs(), now + CameraShot.MIN_MS);
        ReplayEditor.setShots(ReplayEditor.shots().place(grown), false);
        open = grown;
      }
    }
  }

  private static void endTake(Minecraft mc) {
    CameraTake t = take;
    take = null;
    ReplayServer server = ReplayPlayback.current();
    if (server != null) {
      server.setPaused(true);
    }
    if (t == null || t.endMs() - t.startMs() < 300) {
      RecorderKeys.status(mc, Component.translatable("reizo.take.too_short"));
      return;
    }
    List<CameraKeyframe> keys = t.keyframes();
    ReplayEditor.recordUndo();
    var path = ReplayEditor.path();
    for (CameraKeyframe k : List.copyOf(path.keyframes())) {
      if (k.timeMs() >= t.startMs() && k.timeMs() <= t.endMs()) {
        path.remove(k.timeMs());
      }
    }
    for (CameraKeyframe k : keys) {
      path.put(k);
    }
    if (!ReplayEditor.shots().isEmpty()) {
      ReplayEditor.setShots(
          ReplayEditor.shots().place(CameraShot.path(t.startMs(), t.endMs())), false);
    }
    ReplayEditor.changed();
    RecorderKeys.status(
        mc,
        Component.translatable(
            "reizo.take.saved",
            keys.size(),
            String.format(java.util.Locale.ROOT, "%.1f", (t.endMs() - t.startMs()) / 1000.0)));
  }

  private static void endMulticam(Minecraft mc) {
    multicam = false;
    ReplayServer server = ReplayPlayback.current();
    if (open != null && server != null) {
      long now = Math.min(server.replayTimeMs(), server.script().durationMs());
      long end = Math.max(open.startMs() + CameraShot.MIN_MS, now);
      ReplayEditor.setShots(ReplayEditor.shots().place(open.withTiming(open.startMs(), end)), false);
    }
    open = null;
    if (server != null) {
      server.setPaused(true);
    }
    ReplayEditor.changed();
    RecorderKeys.status(mc, Component.translatable("reizo.multicam.ended"));
  }

  /** Drops a running take or multicam without saving: the replay ended or the editor closed. */
  public static void reset() {
    take = null;
    multicam = false;
    open = null;
  }
}
