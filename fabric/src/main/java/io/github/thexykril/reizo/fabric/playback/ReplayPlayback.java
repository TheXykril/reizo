/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import com.mojang.authlib.GameProfile;
import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameStreamReader;
import io.github.thexykril.reizo.core.format.RecordingMetadata;
import io.github.thexykril.reizo.core.playback.PlaybackClock;
import io.github.thexykril.reizo.core.playback.ReplayScript;
import io.github.thexykril.reizo.core.playback.Supersession;
import io.github.thexykril.reizo.core.storage.RecordingArchive;
import io.github.thexykril.reizo.fabric.capture.PacketTap;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Starts and tracks the replay that is currently playing. At most one replay runs at a time. While
 * one runs, packet capture is suppressed so a replay is never recorded into a new recording.
 */
public final class ReplayPlayback {
  /** The open recording's highlights, for the auto-edit (ADR 0034). */
  private static java.util.List<io.github.thexykril.reizo.core.timeline.Highlights.Moment>
      highlights = java.util.List.of();

  /** The open recording's highlights in time order; empty outside a replay. */
  public static java.util.List<io.github.thexykril.reizo.core.timeline.Highlights.Moment>
      highlights() {
    return highlights;
  }

  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Replay");

  private static volatile ReplayServer current;
  private static volatile ClientPacketListener playListener;
  private static volatile boolean enteredWorld;

  /** Set when a replay opens with "start paused" on: it pauses once its world first shows. */
  private static volatile boolean pauseOnceShown;
  private static volatile RecordingMetadata metadata;
  private static volatile Path archive;
  private static final Object NO_LEVEL = new Object();

  /** Free camera position and rotation (x, y, z, yaw, pitch) when a backwards seek started. */
  private static double[] cameraBeforeRestart;

  private static int cameraRestoreTicks;
  private static Object cameraRestoredTo;

  private static Object levelBeforeRestart;

  private ReplayPlayback() {}

  /** The running replay, or null. */
  public static ReplayServer current() {
    return current;
  }

  /** Metadata of the running replay's recording, or null. */
  /** The recording file being played, or null. */
  public static Path archive() {
    return archive;
  }

  public static RecordingMetadata metadata() {
    return metadata;
  }

  /**
   * The wall-clock time at the replay's current moment, as it was while recording (epoch ms), or
   * -1 outside a replay or for a recording that does not know when it started. HUD clocks show it,
   * so a replay or video shows the time it was recorded at, not the time it is watched at.
   */
  public static long recordedEpochMs() {
    RecordingMetadata meta = metadata;
    ReplayServer server = current;
    if (meta == null || server == null || meta.startedAtEpochMs <= 0) {
      return -1;
    }
    return meta.startedAtEpochMs + server.replayTimeMs();
  }

  /** {@link #recordedEpochMs} as a time of day in a zone, or null outside a replay. */
  public static java.time.LocalTime recordedTimeOfDay(java.time.ZoneId zone) {
    long at = recordedEpochMs();
    return at < 0 ? null : java.time.LocalTime.ofInstant(java.time.Instant.ofEpochMilli(at), zone);
  }

  /** Seeks the running replay by a number of milliseconds from its current time. */
  public static long seekBy(long deltaMs) {
    ReplayServer server = current;
    if (server == null) {
      return 0;
    }
    long duration = server.script().durationMs();
    // The clock runs on past the end; count from the end then.
    long now = Math.min(server.clock().timeMs(), duration);
    long target = Math.max(0, Math.min(now + deltaMs, duration));
    rememberCamera(Minecraft.getInstance());
    server.seek(target);
    return target;
  }

  /** Seeks the running replay to a time, clamped to the recording. Returns the target. */
  public static long seekTo(long timeMs) {
    ReplayServer server = current;
    if (server == null) {
      return 0;
    }
    long target = Math.max(0, Math.min(timeMs, server.script().durationMs()));
    rememberCamera(Minecraft.getInstance());
    server.seek(target);
    return target;
  }

  /** Seeks the running replay to the next (direction 1) or previous (-1) marker. */
  public static boolean seekToMarker(int direction) {
    ReplayServer server = current;
    RecordingMetadata meta = metadata;
    if (server == null || meta == null || meta.markers.isEmpty()) {
      return false;
    }
    long now = server.clock().timeMs();
    Long best = null;
    for (RecordingMetadata.Marker m : meta.markers) {
      // A small margin so "previous" does not land on a marker just passed.
      if (direction > 0 && m.timeMs > now + 250 && (best == null || m.timeMs < best)) {
        best = (long) m.timeMs;
      } else if (direction < 0 && m.timeMs < now - 1000 && (best == null || m.timeMs > best)) {
        best = (long) m.timeMs;
      }
    }
    if (best == null) {
      return false;
    }
    rememberCamera(Minecraft.getInstance());
    server.seek(best);
    return true;
  }

  /** Remembers the free camera so a backwards seek can put it back. Client thread. */
  private static void rememberCamera(Minecraft mc) {
    if (mc.player != null && mc.level != null) {
      cameraBeforeRestart =
          new double[] {
            mc.player.getX(),
            mc.player.getY(),
            mc.player.getZ(),
            mc.player.getYRot(),
            mc.player.getXRot()
          };
      cameraDimension = mc.level.dimension();
    }
  }

  /** The dimension the remembered camera position was in. */
  private static Object cameraDimension;

  /**
   * Whether the rebuilt world is the dimension the camera was remembered in: a seek back to before
   * a world change must not carry coordinates into the other world.
   */
  private static boolean sameDimension(Minecraft mc, double[] remembered) {
    return remembered != null && mc.level != null && mc.level.dimension().equals(cameraDimension);
  }

  public static boolean isActive() {
    return current != null;
  }

  /**
   * Loads a recording and connects the client to it. Leaves the current world first. Client thread
   * only.
   *
   * @throws IOException if the archive cannot be read
   * @throws IllegalArgumentException if the recording cannot be played on this game version
   */
  public static void start(Minecraft mc, Path archivePath) throws IOException {
    if (current != null) {
      throw new IllegalStateException("A replay is already playing");
    }
    RecordingMetadata meta;
    List<Frame> frames;
    try (RecordingArchive archive = RecordingArchive.open(archivePath);
        FrameStreamReader reader = archive.openStream()) {
      meta = archive.metadata();
      frames = reader.readAll();
    }
    int protocol = SharedConstants.getProtocolVersion();
    if (meta.protocolVersion != protocol) {
      throw new IllegalArgumentException(
          "Recorded with Minecraft "
              + meta.minecraftVersion
              + " (protocol "
              + meta.protocolVersion
              + "); this game uses protocol "
              + protocol);
    }
    ReplayScript script = ReplayScript.of(frames);
    // Which packets a later one makes pointless (ADR 0024); seeks leave those out once it is known.
    Thread supersession =
        new Thread(
            () -> {
              try {
                script.setDeadAt(Supersession.deadAt(script.timeline(), new PacketScopes()));
              } catch (RuntimeException e) {
                LOGGER.warn("Could not work out superseded packets; seeks send everything", e);
              }
            },
            "Reizo supersession");
    supersession.setDaemon(true);
    supersession.start();
    io.github.thexykril.reizo.core.playback.ViewTrack view =
        io.github.thexykril.reizo.core.playback.ViewTrack.of(frames);

    if (mc.level != null || mc.getConnection() != null) {
      mc.disconnectWithProgressScreen();
    }

    ReplayServer server =
        new ReplayServer(
            script,
            cameraProfile(mc),
            recordedPlayer(mc, meta),
            meta.localPlayerName != null ? meta.localPlayerName : mc.getUser().getName(),
            new PlaybackClock(System::nanoTime),
            () -> {
              ClientPacketListener listener = playListener;
              return listener == null ? null : listener.registryAccess();
            },
            ReplayPlayback::onServerClosed);
    current = server;
    metadata = meta;
    archive = archivePath;
    rewindsSeen = 0;
    PovView.setTrack(view);
    HudInputs.setTrack(io.github.thexykril.reizo.core.playback.InputTrack.of(frames));
    HudSystem.setTrack(io.github.thexykril.reizo.core.playback.SystemTrack.of(frames));
    java.util.List<Integer> markerTimes = new java.util.ArrayList<>();
    if (meta.markers != null) {
      meta.markers.forEach(m -> markerTimes.add(m.timeMs));
    }
    highlights = io.github.thexykril.reizo.core.timeline.Highlights.of(frames, markerTimes);
    ChatScan.collect(frames);
    ReplayEditor.open(archivePath, meta);
    ReplayCamera.reset();
    HudSubject.reset();
    playListener = null;
    enteredWorld = false;
    pauseOnceShown = io.github.thexykril.reizo.fabric.RecorderClient.get().config().startReplaysPaused;
    PacketTap.setSuppressed(true);
    server.start();

    // The name stands in for the server's: it is what the socket mode's connecting screen shows
    // (OneClient's shows the name and the address), and "127.0.0.1" there read like a network join.
    String shown =
        meta.name != null && !meta.name.isBlank()
            ? meta.name
            : archivePath.getFileName().toString().replaceFirst("\\.reizo$", "");
    ServerData data = new ServerData(shown, "Reizo replay", ServerData.Type.OTHER);
    LOGGER.info("Playing {} ({} ms)", archivePath.getFileName(), script.durationMs());
    if (server.usesSocket()) {
      ConnectScreen.startConnecting(
          new TitleScreen(),
          mc,
          //? if >=26.4 {
          /*new ServerAddress(
              "127.0.0.1", server.port(), net.minecraft.network.QueryProperties.EMPTY),
          *///?} else {
          new ServerAddress("127.0.0.1", server.port()),
          //?}
          data,
          false,
          null);
    } else {
      ReplayJoin.join(mc, server, data);
    }
  }

  /** Playback speeds the speed keys step through. */
  static final double[] SPEEDS = {0.125, 0.25, 0.5, 1, 2, 4, 8};

  /** Pauses or resumes the running replay. Returns true if it is now paused. */
  public static boolean togglePause() {
    ReplayServer server = current;
    if (server == null) {
      return false;
    }
    boolean pause = server.clock().isRunning() || server.isHeld();
    server.setPaused(pause);
    return pause;
  }

  /**
   * Steps the speed of the running replay up or down one step. Returns the new speed, or 0 when no
   * replay is running.
   */
  public static double stepSpeed(int direction) {
    ReplayServer server = current;
    if (server == null) {
      return 0;
    }
    double speed = server.userSpeed();
    int index = 0;
    for (int i = 0; i < SPEEDS.length; i++) {
      if (Math.abs(SPEEDS[i] - speed) < Math.abs(SPEEDS[index] - speed)) {
        index = i;
      }
    }
    index = Math.max(0, Math.min(SPEEDS.length - 1, index + Integer.signum(direction)));
    server.setSpeed(SPEEDS[index]);
    return SPEEDS[index];
  }

  /** Called when any connection enters the play phase; the replay needs its registries. */
  public static void onPlayInit(ClientPacketListener listener) {
    if (current != null) {
      playListener = listener;
    }
  }

  /**
   * Called when a play connection ends. Ends the replay when it was the replay's connection: the
   * client may keep the socket half-open for a while, so the server cannot rely on seeing it close.
   */
  public static void onPlayDisconnect(ClientPacketListener listener) {
    ReplayServer server = current;
    if (server != null && listener == playListener && !server.isReconfiguring()) {
      server.close();
    }
  }

  /** The Reizo screen open on the last tick, kept to reopen it after a backwards seek. */
  private static net.minecraft.client.gui.screens.Screen lastReizoScreen;

  private static net.minecraft.client.gui.screens.Screen screenBeforeRestart;

  private static int rewindsSeen;

  /** Ticks left to wait for the world's loading screen to close before reopening. */
  private static int reopenTicks;

  /** The Reizo screen open on the last tick, or null. */
  static net.minecraft.client.gui.screens.Screen lastReizoScreen() {
    return lastReizoScreen;
  }

  /**
   * A Reizo screen opened in place of the one that was open (the render screen in place of the
   * editor): a world change brings this one back, not the one before.
   */
  public static void rememberScreen(net.minecraft.client.gui.screens.Screen screen) {
    lastReizoScreen = screen;
    if (screenBeforeRestart != null) {
      screenBeforeRestart = screen;
    }
  }

  private static void reopenScreen(Minecraft mc) {
    if (WorldChangeCover.active()) {
      // The cover brings the editor back itself once the new world is ready.
      reopenTicks = 0;
      screenBeforeRestart = null;
      return;
    }
    if (reopenTicks > 0 && WorldChangeCover.vanillaLoading(mc.screen)) {
      return; // still loading: wait however long it takes
    }
    if (reopenTicks > 0) {
      reopenTicks--;
      if (mc.screen == null) {
        mc.setScreen(screenBeforeRestart);
        reopenTicks = 0;
      }
      if (reopenTicks == 0) {
        screenBeforeRestart = null;
      }
      return;
    }
    if (lastReizoScreen != null && isLevelLoading(mc.screen)) {
      // A recorded change of world opened the level loading screen over the editor (or a Reizo
      // panel): it comes back once the new world shows.
      screenBeforeRestart = lastReizoScreen;
      reopenTicks = 200;
      return;
    }
    lastReizoScreen =
        mc.screen != null
                && mc.screen.getClass().getName().startsWith("io.github.thexykril.reizo.")
            ? mc.screen
            : null;
  }

  private static boolean isLevelLoading(net.minecraft.client.gui.screens.Screen screen) {
    return screen instanceof net.minecraft.client.gui.screens.LevelLoadingScreen;
  }

  /**
   * Called every client tick. Ends the replay once the client has left the replay world, whichever
   * way it left (the disconnect events above do not always fire promptly for a socket connection).
   */
  public static void tick(Minecraft mc) {
    ReplayServer server = current;
    if (server == null) {
      return;
    }
    boolean inWorld = mc.level != null && mc.getConnection() != null;
    if (server.isReconfiguring()) {
      // A backwards seek rebuilds the world: it is gone until the new login packet arrives.
      if (levelBeforeRestart == null) {
        // The editor (or a Reizo panel) open before the seek comes back after it (the cover
        // brings it back when there is one).
        screenBeforeRestart = WorldChangeCover.active() ? null : lastReizoScreen;
        reopenTicks = 0;
        // First tick of the restart: remember where the free camera was in the old world, so the
        // seek does not move it. A recorded server switch goes to
        // another world, so the camera is not carried over.
        levelBeforeRestart = mc.level == null ? NO_LEVEL : mc.level;
        if (server.isSwitchingServers()) {
          // A recorded server switch goes to another world: an older remembered position (from a
          // forwards seek, say) would drop the camera somewhere meaningless there.
          cameraBeforeRestart = null;
        } else if (!server.oldWorldGone()) {
          // Refresh it if the old world is still there; otherwise keep what the seek remembered.
          rememberCamera(mc);
        }
      }
      // Not "a different level than on the first tick": during an export the client does not tick
      // while it waits for the new world, so the first tick can already see it.
      if (inWorld && server.oldWorldGone()) {
        LOGGER.info(
            server.isSwitchingServers()
                ? "Replay world rebuilt after a recorded server switch"
                : "Replay world rebuilt after a backwards seek");
        server.restartDone();
        // The chosen view (POV, follow) comes back once the recorded player is there again.
        ReplayCamera.worldRebuilt();
        reopenTicks = screenBeforeRestart == null ? 0 : 100;
        // Recorded respawns can replace the camera player shortly after: keep the camera where it
        // was for a second, re-applying it to each new player entity.
        cameraRestoreTicks =
            cameraBeforeRestart == null || !sameDimension(mc, cameraBeforeRestart) ? 0 : 20;
        if (cameraRestoreTicks == 0) {
          cameraBeforeRestart = null;
        }
        cameraRestoredTo = null;
      }
      return;
    }
    levelBeforeRestart = null;
    int rewinds = server.inPlaceRewinds();
    if (rewinds != rewindsSeen) {
      // Rewound in place: the chat showed messages from later on; the replay sends again those
      // from just before the target.
      rewindsSeen = rewinds;
      io.github.thexykril.reizo.fabric.compat.Compat.clearChat(mc);
      cameraBeforeRestart = null;
    }
    reopenScreen(mc);
    if (cameraRestoreTicks > 0) {
      cameraRestoreTicks--;
      if (mc.player != null && mc.player != cameraRestoredTo) {
        double[] c = cameraBeforeRestart;
        mc.player.snapTo(c[0], c[1], c[2], (float) c[3], (float) c[4]);
        cameraRestoredTo = mc.player;
      }
      if (cameraRestoreTicks == 0) {
        cameraBeforeRestart = null;
        cameraRestoredTo = null;
      }
    }
    if (inWorld) {
      enteredWorld = true;
      if (pauseOnceShown && mc.player != null && !isLevelLoading(mc.screen)) {
        pauseOnceShown = false;
        server.setPaused(true);
      }
      ReplayCamera.tick(mc);
      PovHands.tick(mc);
      PovView.tick(mc);
      ReplayEditor.followClips(server);
      ReplayEditor.tick(mc);
    } else if (enteredWorld) {
      server.close();
    }
  }

  /** Called when a configuration-phase connection ends: a replay that never reached play. */
  public static void onConfigurationDisconnect() {
    ReplayServer server = current;
    if (server != null && playListener == null) {
      server.close();
    }
  }

  /**
   * The client's player in a replay is a camera, not the recorded player, so it gets its own UUID
   * (the recorded player is a separate entity with the recorded UUID).
   */
  private static GameProfile cameraProfile(Minecraft mc) {
    UUID id = UUID.nameUUIDFromBytes(("reizo-camera:" + mc.getUser().getName()).getBytes());
    return new GameProfile(id, mc.getUser().getName());
  }

  private static UUID recordedPlayer(Minecraft mc, RecordingMetadata meta) {
    if (meta.localPlayerUuid != null) {
      try {
        return UUID.fromString(meta.localPlayerUuid);
      } catch (IllegalArgumentException e) {
        LOGGER.warn("Recording has an invalid player UUID; using the current player");
      }
    }
    return mc.getUser().getProfileId();
  }

  private static void onServerClosed() {
    current = null;
    metadata = null;
    lastReizoScreen = null;
    screenBeforeRestart = null;
    reopenTicks = 0;
    ReplayEditor.close();
    ChatScan.clear();
    playListener = null;
    PovHands.reset();
    PovView.setTrack(null);
    HudInputs.setTrack(null);
    HudSystem.setTrack(null);
    ReplayCamera.reset();
    HudSubject.reset();
    WorldChangeCover.reset();
    PacketTap.setSuppressed(false);
    LOGGER.info("Replay stopped");
  }
}
