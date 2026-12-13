/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.gametest;

import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.effects.Grade;
import io.github.thexykril.reizo.core.effects.PropertyTracks;
import io.github.thexykril.reizo.core.export.ExportFormat;
import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameStreamReader;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.LocalPlayerState;
import io.github.thexykril.reizo.core.format.ProtocolPhase;
import io.github.thexykril.reizo.core.format.RecordingMetadata;
import io.github.thexykril.reizo.core.recording.RecordingSession;
import io.github.thexykril.reizo.core.storage.RecordingArchive;
import io.github.thexykril.reizo.core.timeline.Sequence;
import io.github.thexykril.reizo.fabric.RecorderClient;
import io.github.thexykril.reizo.core.timeline.Sequence;
import io.github.thexykril.reizo.fabric.export.ExportControls;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import io.github.thexykril.reizo.fabric.playback.EffectRenderer;
import io.github.thexykril.reizo.fabric.playback.PathVisualizer;
import io.github.thexykril.reizo.fabric.playback.ReplayCamera;
import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import io.github.thexykril.reizo.fabric.playback.ReplayServer;
import io.github.thexykril.reizo.fabric.ui.ExportSettingsView;
import io.github.thexykril.reizo.fabric.ui.ReplayBrowserView;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.EntityType;
import net.minecraft.client.CameraType;
//? if >=1.21.11 {
import net.minecraft.client.GraphicsPreset;
//?}
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Options;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.world.level.GameType;
import com.mojang.blaze3d.platform.InputConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * End-to-end recording tests in a real Minecraft client with an integrated server.
 *
 * <p>These verify the vertical slice up to "stop and save": packets are captured from the real
 * network pipeline, the file is finalized, and every recorded packet decodes again with Minecraft's
 * own codecs (byte-exact capture). The recordings are then played back through the replay server,
 * including the camera, pause and speed keys.
 */
public final class RecordingGameTest implements FabricClientGameTest {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/GameTest");

  @Override
  public void runTest(ClientGameTestContext context) {
    useCheapRendering(context);
    if ("speed".equals(System.getenv("REIZO_GAMETEST_ONLY"))) {
      // Local iteration on the world-speed checks only.
      context.runOnClient(mc -> RecorderClient.get().config().startReplaysPaused = false);
      checkWorldSpeed(context);
      return;
    }
    // Most checks watch playback run; playBack turns "start paused" back on to test it.
    context.runOnClient(mc -> RecorderClient.get().config().startReplaysPaused = false);
    Path archive = recordFromJoin(context);
    playBack(context, archive);
    recordOnDedicatedServer(context);
    exportAcrossEndExit(context, recordEndExit(context));
    Path walk = recordMidSessionWhileWalking(context);
    playNetworkShapedRecordings(context, walk);
    saveShadowAfterWalking(context);
    browseAndPlay(context);
    recoverAfterCrash(context);
    checkWorldSpeed(context);
    measureRecordingCost(context);
  }

  /**
   * Performance baseline, headless: what recording costs the game while walking for 10 s, then what
   * shadow recording costs. Logs the numbers (docs/TESTING.md has the ones from real machines) and
   * fails only on gross regressions, since CI machines are slow and shared.
   */
  private void measureRecordingCost(ClientGameTestContext context) {
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getClientWorld().waitForChunksDownload();
      context.waitTicks(20);
      io.github.thexykril.reizo.fabric.capture.RecorderStats.reset();
      context.runOnClient(mc -> RecorderClient.get().toggleRecording());
      RecordingSession session = context.computeOnClient(mc -> RecorderClient.get().session());
      check(session != null, "recording did not start");
      long start = System.nanoTime();
      context.getInput().holdKeyFor(options -> options.keyUp, 200);
      double seconds = (System.nanoTime() - start) / 1e9;
      var rec = io.github.thexykril.reizo.fabric.capture.RecorderStats.snapshot();
      context.runOnClient(mc -> RecorderClient.get().toggleRecording());
      Path archive = await(context, session);
      long bytes;
      try {
        bytes = Files.size(archive);
      } catch (java.io.IOException e) {
        throw new AssertionError(e);
      }
      double mbPerMin = bytes / 1048576.0 / seconds * 60;
      check(
          session.droppedFrames() == 0, "recording dropped " + session.droppedFrames() + " frames");

      io.github.thexykril.reizo.fabric.capture.RecorderStats.reset();
      context.runOnClient(
          mc -> {
            RecorderClient.get().config().shadowEnabled = true;
            RecorderClient.get().config().shadowSeconds = 30;
            RecorderClient.get().applyShadowSettings();
          });
      context.getInput().holdKeyFor(options -> options.keyDown, 200);
      var shadow = io.github.thexykril.reizo.fabric.capture.RecorderStats.snapshot();
      long shadowBytes = context.computeOnClient(mc -> RecorderClient.get().shadow().bytes());
      context.runOnClient(
          mc -> {
            RecorderClient.get().config().shadowEnabled = false;
            RecorderClient.get().applyShadowSettings();
          });
      LOGGER.info(
          "measureRecordingCost OK: recording {} MB/min ({} bytes in {} s), {} us per tick over {}"
              + " ticks, {} us per packet over {} packets; shadow {} us per tick (segment"
              + " snapshots included), {} KB in memory",
          String.format("%.2f", mbPerMin),
          bytes,
          String.format("%.1f", seconds),
          String.format("%.1f", rec.microsPerTick()),
          rec.ticks(),
          String.format("%.2f", rec.microsPerPacket()),
          rec.packets(),
          String.format("%.1f", shadow.microsPerTick()),
          shadowBytes / 1024);
      check(rec.microsPerTick() < 2000, "recording costs " + rec.microsPerTick() + " us per tick");
      check(rec.microsPerPacket() < 500, "capture costs " + rec.microsPerPacket() + " us/packet");
      check(mbPerMin < 30, "recording writes " + mbPerMin + " MB/min");
    }
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
  }

  /**
   * Crash recovery. A killed game leaves its working directory with whatever had reached the disk
   * and no live lock owner. The test makes that state by copying a live recording's working
   * directory mid-recording, without its lock, and appending half a block of garbage like a write
   * cut short. Startup recovery must salvage it into a playable recording marked RECOVERED.
   */
  private void recoverAfterCrash(ClientGameTestContext context) {
    RecordingSession session;
    RegistryAccess registries;
    Path crashed;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getClientWorld().waitForChunksDownload();
      context.waitTicks(10);
      context.runOnClient(mc -> RecorderClient.get().toggleRecording());
      session = context.computeOnClient(mc -> RecorderClient.get().session());
      check(session != null, "recording did not start");
      registries = context.computeOnClient(mc -> mc.getConnection().registryAccess());
      context.runOnClient(mc -> RecorderClient.get().addMarker("before the crash"));
      context.getInput().holdKeyFor(options -> options.keyUp, 20);
      // Past the flush (1 s) and metadata (5 s) intervals, so both are on disk.
      context.waitTicks(130);
      Path root = context.computeOnClient(mc -> RecorderClient.get().storage().root());
      Path live = root.resolve("working").resolve(session.id());
      check(Files.isDirectory(live), "no working directory at " + live);
      crashed = root.resolve("working").resolve(session.id() + "-crashed");
      try {
        Files.createDirectories(crashed);
        Files.copy(live.resolve("meta.json"), crashed.resolve("meta.json"));
        byte[] stream = Files.readAllBytes(live.resolve("stream.bin"));
        check(stream.length > 0, "nothing flushed to disk after 6 s");
        byte[] torn = new byte[stream.length + 300];
        System.arraycopy(stream, 0, torn, 0, stream.length);
        for (int i = stream.length; i < torn.length; i++) {
          torn[i] = (byte) (i * 31);
        }
        Files.write(crashed.resolve("stream.bin"), torn);
      } catch (java.io.IOException e) {
        throw new AssertionError(e);
      }
      context.runOnClient(mc -> RecorderClient.get().toggleRecording());
    }
    await(context, session);
    int recovered = context.computeOnClient(mc -> RecorderClient.get().recoverAbandonedNow());
    check(recovered == 1, "recovered " + recovered + " recordings, expected 1");
    check(!Files.exists(crashed), "working directory left after recovery");
    Path archive;
    try (var files = Files.list(crashed.getParent().getParent())) {
      archive =
          files
              .filter(f -> f.toString().endsWith(".reizo"))
              .filter(f -> metadata(f).state == RecordingMetadata.State.RECOVERED)
              .findFirst()
              .orElseThrow(() -> new AssertionError("no recovered recording"));
    } catch (java.io.IOException e) {
      throw new AssertionError(e);
    }
    Stats stats = verifyArchive(archive, registries);
    RecordingMetadata meta = metadata(archive);
    check(
        stats.packetNames.getOrDefault("ClientboundLevelChunkWithLightPacket", 0) > 0,
        "recovered recording has no chunks");
    check(stats.localPlayerFrames > 0, "recovered recording has no player frames");
    check(meta.markers.size() == 1, "marker lost in recovery");
    check(meta.durationMs > 1000, "recovered duration " + meta.durationMs);
    // The recovered file plays like any other.
    context.runOnClient(
        mc -> {
          try {
            ReplayPlayback.start(mc, archive);
          } catch (java.io.IOException e) {
            throw new AssertionError("could not start the recovered replay", e);
          }
        });
    context.waitFor(
        mc -> {
          ReplayServer replay = ReplayPlayback.current();
          return replay != null
              && replay.script().finished()
              && mc.level != null
              && mc.screen == null
              && mc.level.getChunkSource().getLoadedChunksCount() > 0;
        },
        20 * 60);
    if (!ReplayServer.SOCKET) {
      // ADR 0020: joined in memory, but the client treats the replay as a real server (so it
      // applies the tags the replay sends, for one).
      context.runOnClient(
          mc -> {
            net.minecraft.network.Connection c = mc.getConnection().getConnection();
            check(
                io.github.thexykril.reizo.fabric.playback.ReplayJoin.isReplay(c),
                "replay connection is not the in-memory one: " + c.getRemoteAddress());
            check(!c.isMemoryConnection(), "replay connection counts as the integrated server");
            check(
                !mc.level
                    .registryAccess()
                    .lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK)
                    .getTags()
                    .findAny()
                    .isEmpty(),
                "replay has no block tags");
          });
    }
    context.runOnClient(Minecraft::disconnectWithProgressScreen);
    context.waitFor(mc -> !ReplayPlayback.isActive(), 20 * 30);
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
    LOGGER.info("recoverAfterCrash OK: {} -> {}", archive.getFileName(), stats);
  }

  /**
   * Shadow recording: with it on, walking is kept in memory without recording, and the pause menu's
   * "Save last" button writes it as a recording that starts with a world snapshot.
   */
  private void saveShadowAfterWalking(ClientGameTestContext context) {
    context.runOnClient(
        mc -> {
          RecorderClient.get().config().shadowEnabled = true;
          RecorderClient.get().config().shadowSeconds = 30;
          RecorderClient.get().applyShadowSettings();
        });
    java.util.concurrent.CompletableFuture<Path> saved;
    RegistryAccess registries;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getClientWorld().waitForChunksDownload();
      context.waitFor(mc -> !RecorderClient.get().shadow().isEmpty(), 20 * 5);
      long snapshotBytes = context.computeOnClient(mc -> RecorderClient.get().shadow().bytes());
      context.getInput().holdKeyFor(options -> options.keyUp, 40);
      context.waitTicks(5);
      check(
          context.computeOnClient(mc -> RecorderClient.get().session()) == null,
          "shadow must not start a recording");
      registries = context.computeOnClient(mc -> mc.getConnection().registryAccess());
      context.runOnClient(
          mc -> mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
      context.waitTicks(2);
      saved =
          context.computeOnClient(
              mc -> {
                var button =
                    net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(mc.screen).stream()
                        .filter(
                            b ->
                                b.getMessage().getContents()
                                        instanceof
                                        net.minecraft.network.chat.contents.TranslatableContents t
                                    && t.getKey().equals("reizo.menu.save_shadow"))
                        .findFirst()
                        .orElseThrow(() -> new AssertionError("no shadow save button"));
                check(button.active, "shadow save button is inactive");
                // The button saves and closes the menu; call the same method to get its result.
                mc.setScreen(null);
                return RecorderClient.get().saveShadow();
              });
      LOGGER.info("Shadow buffer after join: {} KB", snapshotBytes / 1024);
    }
    context.waitFor(mc -> saved.isDone(), 20 * 30);
    Path archive = saved.join();
    check(archive != null, "shadow save wrote nothing");
    Stats stats = verifyArchive(archive, registries);
    RecordingMetadata meta = metadata(archive);
    check(meta.startSnapshot && !meta.completeFromJoin, "shadow save must start with a snapshot");
    check(
        stats.packetNames.getOrDefault("ClientboundLevelChunkWithLightPacket", 0) > 0,
        "shadow snapshot has no chunks: " + stats.packetNames);
    check(stats.localPlayerFrames >= 10, "too few local player frames: " + stats.localPlayerFrames);
    check(stats.viewFrames >= 1, "the recording has no per-frame view");
    check(
        stats.lastPlayer.distanceSq(stats.firstPlayer) > 1.0, "player did not move in shadow save");
    check(meta.durationMs >= 2000, "shadow save too short: " + meta.durationMs);
    context.runOnClient(
        mc -> {
          RecorderClient.get().config().shadowEnabled = false;
          RecorderClient.get().applyShadowSettings();
          check(RecorderClient.get().shadow() == null, "shadow not turned off");
        });
    LOGGER.info(
        "saveShadowAfterWalking OK: {} -> {} ({} ms)",
        archive.getFileName(),
        stats,
        meta.durationMs);
  }

  /**
   * Opens the replay browser from the title screen button, checks it lists the recordings made
   * above, and plays the newest one with the Play button.
   */
  private Screen browserBeforeSettings;

  private void browseAndPlay(ClientGameTestContext context) {
    context.waitFor(
        mc -> mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen, 20 * 10);
    checkMainMenuEntries(context);
    context.runOnClient(
        mc -> {
          pressButton(mc, "reizo.menu.replays");
        });
    context.waitFor(mc -> mc.screen instanceof ReplayBrowserView, 20 * 5);
    context.waitTicks(2);
    context.takeScreenshot("reizo-replay-browser");
    // Reizo's settings open from the browser: its page in OneConfig's menu.
    context.runOnClient(
        mc -> {
          browserBeforeSettings = mc.screen;
          io.github.thexykril.reizo.fabric.ui.Replays.openSettings();
        });
    context.waitTicks(20);
    context.takeScreenshot("reizo-client-settings");
    String settingsScreen =
        context.computeOnClient(
            mc -> mc.screen == null ? "none" : mc.screen.getClass().getName());
    check(
        context.computeOnClient(
            mc -> org.polyfrost.oneconfig.api.ui.v1.OneConfigUI.isOneConfigScreen(mc.screen)),
        "settings did not open OneConfig's menu: " + settingsScreen);
    context.runOnClient(mc -> mc.setScreen(browserBeforeSettings));
    context.waitFor(mc -> mc.screen instanceof ReplayBrowserView, 20 * 5);
    int listed = context.computeOnClient(mc -> ((ReplayBrowserView) mc.screen).entries().size());
    check(listed >= 2, "browser lists " + listed + " recordings, expected at least 2");
    context.runOnClient(
        mc -> {
          ReplayBrowserView browser = (ReplayBrowserView) mc.screen;
          browser.select(0);
          browser.pressPlay();
        });
    context.waitFor(
        mc ->
            ReplayPlayback.isActive()
                && ReplayPlayback.current().script().finished()
                && mc.level != null
                && mc.player != null,
        20 * 60);
    context.waitTicks(10);
    context.takeScreenshot("reizo-replay-playing");
    exportVideo(context);
    context.runOnClient(Minecraft::disconnectWithProgressScreen);
    context.waitFor(mc -> !ReplayPlayback.isActive(), 20 * 30);
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
    LOGGER.info("browseAndPlay OK: {} recordings listed", listed);
  }

  /**
   * The "Open replays" key on the title screen, and the "Replays" button and key on a main menu
   * that replaces the title screen (OneClient's, matched by class name).
   */
  private void checkMainMenuEntries(ClientGameTestContext context) {
    check(
        io.github.thexykril.reizo.fabric.ui.MenuButtons.isReplacementMainMenuClass(
            "org.polyfrost.oneclient.gui.OneClientMenuScreen"),
        "OneClient's menu screen is not recognized");
    context.runOnClient(
        mc -> {
          var key = io.github.thexykril.reizo.fabric.ui.RecorderKeys.openReplays();
          key.setKey(
              com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(
                  com.mojang.blaze3d.platform.InputConstants.KEY_F7));
          net.minecraft.client.KeyMapping.resetMapping();
        });
    try {
      context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F7);
      context.waitFor(mc -> mc.screen instanceof ReplayBrowserView, 20 * 5);
      context.runOnClient(mc -> mc.setScreen(new OneclientMenuStub()));
      context.waitTicks(2);
      context.takeScreenshot("reizo-replacement-main-menu");
      context.runOnClient(mc -> pressButton(mc, "reizo.menu.replays"));
      context.waitFor(mc -> mc.screen instanceof ReplayBrowserView, 20 * 5);
      context.runOnClient(mc -> mc.setScreen(new OneclientMenuStub()));
      context.waitTicks(2);
      context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F7);
      context.waitFor(mc -> mc.screen instanceof ReplayBrowserView, 20 * 5);
    } finally {
      context.runOnClient(
          mc -> {
            io.github.thexykril.reizo.fabric.ui.RecorderKeys.openReplays()
                .setKey(com.mojang.blaze3d.platform.InputConstants.UNKNOWN);
            net.minecraft.client.KeyMapping.resetMapping();
            mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
          });
    }
    context.waitFor(
        mc -> mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen, 20 * 10);
    LOGGER.info("checkMainMenuEntries OK");
  }

  /** Stands in for a main menu that replaces the title screen; matched by its class name. */
  private static final class OneclientMenuStub extends net.minecraft.client.gui.screens.Screen {
    OneclientMenuStub() {
      super(net.minecraft.network.chat.Component.literal("Main menu"));
    }
  }

  /**
   * CI runners render in software (llvmpipe) on few cores. The client gametest runs the integrated
   * server in lockstep with client ticks, so expensive frames starve world loading until it times
   * out. The test checks recording, not visuals, so render as cheaply as possible.
   */
  private static void useCheapRendering(ClientGameTestContext context) {
    context.runOnClient(
        mc -> {
          Options options = mc.options;
          //? if >=1.21.11 {
          options.applyGraphicsPreset(GraphicsPreset.FAST);
          //?} else {
          /*options.graphicsMode().set(net.minecraft.client.GraphicsStatus.FAST);
          *///?}
          options.enableVsync().set(false);
          options.framerateLimit().set(10);
          options.renderDistance().set(2);
          options.simulationDistance().set(5);
          options.mipmapLevels().set(0);
          options.biomeBlendRadius().set(0);
          options.particles().set(ParticleStatus.MINIMAL);
        });
  }

  /**
   * Multiplayer: auto-record on joining a real dedicated server over the network (with its packet
   * compression), see an entity the server spawns during the recording, and play it back.
   */
  private void recordOnDedicatedServer(ClientGameTestContext context) {
    context.runOnClient(mc -> RecorderClient.get().config().autoRecordOnJoin = true);
    RecordingSession session;
    RegistryAccess registries;
    java.util.Properties properties = new java.util.Properties();
    // The server takes the client back after a transfer, as a network's next server would.
    properties.setProperty("accepts-transfers", "true");
    try (TestDedicatedServerContext server = context.worldBuilder().createServer(properties);
        TestServerConnection connection = server.connect()) {
      connection.getClientWorld().waitForChunksDownload();
      context.waitTicks(10);
      session = context.computeOnClient(mc -> RecorderClient.get().session());
      check(session != null, "auto-record did not start on a dedicated server");
      registries = context.computeOnClient(mc -> mc.getConnection().registryAccess());
      server.runOnServer(
          s -> {
            var player = s.getPlayerList().getPlayers().get(0);
            var pig =
                EntityType.PIG.create(
                    player.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            pig.setPos(player.getX() + 2, player.getY(), player.getZ());
            pig.setNoAi(true);
            pig.setCustomName(net.minecraft.network.chat.Component.literal("reizo-pig"));
            player.level().addFreshEntity(pig);
          });
      context.waitFor(mc -> findPig(mc) != null, 20 * 10);
      context.waitTicks(20);
      // A server switch behind a proxy: the server sends the client back to configuration and
      // then into a world again. The recording carries on through it.
      server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).connection.switchToConfig());
      context.waitFor(mc -> mc.getConnection() == null || mc.level == null, 20 * 10);
      for (int i = 0; i < 100 && !returnToWorld(server); i++) {
        context.waitTicks(1);
      }
      context.waitFor(mc -> mc.level != null && mc.player != null && mc.screen == null, 20 * 30);
      connection.getClientWorld().waitForChunksDownload();
      context.waitTicks(10);
      check(
          context.computeOnClient(mc -> RecorderClient.get().session()) == session,
          "the recording did not carry on through the server switch");
      server.runOnServer(
          s -> {
            var player = s.getPlayerList().getPlayers().get(0);
            var pig =
                EntityType.PIG.create(
                    player.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            pig.setPos(player.getX() - 2, player.getY(), player.getZ());
            pig.setNoAi(true);
            pig.setCustomName(net.minecraft.network.chat.Component.literal("reizo-pig-2"));
            player.level().addFreshEntity(pig);
          });
      context.waitFor(mc -> findPig(mc, "reizo-pig-2") != null, 20 * 10);
      context.waitTicks(20);
      // A world change on the same server (a portal, or a network moving the player with a
      // respawn): the replay camera must follow the player into the other world.
      server.runOnServer(
          s ->
              s.getCommands()
                  .performPrefixedCommand(
                      s.createCommandSourceStack(),
                      "execute in minecraft:the_nether run tp @a 0 128 0"));
      context.waitFor(
          mc -> mc.level != null && mc.level.dimension() == net.minecraft.world.level.Level.NETHER,
          20 * 20);
      context.waitTicks(30);
      // A network's transfer to another server (here the same one): the client leaves and joins
      // again, and the recording carries on through it.
      Object before = context.computeOnClient(Minecraft::getConnection);
      server.runOnServer(
          s ->
              s.getPlayerList()
                  .getPlayers()
                  .get(0)
                  .connection
                  .send(
                      new net.minecraft.network.protocol.common.ClientboundTransferPacket(
                          "127.0.0.1",
                          s.getPort()
                          //? if >=26.4 {
                          /*, java.util.Map.of()
                          *///?}
                          )));
      context.waitFor(
          mc ->
              mc.getConnection() != null
                  && mc.getConnection() != before
                  && mc.level != null
                  && mc.player != null
                  && mc.screen == null,
          20 * 30);
      context.waitTicks(30);
      check(
          context.computeOnClient(mc -> RecorderClient.get().session()) == session,
          "the recording did not carry on through the transfer");
    } finally {
      context.runOnClient(mc -> RecorderClient.get().config().autoRecordOnJoin = false);
    }
    Path archive = await(context, session);
    Stats stats = verifyArchive(archive, registries);
    RecordingMetadata meta = metadata(archive);
    check("multiplayer".equals(meta.serverType), "server type " + meta.serverType);
    check(meta.completeFromJoin, "server join recording should be complete");
    check(
        stats.packetNames.getOrDefault("ClientboundLevelChunkWithLightPacket", 0) > 0,
        "no chunks recorded from the server");
    check(
        stats.packetNames.getOrDefault("ClientboundAddEntityPacket", 0) > 0,
        "no entities recorded from the server: " + stats.packetNames.keySet());
    check(stats.localPlayerFrames > 0, "no local player frames on the server");

    context.runOnClient(
        mc -> {
          try {
            ReplayPlayback.start(mc, archive);
          } catch (java.io.IOException e) {
            throw new AssertionError("could not start replay", e);
          }
        });
    // The second server's world: the follow view chosen before the switch comes back there.
    context.waitFor(mc -> findPig(mc, "reizo-pig-2") != null && mc.screen == null, 20 * 60);
    context.runOnClient(
        mc ->
            io.github.thexykril.reizo.fabric.playback.ReplayCamera.set(
                mc, io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.FOLLOW));
    context.waitFor(
        mc -> {
          ReplayServer replay = ReplayPlayback.current();
          return replay != null
              && replay.script().finished()
              && mc.level != null
              && mc.screen == null
              && mc.level.dimension() == net.minecraft.world.level.Level.NETHER;
        },
        20 * 60);
    context.waitTicks(20);
    context.runOnClient(
        mc -> {
          check(
              io.github.thexykril.reizo.fabric.playback.ReplayCamera.mode()
                  == io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.FOLLOW,
              "the follow view was lost on the world change: "
                  + io.github.thexykril.reizo.fabric.playback.ReplayCamera.mode());
          // Free view in the new world: the camera is with the player, not at the old world's
          // coordinates.
          io.github.thexykril.reizo.fabric.playback.ReplayCamera.set(
              mc, io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.FREE);
          var recorded = mc.level.getEntity(ReplayPlayback.current().view().recordedEntityId());
          check(recorded != null, "the recorded player is missing in the nether");
          double d = mc.player.position().distanceTo(recorded.position());
          check(d < 24, "the free camera is " + (int) d + " blocks from the player in the nether");
        });
    check(
        context.computeOnClient(mc -> ReplayPlayback.current().script().reconfigureCount()) == 2,
        "the server switch and the transfer are not both in the replay");
    // A short way back inside the last world (the nether, after both switches): played again from
    // that world's start in place, without the loading screen.
    long[] lastWorld =
        context.computeOnClient(
            mc -> ReplayPlayback.current().worldAround(ReplayPlayback.current().replayTimeMs()));
    long nowMs = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    check(lastWorld[0] > Long.MIN_VALUE, "no world change found before the nether");
    int inPlaceBefore = context.computeOnClient(mc -> ReplayPlayback.current().inPlaceRewinds());
    long back = Math.max(lastWorld[0] + 50, nowMs - 400);
    context.runOnClient(mc -> ReplayPlayback.current().seek(back));
    context.waitFor(
        mc -> ReplayPlayback.current().inPlaceRewinds() > inPlaceBefore
            || ReplayPlayback.current().isReconfiguring(),
        20 * 10);
    context.waitTicks(10);
    context.runOnClient(
        mc -> {
          check(
              ReplayPlayback.current().inPlaceRewinds() > inPlaceBefore
                  && !ReplayPlayback.current().isReconfiguring(),
              "a rewind inside the nether rebuilt the world instead of playing it in place");
          check(
              mc.level.dimension() == net.minecraft.world.level.Level.NETHER && mc.screen == null,
              "a rewind inside the nether left it: " + mc.level.dimension() + " " + mc.screen);
        });
    context.waitFor(
        mc ->
            mc.level.getEntity(ReplayPlayback.current().view().recordedEntityId()) != null,
        20 * 10);
    // The skin layers were sent when the player joined, in the first world: they stay.
    context.runOnClient(
        mc -> {
          var recorded = mc.level.getEntity(ReplayPlayback.current().view().recordedEntityId());
          byte layers =
              recorded
                  .getEntityData()
                  .get(io.github.thexykril.reizo.fabric.mixin.AvatarDataAccessors.reizo$skinLayers());
          check(layers != 0, "the recorded player lost their skin layers after the rewind");
        });
    // Back to before the switch: the first server's world, without the second pig.
    long start = context.computeOnClient(mc -> ReplayPlayback.current().script().startMs());
    context.runOnClient(mc -> ReplayPlayback.current().seek(start + 300));
    context.waitFor(
        mc ->
            !ReplayPlayback.current().isReconfiguring()
                && mc.screen == null
                && findPig(mc) != null
                && findPig(mc, "reizo-pig-2") == null,
        20 * 30);
    exportAcrossServerSwitch(context);
    context.runOnClient(Minecraft::disconnectWithProgressScreen);
    context.waitFor(mc -> !ReplayPlayback.isActive(), 20 * 30);
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
    LOGGER.info("recordOnDedicatedServer OK: {} -> {}", archive.getFileName(), stats);
  }

  /**
   * Leaving the End (an export once stopped there): the player goes to the End, takes the exit (the
   * game shows the credits; closing them asks for the respawn) and is back in the overworld for a
   * while.
   */
  private Path recordEndExit(ClientGameTestContext context) {
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getClientWorld().waitForChunksDownload();
      context.waitTicks(20);
      context.runOnClient(mc -> RecorderClient.get().toggleRecording());
      RecordingSession session = context.computeOnClient(mc -> RecorderClient.get().session());
      check(session != null, "recording did not start");
      context.waitTicks(20);
      world
          .getServer()
          .runOnServer(
              s ->
                  s.getCommands()
                      .performPrefixedCommand(
                          s.createCommandSourceStack(),
                          "execute in minecraft:the_end run tp @a 0 70 0"));
      context.waitFor(
          mc -> mc.level != null && mc.level.dimension() == net.minecraft.world.level.Level.END,
          20 * 20);
      context.waitFor(mc -> mc.screen == null, 20 * 20);
      context.waitTicks(30);
      world
          .getServer()
          .runOnServer(s -> s.getPlayerList().getPlayers().get(0).showEndCredits());
      context.waitFor(
          mc -> mc.screen instanceof net.minecraft.client.gui.screens.WinScreen, 20 * 10);
      context.waitTicks(30);
      // Closing the credits asks the server for the respawn into the overworld.
      context.runOnClient(mc -> mc.screen.onClose());
      context.waitFor(
          mc ->
              mc.level != null
                  && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD
                  && mc.screen == null,
          20 * 30);
      world.getClientWorld().waitForChunksDownload();
      context.waitTicks(40);
      context.runOnClient(mc -> RecorderClient.get().toggleRecording());
      return await(context, session);
    }
  }

  /** Exports the End exit recording whole: the export gets through the credits and the respawn. */
  private void exportAcrossEndExit(ClientGameTestContext context, Path archive) {
    if (io.github.thexykril.reizo.core.export.FfmpegCommand.locate(null, System.getenv("PATH"))
        .isEmpty()) {
      LOGGER.warn("exportAcrossEndExit SKIPPED: ffmpeg not on PATH");
      return;
    }
    context.runOnClient(
        mc -> {
          try {
            ReplayPlayback.start(mc, archive);
          } catch (java.io.IOException e) {
            throw new AssertionError("could not start replay " + archive.getFileName(), e);
          }
        });
    context.waitFor(
        mc ->
            ReplayPlayback.current() != null
                && !ReplayPlayback.current().isReconfiguring()
                && mc.level != null
                && mc.screen == null,
        20 * 60);
    context.waitTicks(20);
    java.util.concurrent.atomic.AtomicReference<ExportSession> result =
        new java.util.concurrent.atomic.AtomicReference<>();
    long[] range = new long[2];
    context.runOnClient(
        mc -> {
          var script = ReplayPlayback.current().script();
          range[0] = script.startMs();
          range[1] = script.durationMs();
          ReplayEditor.setRegion(true, range[0]);
          ReplayEditor.setRegion(false, range[1]);
          var render = ReplayEditor.project().render;
          render.fps = 10;
          render.width = 0;
          render.height = 0;
          render.crf = 35;
          render.codec = "libx264";
          render.motionBlur = 1;
          render.output = "gametest-end.mp4";
          // Read-backs that never arrive (seen with some mod setups after leaving the End) are
          // replaced by the last picture: the export still ends with every frame.
          ExportSession.dropReadBacksForTest(3, 2);
          // And answers the client never gives (seen there too): the frame goes on without one.
          io.github.thexykril.reizo.fabric.playback.ReplayServer.ignorePongsForTest(2);
          check(ExportControls.exportCurrent(mc, result::set), "export did not start");
        });
    context.waitFor(mc -> result.get() != null, 20 * 240);
    context.waitTicks(2);
    String after = context.computeOnClient(mc -> String.valueOf(mc.screen));
    ExportSession s = result.get();
    ExportSession.dropReadBacksForTest(0, 0);
    io.github.thexykril.reizo.fabric.playback.ReplayServer.ignorePongsForTest(0);
    check(s.state() == ExportSession.State.DONE, "End export ended " + s.state() + ": " + s.error());
    check(
        after.contains("RenderScreen"), "the render screen was gone after leaving the End: " + after);
    int expected =
        new io.github.thexykril.reizo.core.export.ExportPlan(range[0], range[1], 10).frameCount();
    check(
        s.framesCaptured() == expected,
        "End export captured " + s.framesCaptured() + " of " + expected);
    closeRenderScreen(context);
    context.runOnClient(Minecraft::disconnectWithProgressScreen);
    context.waitFor(mc -> !ReplayPlayback.isActive(), 20 * 30);
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
    LOGGER.info(
        "exportAcrossEndExit OK: {} frames, {} while the world loaded ({} held)",
        expected,
        s.worldWaitFrames()[0],
        s.worldWaitFrames()[1]);
  }

  /** Exports the whole replay, server switch included: every planned frame is in the video. */
  private void exportAcrossServerSwitch(ClientGameTestContext context) {
    if (io.github.thexykril.reizo.core.export.FfmpegCommand.locate(null, System.getenv("PATH"))
        .isEmpty()) {
      LOGGER.warn("exportAcrossServerSwitch SKIPPED: ffmpeg not on PATH");
      return;
    }
    java.util.concurrent.atomic.AtomicReference<ExportSession> result =
        new java.util.concurrent.atomic.AtomicReference<>();
    long[] range = new long[2];
    context.runOnClient(
        mc -> {
          var script = ReplayPlayback.current().script();
          range[0] = script.startMs();
          range[1] = script.durationMs();
          ReplayEditor.setRegion(true, range[0]);
          ReplayEditor.setRegion(false, range[1]);
          var render = ReplayEditor.project().render;
          render.fps = 10;
          render.width = 0;
          render.height = 0;
          render.crf = 35;
          render.codec = "libx264";
          render.motionBlur = 1;
          render.output = "gametest-switch.mp4";
          check(ExportControls.exportCurrent(mc, result::set), "export did not start");
        });
    context.waitFor(mc -> result.get() != null, 20 * 240);
    context.waitTicks(2);
    // The game's loading screens replaced the render screen at each switch: it came back.
    String after = context.computeOnClient(mc -> String.valueOf(mc.screen));
    check(
        after.contains("RenderScreen"),
        "the render screen did not come back after the server switch: " + after);
    closeRenderScreen(context);
    ExportSession s = result.get();
    check(s.state() == ExportSession.State.DONE, "export ended " + s.state() + ": " + s.error());
    int expected =
        new io.github.thexykril.reizo.core.export.ExportPlan(range[0], range[1], 10).frameCount();
    String frames =
        run(
            "ffprobe",
            "-v",
            "error",
            "-count_frames",
            "-select_streams",
            "v:0",
            "-show_entries",
            "stream=nb_read_frames",
            "-of",
            "csv=p=0",
            s.output().toString());
    check(
        frames.strip().equals(String.valueOf(expected)),
        "export across the switch has " + frames.strip() + " frames, expected " + expected);
    // The switch is in the video (loading screen or held picture), not cut out of it.
    check(s.worldWaitFrames()[0] > 0, "no frames were taken while the next server loaded");
    LOGGER.info(
        "exportAcrossServerSwitch OK: {} frames, {} while the world loaded ({} held)",
        expected,
        s.worldWaitFrames()[0],
        s.worldWaitFrames()[1]);
  }

  /** Sends the player waiting in configuration back into the world; false while there is none. */
  private static boolean returnToWorld(TestDedicatedServerContext server) {
    java.util.concurrent.atomic.AtomicBoolean done =
        new java.util.concurrent.atomic.AtomicBoolean();
    server.runOnServer(
        s -> {
          for (var c : s.getConnection().getConnections()) {
            if (c.getPacketListener()
                instanceof net.minecraft.server.network.ServerConfigurationPacketListenerImpl l) {
              l.returnToWorld();
              done.set(true);
            }
          }
        });
    return done.get();
  }

  private static net.minecraft.world.entity.Entity findPig(Minecraft mc) {
    return findPig(mc, "reizo-pig");
  }

  private static net.minecraft.world.entity.Entity findPig(Minecraft mc, String name) {
    if (mc.level == null) {
      return null;
    }
    for (var e : mc.level.entitiesForRendering()) {
      if (e.getType() == EntityType.PIG
          && e.getCustomName() != null
          && name.equals(e.getCustomName().getString())) {
        return e;
      }
    }
    return null;
  }

  /**
   * Slow motion and time-lapse (ADR 0042): the replay's world ticks at the speed's rate, past 20
   * ticks a second for a time-lapse, while the free camera keeps flying at its normal pace whatever
   * the world's speed. (The test drives ticks itself, so real seconds are counted as world ticks
   * times their length.)
   */
  private void checkWorldSpeed(ClientGameTestContext context) {
    RecordingSession session;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getClientWorld().waitForChunksDownload();
      context.waitTicks(20);
      context.runOnClient(mc -> RecorderClient.get().toggleRecording());
      session = context.computeOnClient(mc -> RecorderClient.get().session());
      check(session != null, "recording did not start");
      context.getInput().holdKeyFor(options -> options.keyUp, 20 * 3);
      context.runOnClient(mc -> RecorderClient.get().toggleRecording());
    }
    Path archive = await(context, session);
    context.runOnClient(
        mc -> {
          try {
            ReplayPlayback.start(mc, archive);
          } catch (java.io.IOException e) {
            throw new AssertionError("could not start replay", e);
          }
        });
    context.waitFor(
        mc ->
            ReplayPlayback.current() != null
                && mc.player != null
                && mc.screen == null
                && mc.level != null
                && mc.level.getChunkSource().getLoadedChunksCount() > 0,
        20 * 60);
    context.runOnClient(mc -> ReplayCamera.set(mc, ReplayCamera.Mode.FREE));
    StringBuilder report = new StringBuilder();
    double[] speeds = {0.25, 1, 4};
    // 10 camera ticks to reach full flying speed, then 40 measured (in world ticks).
    int[] warmUp = {3, 10, 40};
    int[] worldTicks = {10, 40, 160};
    double[] fly = new double[speeds.length];
    float[] msPerTick = new float[speeds.length];
    // The test runs ticks at its own pace while the replay's clock runs on real time, so the replay
    // itself would race to its end; it stays paused, and the client's tick state is set the way
    // the replay sets it for each speed.
    context.runOnClient(mc -> ReplayPlayback.current().setPaused(true));
    context.waitFor(mc -> mc.level.tickRateManager().isFrozen(), 20 * 5);
    for (int i = 0; i < speeds.length; i++) {
      double speed = speeds[i];
      context.runOnClient(
          mc -> {
            mc.level.tickRateManager().setFrozen(false);
            mc.level.tickRateManager().setTickRate((float) (20 * speed));
          });
      context.waitTicks(5);
      msPerTick[i] =
          context.computeOnClient(
              mc -> io.github.thexykril.reizo.fabric.playback.WorldSpeed.tickTargetMillis(mc));
      context.getInput().holdKey(options -> options.keyUp);
      context.waitTicks(warmUp[i]);
      double[] start =
          context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getZ()});
      context.waitTicks(worldTicks[i]);
      context.getInput().releaseKey(options -> options.keyUp);
      double[] end =
          context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getZ()});
      double seconds = worldTicks[i] / (20 * speed);
      fly[i] = Math.hypot(end[0] - start[0], end[1] - start[1]) / seconds;
      report.append(
          String.format(
              java.util.Locale.ROOT,
              " | %.2fx: %.1f ms a world tick, free camera %.2f blocks/s",
              speed,
              msPerTick[i],
              fly[i]));
      context.runOnClient(mc -> mc.level.tickRateManager().setTickRate(20));
      context.waitTicks(40); // the camera comes to rest
    }
    LOGGER.info("checkWorldSpeed:{}", report);
    context.runOnClient(Minecraft::disconnectWithProgressScreen);
    context.waitFor(mc -> ReplayPlayback.current() == null && mc.level == null, 20 * 30);
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
    check(
        Math.abs(msPerTick[2] - 12.5) < 0.1, "a 4x time-lapse does not tick the world faster:" + report);
    check(Math.abs(msPerTick[0] - 200) < 0.1, "0.25x slow motion does not slow the world:" + report);
    check(fly[1] > 1, "the free camera did not fly:" + report);
    check(
        fly[0] > fly[1] * 0.6
            && fly[0] < fly[1] * 1.6
            && fly[2] > fly[1] * 0.6
            && fly[2] < fly[1] * 1.6,
        "the free camera's speed depends on the replay's speed:" + report);
  }

  /** Auto-record on join: the recording must hold the complete connection, including chunks. */
  private Path recordFromJoin(ClientGameTestContext context) {
    context.runOnClient(mc -> RecorderClient.get().config().autoRecordOnJoin = true);
    RecordingSession session;
    RegistryAccess registries;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getClientWorld().waitForChunksDownload();
      context.waitTicks(20);
      session = context.computeOnClient(mc -> RecorderClient.get().session());
      check(session != null, "auto-record did not start a session");
      registries = context.computeOnClient(mc -> mc.getConnection().registryAccess());
      context.runOnClient(mc -> RecorderClient.get().addMarker("join test"));
      // A chat line, for captions from chat (ADR 0040).
      world
          .getServer()
          .runOnServer(
              server ->
                  server
                      .getPlayerList()
                      .broadcastSystemMessage(
                          net.minecraft.network.chat.Component.literal("reizo chat caption"),
                          false));
      context.waitTicks(5);
      // Left open until the world closes, so the replay ends on the recorded inventory screen.
      context.runOnClient(
          mc ->
              mc.setScreen(
                  new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
      context.waitTicks(5);
    } finally {
      context.runOnClient(mc -> RecorderClient.get().config().autoRecordOnJoin = false);
    }
    // Leaving the world stops the recording; wait for the file.
    Path archive = await(context, session);
    Stats stats = verifyArchive(archive, registries);
    RecordingMetadata meta = metadata(archive);
    check(meta.completeFromJoin, "join recording should be complete");
    check(stats.configPackets > 0, "no configuration packets recorded");
    check(
        stats.packetNames.getOrDefault("ClientboundLoginPacket", 0) == 1,
        "expected exactly one login packet, got " + stats.packetNames);
    check(
        stats.packetNames.getOrDefault("ClientboundLevelChunkWithLightPacket", 0) > 0,
        "no chunks recorded");
    check(meta.markers.size() == 1, "marker missing");
    check(meta.client == null, "recorded as made in " + meta.client + " without OneClient");
    check(stats.hudFrames > 0, "no HUD frames recorded");
    check(stats.viewFrames > 0, "the view was not recorded frame by frame");
    check(stats.screenFrames > 0, "the open inventory was not recorded");
    check(meta.state == RecordingMetadata.State.COMPLETE, "state " + meta.state);
    // Messages use OneConfig's notifications exactly when OneConfig is loaded, else Minecraft toasts.
    boolean oneConfig = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("oneconfig");
    check(
        RecorderClient.useOneConfigNotifications() == oneConfig,
        "OneConfig notifications " + (oneConfig ? "missing with" : "without") + " OneConfig");
    check(
        RecorderClient.toastKind("reizo.toast.save_failed").name().equals("ERROR")
            && RecorderClient.toastKind("reizo.toast.saved").name().equals("SUCCESS")
            && RecorderClient.toastKind("reizo.export.cancelled").name().equals("WARNING")
            && RecorderClient.toastKind("reizo.toast.started").name().equals("INFO"),
        "wrong notification kinds");
    LOGGER.info("recordFromJoin OK: {} -> {}", archive.getFileName(), stats);
    return archive;
  }

  /**
   * Plays the join recording back: the client must enter the recorded world through the replay
   * server, receive every play packet, load the recorded chunks, and not record the replay.
   */
  /**
   * The Quick Play log, which launchers show as the last played world, still names the recorded
   * singleplayer world while a replay runs: the replay server must not be logged.
   */
  private void checkQuickPlayLog(ClientGameTestContext context) {
    Path log = context.computeOnClient(mc -> mc.gameDirectory.toPath().resolve("quickplay/log.json"));
    String text;
    try {
      text = java.nio.file.Files.readString(log);
    } catch (java.io.IOException e) {
      throw new AssertionError("no Quick Play log at " + log, e);
    }
    check(text.contains("singleplayer"), "Quick Play log lost the last world: " + text);
    check(!text.contains("multiplayer"), "the replay was logged as last played: " + text);
  }

  private void playBack(ClientGameTestContext context, Path archive) {
    RecordingMetadata meta = metadata(archive);
    context.runOnClient(mc -> RecorderClient.get().config().startReplaysPaused = true);
    context.runOnClient(
        mc -> {
          try {
            ReplayPlayback.start(mc, archive);
          } catch (java.io.IOException e) {
            throw new AssertionError("could not start replay", e);
          }
        });
    // The replay opens paused once its world shows, and the pause key plays it without the editor.
    context.waitFor(
        mc ->
            ReplayPlayback.current() != null
                && mc.player != null
                && mc.screen == null
                && !ReplayPlayback.current().clock().isRunning(),
        20 * 60);
    long pausedAt = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    context.waitTicks(20);
    check(
        context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs()) == pausedAt,
        "a replay opened paused still moved");
    context.runOnClient(mc -> RecorderClient.get().config().startReplaysPaused = false);
    context.getInput().pressKey(InputConstants.KEY_K);
    context.waitTicks(1);
    check(
        context.computeOnClient(mc -> ReplayPlayback.current().clock().isRunning()),
        "the pause key did not play the replay");
    context.waitFor(
        mc -> {
          ReplayServer replay = ReplayPlayback.current();
          return replay != null
              && replay.script().finished()
              && mc.level != null
              && mc.player != null
              && mc.level.getChunkSource().getLoadedChunksCount() > 0;
        },
        20 * 120);
    ReplayServer replay = context.computeOnClient(mc -> ReplayPlayback.current());
    int chunks = context.computeOnClient(mc -> mc.level.getChunkSource().getLoadedChunksCount());
    String cameraUuid = context.computeOnClient(mc -> mc.player.getUUID().toString());
    boolean cameraIsSpectator =
        context.computeOnClient(
            mc -> mc.player.isSpectator() && mc.gameMode.getPlayerMode() == GameType.SPECTATOR);
    // The recorded player is a separate entity with the recorded UUID, driven by the samples.
    context.waitFor(
        mc ->
            mc.level.getEntity(ReplayPlayback.current().view().recordedEntityId())
                instanceof net.minecraft.world.entity.player.Player,
        20 * 10);
    String recordedUuid =
        context.computeOnClient(
            mc ->
                mc.level
                    .getEntity(ReplayPlayback.current().view().recordedEntityId())
                    .getUUID()
                    .toString());
    check(
        replay.playPacketsSent() == replay.script().playPacketCount(),
        "sent " + replay.playPacketsSent() + " of " + replay.script().playPacketCount());
    check(!cameraUuid.equals(meta.localPlayerUuid), "camera has the recorded player's UUID");
    check(cameraIsSpectator, "camera is not a spectator");
    check(recordedUuid.equals(meta.localPlayerUuid), "recorded player entity is " + recordedUuid);
    context.runOnClient(
        mc ->
            checkSkinLayers(
                (net.minecraft.world.entity.player.Player)
                    mc.level.getEntity(ReplayPlayback.current().view().recordedEntityId())));
    check(
        context.computeOnClient(mc -> RecorderClient.get().session()) == null,
        "the replay was being recorded");
    context.waitTicks(20);
    check(
        context.computeOnClient(mc -> mc.level != null && ReplayPlayback.isActive()),
        "replay connection dropped");
    checkReplayControls(context);
    checkQuickPlayLog(context);

    context.runOnClient(Minecraft::disconnectWithProgressScreen);
    LOGGER.info("playBack: left the replay");
    context.waitFor(mc -> mc.getConnection() == null, 20 * 30);
    LOGGER.info("playBack: client connection gone");
    context.waitFor(mc -> !ReplayPlayback.isActive(), 20 * 30);
    context.waitTicks(2);
    check(
        context.computeOnClient(
            mc ->
                mc.options.gamma().get() == gammaBefore
                    && mc.options.entityShadows().get() == shadowsBefore),
        "leaving the replay did not put the keyframed settings back");
    LOGGER.info("playBack OK: {} play packets, {} chunks loaded", replay.playPacketsSent(), chunks);
  }

  /** Whether the game would draw a spectator's crosshair with nothing under it. */
  private static boolean spectatorCrosshairShown(Minecraft mc) {
    try {
      Object gui = mc.gui;
      //? if >=26.2 {
      /*gui = mc.gui.hud;
      *///?}
      java.lang.reflect.Method m =
          gui.getClass()
              .getDeclaredMethod(
                  "canRenderCrosshairForSpectator", net.minecraft.world.phys.HitResult.class);
      m.setAccessible(true);
      return (Boolean)
          m.invoke(
              gui,
              net.minecraft.world.phys.BlockHitResult.miss(
                  net.minecraft.world.phys.Vec3.ZERO,
                  net.minecraft.core.Direction.UP,
                  net.minecraft.core.BlockPos.ZERO));
    } catch (ReflectiveOperationException e) {
      throw new AssertionError("could not ask the game about the crosshair", e);
    }
  }

  private static boolean blockOutlineShown(Minecraft mc) {
    try {
      java.lang.reflect.Method m =
          net.minecraft.client.renderer.GameRenderer.class.getDeclaredMethod(
              "shouldRenderBlockOutline");
      m.setAccessible(true);
      return (Boolean) m.invoke(mc.gameRenderer);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError("could not ask the game about the block outline", e);
    }
  }

  /**
   * Drives the replay keys with their default bindings: the camera key cycles free, player view and
   * follow; the pause key freezes the client's world; the speed keys change its tick rate.
   */
  private void checkReplayControls(ClientGameTestContext context) {
    int recordedId =
        context.computeOnClient(mc -> ReplayPlayback.current().view().recordedEntityId());

    context.getInput().pressKey(InputConstants.KEY_V);
    context.waitTicks(2);
    check(ReplayCamera.mode() == ReplayCamera.Mode.POV, "camera mode " + ReplayCamera.mode());
    check(
        context.computeOnClient(
            mc ->
                mc.getCameraEntity().getId() == recordedId
                    && mc.options.getCameraType() == CameraType.FIRST_PERSON),
        "player view does not look through the recorded player");
    // The view follows the recording frame by frame, with the recorded field of view.
    long placedBefore = io.github.thexykril.reizo.fabric.playback.PovView.framesPlaced();
    context.waitTicks(4);
    check(
        io.github.thexykril.reizo.fabric.playback.PovView.framesPlaced() > placedBefore,
        "player view did not place the recorded player from the recording");
    check(
        context.computeOnClient(
            mc -> {
              var track = io.github.thexykril.reizo.fabric.playback.PovView.track();
              float fov = io.github.thexykril.reizo.fabric.playback.PovView.fovNow();
              return track.hasView() && !Float.isNaN(fov) && fov > 10 && fov < 170;
            }),
        "player view has no recorded view or field of view");
    // The recorded player's hotbar and status bars are drawn from the recording in player view.
    context.waitFor(mc -> io.github.thexykril.reizo.fabric.ui.PlayerHudOverlay.visible(mc), 20 * 5);
    // Other mods' HUD widgets read the recorded player, not the camera player.
    check(
        context.computeOnClient(
            mc -> {
              var subject = io.github.thexykril.reizo.fabric.playback.HudSubject.player();
              var hud = ReplayPlayback.current().hud();
              var inventory = io.github.thexykril.reizo.fabric.playback.HudSubject.inventory();
              var food = io.github.thexykril.reizo.fabric.playback.HudSubject.food();
              return subject != null
                  && subject != mc.player
                  && io.github.thexykril.reizo.fabric.playback.HudSubject.swap(mc.player) == subject
                  && inventory != null
                  && inventory.getSelectedSlot() == hud.selectedSlot()
                  && food != null
                  && food.getFoodLevel() == hud.food();
            }),
        "HUD widgets do not see the recorded player");
    // Keystroke widgets show the recorded keys (none held here), not the viewer's.
    check(
        context.computeOnClient(
            mc ->
                io.github.thexykril.reizo.fabric.playback.HudInputs.active()
                    && !io.github.thexykril.reizo.fabric.playback.HudInputs.isDown(
                        mc.options.keyUp, true)),
        "keystroke widgets do not show the recorded keys");
    // The memory widget shows the recording game's memory.
    check(
        context.computeOnClient(
            mc -> {
              var system = io.github.thexykril.reizo.fabric.playback.HudSystem.now();
              return system != null
                  && system.maxMemory() > 0
                  && system.usedMemory() > 0
                  && system.usedMemory() <= system.maxMemory();
            }),
        "no recorded memory use in the replay");
    // The inventory screen open when the recording ended is drawn from the recording too.
    context.waitFor(
        mc -> io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.visible(mc), 20 * 5);
    context.waitTicks(2);
    check(
        context.computeOnClient(
            mc ->
                io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.current()
                        instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen
                    && mc.screen == null),
        "recorded inventory not drawn, or opened as a real screen");
    // It is drawn on every frame, not only on some (it flickered).
    long[] framesBefore =
        context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.frames());
    for (int i = 0; i < 3; i++) {
      context.waitTicks(1);
      context.takeScreenshot("reizo-pov-screen-" + i);
    }
    context.waitTicks(10);
    long[] framesAfter =
        context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.frames());
    long shown = framesAfter[0] - framesBefore[0];
    long drawn = framesAfter[1] - framesBefore[1];
    check(
        shown > 0 && drawn == shown,
        "recorded screen drawn on "
            + drawn
            + " of "
            + shown
            + " frames, last error "
            + io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.lastError());
    // The recorded player's hand is drawn through the camera player (PovHands).
    check(
        context.computeOnClient(
            mc ->
                io.github.thexykril.reizo.fabric.playback.PovHands.showing()
                    && mc.player.distanceTo(mc.getCameraEntity()) < 1
                    && net.minecraft.world.item.ItemStack.matches(
                        mc.player.getMainHandItem(),
                        ((net.minecraft.world.entity.LivingEntity) mc.getCameraEntity())
                            .getMainHandItem())),
        "the recorded player's hand is not shown in player view");
    // The arm wears the recorded player's skin and arm model, not the camera's.
    check(
        context.computeOnClient(
            mc ->
                mc.player
                    .getSkin()
                    .equals(
                        ((net.minecraft.client.player.AbstractClientPlayer) mc.getCameraEntity())
                            .getSkin())),
        "the hand in player view does not wear the recorded player's skin");
    check(
        context.computeOnClient(
            mc -> {
              var layers =
                  io.github.thexykril.reizo.fabric.mixin.AvatarDataAccessors.reizo$skinLayers();
              return mc.player
                  .getEntityData()
                  .get(layers)
                  .equals(mc.getCameraEntity().getEntityData().get(layers));
            }),
        "the hand in player view does not show the recorded player's skin layers (sleeves)");
    // The hand sways by the gap between the look and where it trailed; a wrapped yaw made that gap
    // a full turn and swung the arm to the middle of the screen.
    check(
        context.computeOnClient(
            mc ->
                Math.abs(mc.player.getYRot() - mc.player.yBob) < 45
                    && Math.abs(mc.player.getXRot() - mc.player.xBob) < 45),
        "the hand in player view sways far from the look");
    if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) {
      // With Iris the hand goes through its own renderer, which skips spectators.
      check(
          context.computeOnClient(RecordingGameTest::irisWouldDrawHand),
          "Iris would not draw the recorded player's hand in player view");
    }
    // The crosshair shows all the time in player view, not only over entities as for a spectator.
    check(
        context.computeOnClient(RecordingGameTest::spectatorCrosshairShown),
        "the crosshair would not show in player view");
    // What the crosshair is on comes from the recorded view, and a block there gets its outline
    // although the camera is a spectator.
    long picksBefore = io.github.thexykril.reizo.fabric.playback.PovView.picks();
    context.waitTicks(2);
    check(
        io.github.thexykril.reizo.fabric.playback.PovView.picks() > picksBefore,
        "player view did not pick from the recorded view");
    check(
        context.computeOnClient(
            mc ->
                !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b
                        && b.getType() != net.minecraft.world.phys.HitResult.Type.MISS)
                    || blockOutlineShown(mc)),
        "no block outline in player view on " + context.computeOnClient(mc -> mc.hitResult));
    // Not only on chests and furnaces, as for a spectator: the camera may build in player view.
    check(
        context.computeOnClient(
            mc ->
                mc.player.getAbilities().mayBuild
                    && ((net.minecraft.world.entity.player.Player) mc.getCameraEntity())
                        .getAbilities()
                        .mayBuild),
        "the camera may not build in player view, so outlines show only on containers");
    // Outline mods that ask the local player's game mode get the viewed player's, not spectator.
    check(
        context.computeOnClient(
            mc ->
                io.github.thexykril.reizo.fabric.playback.PovView.viewedGameMode() != null
                    && io.github.thexykril.reizo.fabric.playback.PovView.viewedGameMode()
                        != net.minecraft.world.level.GameType.SPECTATOR),
        "player view reports a spectator's game mode to outline mods");
    // The hand trails the look and comes back to rest like the game's: the sway's lag stays
    // small instead of growing with every turn.
    check(
        context.computeOnClient(
            mc ->
                Math.abs(net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot() - mc.player.yBob))
                        < 45
                    && Math.abs(mc.player.getYRot() - mc.player.yBob) < 45),
        "the hand's sway drifted from the look: "
            + context.computeOnClient(mc -> mc.player.getYRot() + " vs " + mc.player.yBob));
    // The hand has its own setting.
    context.runOnClient(mc -> RecorderClient.get().config().povHand = false);
    context.waitTicks(2);
    check(
        !context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.PovHands.showing()),
        "the hand is shown in player view with its setting off");
    context.runOnClient(mc -> RecorderClient.get().config().povHand = true);
    context.waitTicks(2);
    context.takeScreenshot("reizo-replay-pov-hud");
    context.runOnClient(mc -> RecorderClient.get().config().showPlayerHud = false);
    check(
        !context.computeOnClient(io.github.thexykril.reizo.fabric.ui.PlayerHudOverlay::visible),
        "player HUD shown with its setting off");
    context.runOnClient(mc -> RecorderClient.get().config().showPlayerHud = true);

    context.getInput().pressKey(InputConstants.KEY_V);
    context.waitTicks(2);
    check(ReplayCamera.mode() == ReplayCamera.Mode.FOLLOW, "camera mode " + ReplayCamera.mode());
    check(
        context.computeOnClient(
            mc ->
                mc.getCameraEntity().getId() == recordedId
                    && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK),
        "follow camera is not behind the recorded player");

    context.getInput().pressKey(InputConstants.KEY_V);
    context.waitTicks(2);
    check(ReplayCamera.mode() == ReplayCamera.Mode.FREE, "camera mode " + ReplayCamera.mode());
    check(
        context.computeOnClient(
            mc ->
                mc.getCameraEntity() == mc.player
                    && mc.options.getCameraType() == CameraType.FIRST_PERSON),
        "free camera is not the spectator camera");

    // The replay pauses at its end, and playing it again there starts it over.
    context.waitFor(mc -> ReplayPlayback.current().endsReached() > 0, 20 * 30);
    check(!ReplayPlayback.current().clock().isRunning(), "the replay did not pause at its end");
    int seeksAtEnd = ReplayPlayback.current().seeksDone();
    context.getInput().pressKey(InputConstants.KEY_K);
    context.waitFor(
        mc -> {
          ReplayServer r = ReplayPlayback.current();
          return r.seeksDone() > seeksAtEnd
              && !r.isReconfiguring()
              && r.clock().isRunning()
              && mc.level != null
              && r.clock().timeMs() < r.script().durationMs() / 2;
        },
        20 * 30);
    context.getInput().pressKey(InputConstants.KEY_K);
    context.waitFor(mc -> mc.level.tickRateManager().isFrozen(), 20 * 5);
    check(!ReplayPlayback.current().clock().isRunning(), "replay clock still running");

    context.getInput().pressKey(InputConstants.KEY_RBRACKET);
    context.waitFor(mc -> mc.level.tickRateManager().tickrate() == 40f, 20 * 5);
    context.getInput().pressKey(InputConstants.KEY_K);
    context.waitFor(mc -> !mc.level.tickRateManager().isFrozen(), 20 * 5);
    check(ReplayPlayback.current().clock().speed() == 2.0, "speed did not step to 2x");

    context.getInput().pressKey(InputConstants.KEY_LBRACKET);
    context.waitFor(mc -> mc.level.tickRateManager().tickrate() == 20f, 20 * 5);

    // The replay has finished; the back key rewinds the same level in place (ADR 0021).
    Object levelBefore = context.computeOnClient(mc -> mc.level);
    int rewindsBefore = ReplayPlayback.current().inPlaceRewinds();
    int seeksBefore = ReplayPlayback.current().seeksDone();
    context.getInput().pressKey(InputConstants.KEY_LEFT);
    context.waitFor(
        mc -> {
          ReplayServer replay = ReplayPlayback.current();
          return replay != null
              && replay.seeksDone() == seeksBefore + 1
              && replay.inPlaceRewinds() == rewindsBefore + 1
              && !replay.isReconfiguring()
              && mc.level == levelBefore
              && mc.screen == null
              && mc.level.getChunkSource().getLoadedChunksCount() > 0;
        },
        20 * 30);
    check(
        context.computeOnClient(mc -> mc.player.isSpectator()),
        "camera is not a spectator after a backwards seek");
    context.getInput().pressKey(InputConstants.KEY_RIGHT);
    context.waitFor(mc -> ReplayPlayback.current().seeksDone() == seeksBefore + 2, 20 * 5);
    context.waitFor(mc -> ReplayPlayback.current().script().finished(), 20 * 10);
    checkCameraPath(context);
    checkTimeline(context);
    checkClips(context);
    checkFreeCamera(context);
    checkEffects(context);
    checkKeyframedSettings(context);
    checkTimeAndWeather(context);
    checkHideEntity(context);
    LOGGER.info("checkReplayControls OK");
  }

  /**
   * Effects: the timeline's Effects button opens the panel; a keyframe with no saturation, full
   * vignette and a 2.39 letterbox turns the picture gray with black bars, and is saved in the
   * project.
   */
  private void checkEffects(ClientGameTestContext context) {
    // The picture is measured, so no editor covers it; the studio's Look group is tested there.
    context.runOnClient(mc -> mc.setScreen(null));
    context.waitTicks(2);
    check(
        context.computeOnClient(mc -> EffectRenderer.lastApplied() == null),
        "effects pass ran without effects");
    context.runOnClient(
        mc -> {
          ReplayEditor.recordUndo();
          ReplayEditor.effects()
              .put(0, Grade.NEUTRAL.withSaturation(0).withVignette(1).withLetterbox(2.39f));
          ReplayEditor.effectsChanged();
        });
    context.waitTicks(3);
    Path shot = context.takeScreenshot("reizo-effects");
    check(
        context.computeOnClient(mc -> EffectRenderer.lastApplied() != null),
        "effects pass did not run");
    check(
        context.computeOnClient(mc -> ReplayEditor.project().effects.size() == 1),
        "effect keyframe not stored in the project");
    try {
      java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(shot.toFile());
      int x = img.getWidth() * 3 / 4;
      int mid = img.getRGB(x, img.getHeight() / 2);
      int r = (mid >> 16) & 0xFF;
      int g = (mid >> 8) & 0xFF;
      int b = mid & 0xFF;
      check(
          Math.abs(r - g) <= 3 && Math.abs(g - b) <= 3 && r + g + b > 30,
          "picture is not gray: " + r + "," + g + "," + b);
      int top = img.getRGB(x, 1) & 0xFFFFFF;
      check(top == 0, "no letterbox bar at the top: " + Integer.toHexString(top));
    } catch (java.io.IOException e) {
      throw new AssertionError(e);
    }
    context.runOnClient(
        mc -> {
          // Undo covers effect keyframes too.
          check(ReplayEditor.undo(), "nothing to undo");
          check(ReplayEditor.effects().isEmpty(), "undo kept the effect keyframe");
          check(ReplayEditor.project().effects.isEmpty(), "undo not saved to the project");
          mc.setScreen(null);
        });
    context.waitTicks(2);
    check(
        context.computeOnClient(mc -> EffectRenderer.lastApplied() == null),
        "effects pass still running after removing the keyframe");
    // Depth of field focused right in front of the camera blurs the world; bloom brightens the
    // bright sky. Both compared with the same frame without effects. The camera path markers float
    // in front of the ground, so they are hidden: only the world is measured.
    boolean pathShown = context.computeOnClient(mc -> PathVisualizer.isVisible());
    if (pathShown) {
      context.runOnClient(mc -> PathVisualizer.toggle());
      context.waitTicks(2);
    }
    java.awt.image.BufferedImage plain = image(context.takeScreenshot("reizo-effects-none"));
    context.runOnClient(
        mc -> {
          ReplayEditor.effects().put(0, Grade.NEUTRAL.withDof(1).withFocus(0.5f));
          ReplayEditor.effectsChanged();
        });
    context.waitTicks(3);
    java.awt.image.BufferedImage blurred = image(context.takeScreenshot("reizo-effects-dof"));
    // Autofocus keeps what is at the centre of the picture sharp.
    context.runOnClient(
        mc -> {
          ReplayEditor.effects().put(0, Grade.NEUTRAL.withDof(1).withFocus(Grade.AUTO_FOCUS));
          ReplayEditor.effectsChanged();
        });
    context.waitTicks(3);
    java.awt.image.BufferedImage autofocused =
        image(context.takeScreenshot("reizo-effects-dof-auto"));
    // Bloom is measured on the bright path markers, against a plain frame that shows them too.
    if (pathShown) {
      context.runOnClient(
          mc -> {
            ReplayEditor.effects().remove(0);
            ReplayEditor.effectsChanged();
            PathVisualizer.toggle();
          });
      context.waitTicks(3);
    }
    java.awt.image.BufferedImage plainPath =
        pathShown ? image(context.takeScreenshot("reizo-effects-none-path")) : plain;
    context.runOnClient(
        mc -> {
          ReplayEditor.effects().put(0, Grade.NEUTRAL.withBloom(1));
          ReplayEditor.effectsChanged();
        });
    context.waitTicks(3);
    java.awt.image.BufferedImage bloomed = image(context.takeScreenshot("reizo-effects-bloom"));
    // Lens distortion and chromatic aberration (ADR 0031) move pixels away from where they were.
    context.runOnClient(
        mc -> {
          ReplayEditor.effects().put(0, Grade.NEUTRAL.withDistortion(1).withAberration(1));
          ReplayEditor.effectsChanged();
        });
    context.waitTicks(3);
    java.awt.image.BufferedImage lensed = image(context.takeScreenshot("reizo-effects-lens"));
    context.runOnClient(
        mc -> {
          ReplayEditor.effects().remove(0);
          ReplayEditor.effectsChanged();
        });
    double moved = changed(plainPath, lensed);
    check(moved > 0.05, "lens distortion changed too few pixels: " + moved);
    double sharp = detail(plain);
    double soft = detail(blurred);
    check(soft < sharp * 0.7, "depth of field did not blur: detail " + sharp + " -> " + soft);
    double centrePlain = centreDetail(plain);
    double centreNear = centreDetail(blurred);
    double centreAuto = centreDetail(autofocused);
    // Grass at the centre measures about 1.0 to 1.1 on CI and the near-focus blur about 0.15, so
    // half that is plenty to tell them apart; 1 itself failed on frames that measured 0.97.
    check(centrePlain > 0.5, "nothing with detail at the centre to focus on: " + centrePlain);
    check(
        centreAuto > centrePlain * 0.8 && centreAuto > centreNear * 1.2,
        "autofocus did not keep the centre sharp: plain "
            + centrePlain
            + ", near focus "
            + centreNear
            + ", auto "
            + centreAuto);
    // Autofocus still blurs what is nearer or farther than the centre. A depth that reads the same
    // everywhere (as when Minecraft cleared it for the hand) would blur nothing here.
    double softAuto = detail(autofocused);
    LOGGER.info("checkEffects: whole-picture detail plain {}, auto {}", sharp, softAuto);
    check(
        softAuto < sharp * 0.9,
        "autofocus blurred nothing away from the centre: detail " + sharp + " -> " + softAuto);
    double glow = glowing(plainPath, bloomed);
    check(glow > 0.02, "bloom lit too few pixels: " + glow);
    LOGGER.info(
        "checkEffects OK: detail {} -> {} with depth of field (centre {} near, {} auto, {} plain),"
            + " {}% of pixels lit by bloom",
        String.format("%.2f", sharp),
        String.format("%.2f", soft),
        String.format("%.2f", centreNear),
        String.format("%.2f", centreAuto),
        String.format("%.2f", centrePlain),
        String.format("%.1f", glow * 100));
  }

  private static java.awt.image.BufferedImage image(Path file) {
    try {
      return javax.imageio.ImageIO.read(file.toFile());
    } catch (java.io.IOException e) {
      throw new AssertionError(e);
    }
  }

  /** The share of pixels that differ clearly between two pictures of the same size. */
  private static double changed(java.awt.image.BufferedImage a, java.awt.image.BufferedImage b) {
    int w = Math.min(a.getWidth(), b.getWidth());
    int h = Math.min(a.getHeight(), b.getHeight());
    int count = 0;
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        int p = a.getRGB(x, y);
        int q = b.getRGB(x, y);
        int d =
            Math.abs((p >> 16 & 0xFF) - (q >> 16 & 0xFF))
                + Math.abs((p >> 8 & 0xFF) - (q >> 8 & 0xFF))
                + Math.abs((p & 0xFF) - (q & 0xFF));
        if (d > 24) {
          count++;
        }
      }
    }
    return count / (double) Math.max(1, w * h);
  }

  /** Mean difference between horizontal neighbours in the upper middle of the frame (0..255). */
  private static double detail(java.awt.image.BufferedImage img) {
    double sum = 0;
    int n = 0;
    for (int y = img.getHeight() / 10; y < img.getHeight() * 7 / 10; y++) {
      for (int x = img.getWidth() / 4; x < img.getWidth() - 1; x++) {
        int a = img.getRGB(x, y);
        int b = img.getRGB(x + 1, y);
        for (int shift = 0; shift <= 16; shift += 8) {
          sum += Math.abs(((a >> shift) & 0xFF) - ((b >> shift) & 0xFF));
        }
        n += 3;
      }
    }
    return sum / n;
  }

  /** Like {@link #detail} for the middle tenth of the frame, where autofocus looks. */
  private static double centreDetail(java.awt.image.BufferedImage img) {
    double sum = 0;
    int n = 0;
    int w = img.getWidth();
    int h = img.getHeight();
    for (int y = h * 9 / 20; y < h * 11 / 20; y++) {
      for (int x = w * 9 / 20; x < w * 11 / 20; x++) {
        int a = img.getRGB(x, y);
        int b = img.getRGB(x + 1, y);
        for (int shift = 0; shift <= 16; shift += 8) {
          sum += Math.abs(((a >> shift) & 0xFF) - ((b >> shift) & 0xFF));
        }
        n += 3;
      }
    }
    return sum / n;
  }

  /** Share of pixels in the same area that got clearly brighter (by more than 8 of 255). */
  private static double glowing(
      java.awt.image.BufferedImage before, java.awt.image.BufferedImage after) {
    int lit = 0;
    int n = 0;
    for (int y = before.getHeight() / 10; y < before.getHeight() * 7 / 10; y++) {
      for (int x = before.getWidth() / 4; x < before.getWidth(); x++) {
        int p = before.getRGB(x, y);
        int q = after.getRGB(x, y);
        int gain = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
          gain += ((q >> shift) & 0xFF) - ((p >> shift) & 0xFF);
        }
        if (gain > 24) {
          lit++;
        }
        n++;
      }
    }
    return lit / (double) n;
  }

  private double gammaBefore;
  private boolean shadowsBefore;

  /**
   * Keyframed settings: the timeline's Settings button opens the panel, which lists Minecraft's
   * settings; keyframes drive brightness and entity shadows during the replay, undo covers them,
   * and the player's own values come back when the replay closes (checked in playBack after
   * leaving).
   */
  private void checkKeyframedSettings(ClientGameTestContext context) {
    context.runOnClient(mc -> mc.setScreen(io.github.thexykril.reizo.fabric.ui.Editor.create()));
    context.waitTicks(2);
    check(
        context.computeOnClient(
            mc ->
                io.github.thexykril.reizo.fabric.settings.KeyframedSettings.find("minecraft:gamma")
                    != null),
        "brightness is not listed");
    gammaBefore = context.computeOnClient(mc -> mc.options.gamma().get());
    shadowsBefore = context.computeOnClient(mc -> mc.options.entityShadows().get());
    double target = gammaBefore > 0.5 ? 0.1 : 0.9;
    context.runOnClient(
        mc -> {
          var tracks = ReplayEditor.settings();
          ReplayEditor.recordUndo();
          // One keyframe holds its value everywhere (blending is unit tested in core).
          tracks.put("minecraft:gamma", PropertyTracks.Kind.NUMBER, 0, target);
          tracks.put(
              "minecraft:entity_shadows", PropertyTracks.Kind.TOGGLE, 0, shadowsBefore ? 0 : 1);
          ReplayEditor.settingsChanged();
        });
    context.waitTicks(3);
    context.takeScreenshot("reizo-settings");
    context.runOnClient(
        mc -> {
          check(
              Math.abs(mc.options.gamma().get() - target) < 1e-6,
              "brightness not driven: " + mc.options.gamma().get() + ", expected " + target);
          check(mc.options.entityShadows().get() != shadowsBefore, "entity shadows not switched");
          check(ReplayEditor.project().settings.size() == 2, "settings not stored in the project");
          check(ReplayEditor.undo(), "nothing to undo");
          check(ReplayEditor.settings().isEmpty(), "undo kept the setting keyframes");
        });
    context.waitTicks(2);
    check(
        context.computeOnClient(
            mc ->
                mc.options.gamma().get() == gammaBefore
                    && mc.options.entityShadows().get() == shadowsBefore),
        "removing the tracks did not put the settings back");
    // Leave a track so leaving the replay has something to put back.
    context.runOnClient(
        mc -> {
          check(ReplayEditor.redo(), "nothing to redo");
          mc.setScreen(null);
        });
    context.waitTicks(2);
    check(
        context.computeOnClient(mc -> mc.options.entityShadows().get() != shadowsBefore),
        "redo did not bring the settings back");
    LOGGER.info("checkKeyframedSettings OK");
  }

  /** Time of day and weather keyframes override the recorded ones, and removing them goes back. */
  private void checkTimeAndWeather(ClientGameTestContext context) {
    String time = "reizo:time_of_day";
    String rain = "reizo:rain";
    String thunder = "reizo:thunder";
    double recordedTime =
        context.computeOnClient(
            mc -> io.github.thexykril.reizo.fabric.settings.KeyframedSettings.find(time).get());
    check(
        context.computeOnClient(mc -> mc.level.getRainLevel(1f) == 0f),
        "the test world should be clear");
    context.runOnClient(
        mc -> {
          var tracks = ReplayEditor.settings();
          ReplayEditor.recordUndo();
          tracks.put(time, PropertyTracks.Kind.NUMBER, 0, 18_000);
          tracks.put(rain, PropertyTracks.Kind.NUMBER, 0, 1);
          tracks.put(thunder, PropertyTracks.Kind.NUMBER, 0, 1);
          ReplayEditor.settingsChanged();
        });
    context.waitTicks(5);
    context.takeScreenshot("reizo-replay-night-storm");
    context.runOnClient(
        mc -> {
          double shown =
              io.github.thexykril.reizo.fabric.settings.KeyframedSettings.find(time).get();
          check(Math.abs(shown - 18_000) < 1, "time of day not overridden: " + shown);
          check(mc.level.getRainLevel(1f) == 1f, "rain not overridden: " + mc.level.getRainLevel(1f));
          check(
              mc.level.getThunderLevel(1f) == 1f,
              "thunder not overridden: " + mc.level.getThunderLevel(1f));
          check(mc.level.isRaining() && mc.level.isThundering(), "the level does not report a storm");
          check(ReplayEditor.undo(), "nothing to undo");
        });
    context.waitTicks(2);
    context.runOnClient(
        mc -> {
          double shown =
              io.github.thexykril.reizo.fabric.settings.KeyframedSettings.find(time).get();
          // The recorded clock keeps running underneath, so allow for the ticks since.
          check(
              Math.abs(shown - recordedTime) < 200,
              "time of day not back to the recording: " + shown + ", was " + recordedTime);
          check(mc.level.getRainLevel(1f) == 0f, "rain not back to the recording");
          check(!io.github.thexykril.reizo.fabric.playback.ReplayWorldLook.thunderOverridden(),
              "thunder override left behind");
        });
    LOGGER.info("checkTimeAndWeather OK: recorded time {}", Math.round(recordedTime));
  }

  /** An entity hidden in the editor is not drawn, is listed in the settings, and undo shows it. */
  private void checkHideEntity(ClientGameTestContext context) {
    String name =
        context.computeOnClient(
            mc -> {
              net.minecraft.world.entity.Entity target = null;
              for (var e : mc.level.entitiesForRendering()) {
                if (e != mc.getCameraEntity() && e != mc.player) {
                  target = e;
                  break;
                }
              }
              check(target != null, "no entity in the replay to hide");
              var server = ReplayPlayback.current();
              long now = Math.min(server.replayTimeMs(), server.script().durationMs());
              check(
                  io.github.thexykril.reizo.fabric.playback.ReplayEntityHider.toggle(target, now),
                  "toggle did not hide " + target);
              return target.getUUID().toString();
            });
    context.waitTicks(2);
    context.runOnClient(
        mc -> {
          var target = entityByUuid(mc, name);
          check(
              io.github.thexykril.reizo.fabric.playback.ReplayEntityHider.isHidden(target),
              "entity not hidden");
          check(
              !mc.getEntityRenderDispatcher()
                  .shouldRender(
                      target,
                      new net.minecraft.client.renderer.culling.Frustum(
                          new org.joml.Matrix4f(), new org.joml.Matrix4f()),
                      0,
                      0,
                      0
                      //? if >=26.3 {
                      /*, 1f
                      *///?}
                      ),
              "a hidden entity would still be drawn");
          check(
              io.github.thexykril.reizo.fabric.settings.KeyframedSettings.all().stream()
                  .anyMatch(s -> s.id().endsWith(name)),
              "the hidden entity is not listed in the settings");
          check(ReplayEditor.undo(), "nothing to undo");
        });
    context.waitTicks(2);
    check(
        context.computeOnClient(
            mc ->
                !io.github.thexykril.reizo.fabric.playback.ReplayEntityHider.isHidden(
                    entityByUuid(mc, name))),
        "undo did not show the entity again");
    LOGGER.info("checkHideEntity OK: {}", name);
  }

  private static net.minecraft.world.entity.Entity entityByUuid(
      net.minecraft.client.Minecraft mc, String uuid) {
    for (var e : mc.level.entitiesForRendering()) {
      if (e.getUUID().toString().equals(uuid)) {
        return e;
      }
    }
    throw new AssertionError("entity " + uuid + " left the replay");
  }

  /** Manual start after joining, while the player walks: local player frames must track motion. */
  /** Asks Iris's hand renderer whether it would draw the hand now (its check is private). */
  private static boolean irisWouldDrawHand(Minecraft mc) {
    try {
      Class<?> type = Class.forName("net.irisshaders.iris.pathways.HandRenderer");
      Object renderer = type.getField("INSTANCE").get(null);
      var canRender =
          type.getDeclaredMethod(
              "canRender",
              net.minecraft.client.Camera.class,
              net.minecraft.client.renderer.GameRenderer.class);
      canRender.setAccessible(true);
      return (boolean) canRender.invoke(renderer, mc.gameRenderer.getMainCamera(), mc.gameRenderer);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError("Iris's hand renderer changed", e);
    }
  }

  /** Where {@link #hangOnAWall} put the painting and the item frame (both face east). */
  private static volatile net.minecraft.core.BlockPos paintingAt;

  private static volatile net.minecraft.core.BlockPos itemFrameAt;

  /**
   * Puts a painting and an item frame on a wall behind the player before a mid-session recording,
   * so the start snapshot has to spawn them. Their spawn packets carry a facing and a block
   * position; a painting sent facing down disconnects the replay ("Network Protocol Error").
   */
  private static void hangOnAWall(TestSingleplayerContext world) {
    world
        .getServer()
        .runOnServer(
            server -> {
              var player = server.getPlayerList().getPlayers().get(0);
              var level = (net.minecraft.server.level.ServerLevel) player.level();
              var base = player.blockPosition().relative(player.getDirection().getOpposite(), 8);
              for (int dz = -5; dz <= 7; dz++) {
                for (int dy = 0; dy <= 5; dy++) {
                  level.setBlockAndUpdate(
                      base.offset(0, dy, dz),
                      net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                  level.setBlockAndUpdate(
                      base.offset(1, dy, dz),
                      net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
              }
              var painting =
                  //? if >=1.21.11 {
                  net.minecraft.world.entity.decoration.painting.Painting
                  //?} else {
                  /*net.minecraft.world.entity.decoration.Painting
                  *///?}
                      .create(level, base.offset(1, 1, 0), net.minecraft.core.Direction.EAST)
                      .orElseThrow(() -> new AssertionError("no painting fits the test wall"));
              level.addFreshEntity(painting);
              paintingAt = painting.getPos();
              var frame =
                  new net.minecraft.world.entity.decoration.ItemFrame(
                      level, base.offset(1, 1, 6), net.minecraft.core.Direction.EAST);
              level.addFreshEntity(frame);
              itemFrameAt = frame.getPos();
            });
  }

  /** Checks the replay shows the painting and item frame where {@link #hangOnAWall} put them. */
  private static void checkHangingEntities(Minecraft mc) {
    boolean painting = false;
    boolean frame = false;
    for (var e : mc.level.entitiesForRendering()) {
      if (e instanceof net.minecraft.world.entity.decoration.HangingEntity h
          && h.getDirection() == net.minecraft.core.Direction.EAST) {
        painting |= e.getType() == EntityType.PAINTING && h.getPos().equals(paintingAt);
        frame |= e.getType() == EntityType.ITEM_FRAME && h.getPos().equals(itemFrameAt);
        // Recordings from older builds spawned these at their centre with data 0 (facing down);
        // playback reads the facing and block back from the centre.
        var old =
            new net.minecraft.network.protocol.game.ClientboundAddEntityPacket(
                e.getId(),
                e.getUUID(),
                e.getX(),
                e.getY(),
                e.getZ(),
                e.getXRot(),
                e.getYRot(),
                e.getType(),
                0,
                net.minecraft.world.phys.Vec3.ZERO,
                e.getYHeadRot());
        var repaired = io.github.thexykril.reizo.fabric.capture.SpawnPackets.repairHanging(old);
        check(repaired != null, "an old " + e.getType() + " spawn was dropped, not repaired");
        check(
            repaired.getData() == net.minecraft.core.Direction.EAST.get3DDataValue()
                && net.minecraft.core.BlockPos.containing(
                        repaired.getX(), repaired.getY(), repaired.getZ())
                    .equals(h.getPos()),
            "an old "
                + e.getType()
                + " spawn was repaired to "
                + repaired.getData()
                + " at "
                + repaired.getX()
                + ","
                + repaired.getY()
                + ","
                + repaired.getZ()
                + ", expected "
                + h.getPos());
      }
    }
    check(painting, "replay has no east-facing painting at " + paintingAt);
    check(frame, "replay has no east-facing item frame at " + itemFrameAt);
  }

  private Path recordMidSessionWhileWalking(ClientGameTestContext context) {
    RecordingSession session;
    RegistryAccess registries;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getClientWorld().waitForChunksDownload();
      hangOnAWall(world);
      context.waitTicks(10);
      // Start from the pause menu's button, the way a player would without the hotkey.
      context.runOnClient(
          mc -> mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
      context.waitTicks(2);
      context.runOnClient(mc -> pressButton(mc, "reizo.menu.start_recording"));
      session = context.computeOnClient(mc -> RecorderClient.get().session());
      check(session != null, "pause menu start failed");
      check(context.computeOnClient(mc -> mc.screen == null), "pause menu still open");
      registries = context.computeOnClient(mc -> mc.getConnection().registryAccess());
      breakBlockInSurvival(context, world);
      // Equipment changes during the recording must show on the recorded player in playback.
      world
          .getServer()
          .runOnServer(
              server -> {
                var p = server.getPlayerList().getPlayers().get(0);
                p.setItemSlot(
                    net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                    new net.minecraft.world.item.ItemStack(
                        net.minecraft.world.item.Items.DIAMOND_SWORD));
                p.setItemSlot(
                    net.minecraft.world.entity.EquipmentSlot.HEAD,
                    new net.minecraft.world.item.ItemStack(
                        net.minecraft.world.item.Items.IRON_HELMET));
              });
      context.getInput().holdKeyFor(options -> options.keyUp, 40);
      context.waitTicks(5);
      // R alone must not stop it; Shift+R (the default) does.
      context.getInput().pressKey(InputConstants.KEY_R);
      context.waitTicks(2);
      check(
          context.computeOnClient(mc -> RecorderClient.get().session()) != null,
          "R without Shift stopped the recording");
      // Shift is also sneak: hold it a moment so the recording ends crouching.
      context.getInput().holdKey(InputConstants.KEY_LSHIFT);
      context.waitTicks(5);
      check(
          context.computeOnClient(
              mc -> mc.player.getPose() == net.minecraft.world.entity.Pose.CROUCHING),
          "player is not crouching before the stop");
      context.getInput().pressKey(InputConstants.KEY_R);
      context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
      context.waitTicks(2);
      check(
          context.computeOnClient(mc -> RecorderClient.get().session()) == null,
          "Shift+R did not stop the recording");
    }
    Path archive = await(context, session);
    Stats stats = verifyArchive(archive, registries);
    RecordingMetadata meta = metadata(archive);
    check(!meta.completeFromJoin, "mid-session recording must be flagged incomplete");
    check(meta.startSnapshot, "mid-session recording has no start snapshot");
    int filmstrip =
        io.github.thexykril.reizo.core.storage.RecordingArchive.readFilmstrip(archive).size();
    check(filmstrip >= 2, "the recording has " + filmstrip + " filmstrip pictures");
    check(
        stats.packetNames.getOrDefault("ClientboundLevelChunkWithLightPacket", 0) > 0,
        "start snapshot has no chunks: " + stats.packetNames);
    check(
        stats.packetNames.getOrDefault("ClientboundLoginPacket", 0) == 1,
        "prelude must contain the login packet, got " + stats.packetNames);
    check(stats.localPlayerFrames >= 10, "too few local player frames: " + stats.localPlayerFrames);
    // The server sends breaking effects and the player's own sounds to other players only; the
    // recorder adds them for the recorded player.
    check(
        stats.packetNames.getOrDefault("ClientboundBlockDestructionPacket", 0) >= 2,
        "breaking stages not recorded: " + stats.packetNames);
    check(
        stats.packetNames.getOrDefault("ClientboundLevelEventPacket", 0) > 0,
        "block break particles not recorded: " + stats.packetNames);
    // Mining particles: a block particle packet, or from 26.3 on the level event a server sends.
    check(
        stats.packetNames.getOrDefault("ClientboundLevelParticlesPacket", 0) > 0
            || stats.packetNames.getOrDefault("ClientboundLevelEventPacket", 0) > 2,
        "mining particles not recorded: " + stats.packetNames);
    check(
        stats.packetNames.getOrDefault("ClientboundSoundPacket", 0) > 0,
        "the player's own sounds not recorded: " + stats.packetNames);
    double moved = stats.lastPlayer.distanceSq(stats.firstPlayer);
    check(moved > 1.0, "player did not move in recording (dist^2=" + moved + ")");
    check(meta.durationMs > 1000, "duration too short: " + meta.durationMs);
    // The thumbnail is taken 1.5 s in, after the pause menu closed: a picture of the world.
    byte[] thumbnail = RecordingArchive.readThumbnail(archive);
    check(thumbnail != null, "recording has no thumbnail");
    java.awt.image.BufferedImage thumb;
    try {
      thumb = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(thumbnail));
    } catch (java.io.IOException e) {
      throw new AssertionError("thumbnail is not an image", e);
    }
    check(
        thumb != null && thumb.getWidth() <= 480 && thumb.getHeight() > 0,
        "thumbnail has a bad size");
    LOGGER.info(
        "recordMidSessionWhileWalking OK: {} -> {}, thumbnail {}x{}",
        archive.getFileName(),
        stats,
        thumb.getWidth(),
        thumb.getHeight());
    playBackWalk(context, archive, stats);
    return archive;
  }

  /**
   * Replays shaped like ones from a server network (every replay of a network recording used to end
   * at once with "Connection Lost / Disconnected"). Proxies send plugin messages before the level
   * login, and the recorder used to keep the first play packet as the login, so its mid-session
   * recordings had no login at all. Both shapes must open and play: the world shows, the recorded
   * player appears, and the replay does not disconnect.
   */
  private void playNetworkShapedRecordings(ClientGameTestContext context, Path walk) {
    // A plugin message before the login, as a proxy sends it.
    Path pluginFirst =
        rewriteStream(
            walk, "network-plugin-first", (frames, login, payload) -> frames.add(login, payload));
    // The login lost: what the recorder wrote for such servers before the fix.
    Path noLogin =
        rewriteStream(
            walk, "network-no-login", (frames, login, payload) -> frames.set(login, payload));
    // Leaving the End, the credits used to open over the replay and stop an
    // export. A recorded "win game" event after the login must not open them.
    Path credits =
        rewriteStream(
            walk,
            "network-end-credits",
            (frames, login, payload) ->
                frames.add(
                    login + 1,
                    Frame.packet(
                        frames.get(login).timeMs(),
                        ProtocolPhase.PLAY,
                        playPacketBytes(
                            new net.minecraft.network.protocol.game.ClientboundGameEventPacket(
                                net.minecraft.network.protocol.game.ClientboundGameEventPacket
                                    .WIN_GAME,
                                1)))));
    playUntilWorldShows(context, pluginFirst);
    playUntilWorldShows(context, noLogin);
    playUntilWorldShows(context, credits);
    LOGGER.info("playNetworkShapedRecordings OK");
  }

  private interface StreamEdit {
    void apply(List<Frame> frames, int loginIndex, Frame pluginMessage);
  }

  /** Copies a recording with its frame stream edited; returns the copy. */
  private static Path rewriteStream(Path archive, String name, StreamEdit edit) {
    Path out = archive.resolveSibling(name + "." + RecordingArchive.EXTENSION);
    try {
      List<Frame> frames;
      try (RecordingArchive a = RecordingArchive.open(archive);
          FrameStreamReader reader = a.openStream()) {
        frames = new java.util.ArrayList<>(reader.readAll());
      }
      int login = -1;
      for (int i = 0; i < frames.size(); i++) {
        Frame f = frames.get(i);
        if (f.type() == FrameType.PACKET
            && f.packetPhase() == ProtocolPhase.PLAY
            && io.github.thexykril.reizo.fabric.capture.PlayPacketIds.isLogin(f.packetBytes())) {
          login = i;
          break;
        }
      }
      check(login >= 0, "the walk recording has no login packet");
      Frame plugin =
          Frame.packet(frames.get(login).timeMs(), ProtocolPhase.PLAY, brandPayloadBytes());
      edit.apply(frames, login, plugin);
      Path stream = Files.createTempFile("reizo-stream", ".bin");
      Files.delete(stream);
      try (var writer =
          io.github.thexykril.reizo.core.format.FrameStreamWriter.create(stream, 64 * 1024)) {
        for (Frame f : frames) {
          writer.write(f);
        }
      }
      Files.deleteIfExists(out);
      try (var zipIn = new java.util.zip.ZipFile(archive.toFile());
          var zipOut = new java.util.zip.ZipOutputStream(Files.newOutputStream(out))) {
        var entries = zipIn.entries();
        while (entries.hasMoreElements()) {
          var entry = entries.nextElement();
          zipOut.putNextEntry(new java.util.zip.ZipEntry(entry.getName()));
          if (entry.getName().equals(RecordingArchive.STREAM_ENTRY)) {
            Files.copy(stream, zipOut);
          } else {
            try (var in = zipIn.getInputStream(entry)) {
              in.transferTo(zipOut);
            }
          }
          zipOut.closeEntry();
        }
      }
      Files.delete(stream);
    } catch (java.io.IOException e) {
      throw new AssertionError("could not rewrite " + archive, e);
    }
    return out;
  }

  /** A play-phase brand plugin message, the kind a proxy sends before the level login. */
  private static byte[] brandPayloadBytes() {
    return playPacketBytes(
        new net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket(
            new net.minecraft.network.protocol.common.custom.BrandPayload("proxy")));
  }

  /** A play packet as recorded: its id, then its body. */
  @SuppressWarnings("unchecked")
  private static byte[] playPacketBytes(
      net.minecraft.network.protocol.Packet<
              ? super net.minecraft.network.protocol.game.ClientGamePacketListener>
          packet) {
    var protocol =
        (ProtocolInfo<net.minecraft.network.protocol.game.ClientGamePacketListener>)
            GameProtocols.CLIENTBOUND_TEMPLATE.bind(
                RegistryFriendlyByteBuf.decorator(RegistryAccess.EMPTY));
    ByteBuf buf = Unpooled.buffer();
    try {
      protocol.codec().encode(buf, packet);
      byte[] bytes = new byte[buf.readableBytes()];
      buf.readBytes(bytes);
      return bytes;
    } finally {
      buf.release();
    }
  }

  /**
   * Opening the editor or moving its playhead used to close the editor and drop the camera into the
   * ground. A backwards seek rewinds in place, playing the start snapshot's respawn again; the
   * client answered it with its level loading screen and a new camera player at the origin. The
   * editor must stay open and the camera where it was.
   */
  private static void editorSurvivesBackwardsSeek(ClientGameTestContext context, Path archive) {
    context.runOnClient(mc -> mc.setScreen(io.github.thexykril.reizo.fabric.ui.Editor.create()));
    context.waitTicks(5);
    var editor = context.computeOnClient(mc -> mc.screen);
    check(
        editor instanceof io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen,
        "the editor did not open: " + editor);
    Pos before =
        context.computeOnClient(mc -> new Pos(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
    int seeks = context.computeOnClient(mc -> ReplayPlayback.current().seeksDone());
    context.runOnClient(mc -> ReplayPlayback.seekBy(-60_000));
    context.waitFor(mc -> ReplayPlayback.current().seeksDone() > seeks, 20 * 10);
    context.waitTicks(20);
    var after = context.computeOnClient(mc -> mc.screen);
    check(
        after == editor,
        archive.getFileName() + ": a backwards seek closed the editor, showing " + after);
    Pos now =
        context.computeOnClient(mc -> new Pos(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
    check(
        now.distanceSq(before) < 1.0,
        archive.getFileName() + ": a backwards seek moved the camera from " + before + " to " + now);
    context.runOnClient(mc -> mc.setScreen(null));
  }

  /** Opens a replay and waits until it shows its world with the recorded player, then leaves. */
  private void playUntilWorldShows(ClientGameTestContext context, Path archive) {
    context.runOnClient(
        mc -> {
          try {
            ReplayPlayback.start(mc, archive);
          } catch (java.io.IOException e) {
            throw new AssertionError("could not start replay " + archive.getFileName(), e);
          }
        });
    context.waitFor(
        mc -> {
          check(
              ReplayPlayback.isActive(),
              archive.getFileName() + " disconnected right after opening");
          ReplayServer replay = ReplayPlayback.current();
          return replay != null
              && replay.view() != null
              && mc.level != null
              && mc.screen == null
              && mc.level.getChunkSource().getLoadedChunksCount() > 0
              && mc.level.getEntity(replay.view().recordedEntityId())
                  instanceof net.minecraft.world.entity.player.Player;
        },
        20 * 60);
    context.waitTicks(20);
    check(ReplayPlayback.isActive(), archive.getFileName() + " stopped while playing");
    editorSurvivesBackwardsSeek(context, archive);
    context.runOnClient(Minecraft::disconnectWithProgressScreen);
    context.waitFor(mc -> !ReplayPlayback.isActive(), 20 * 30);
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
    LOGGER.info("{} plays", archive.getFileName());
  }

  /**
   * Breaks a block at head height in survival, holding the attack key like a player, so the
   * recording has the local player's own breaking stages, particles and sounds.
   */
  private static void breakBlockInSurvival(
      ClientGameTestContext context, TestSingleplayerContext world) {
    net.minecraft.core.BlockPos target =
        context.computeOnClient(mc -> mc.player.blockPosition().south().above());
    world
        .getServer()
        .runOnServer(
            server -> {
              var p = server.getPlayerList().getPlayers().get(0);
              p.setGameMode(GameType.SURVIVAL);
              p.level().setBlockAndUpdate(target, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
            });
    context.runOnClient(
        mc -> {
          mc.player.setYRot(0f); // south
          mc.player.setXRot(0f);
        });
    context.waitTicks(3);
    context.getInput().holdKeyFor(options -> options.keyAttack, 40);
    context.waitTicks(3);
    check(
        context.computeOnClient(mc -> mc.level.getBlockState(target).isAir()),
        "the dirt block at " + target + " was not broken");
    world
        .getServer()
        .runOnServer(
            server ->
                server.getPlayerList().getPlayers().get(0).setGameMode(GameType.CREATIVE));
    context.waitTicks(2);
  }

  /** The recorded player must show the second skin layer (hat, jacket, sleeves, trousers). */
  private static void checkSkinLayers(net.minecraft.world.entity.player.Player e) {
    for (var part : net.minecraft.world.entity.player.PlayerModelPart.values()) {
      if (part == net.minecraft.world.entity.player.PlayerModelPart.CAPE) {
        continue; // no cape in tests
      }
      check(e.isModelPartShown(part), "recorded player hides skin layer " + part);
    }
  }

  private static boolean isSwinging(net.minecraft.world.entity.player.Player p) {
    //? if >=26.3 {
    /*return p.getCurrentSwing() != null;
    *///?} else {
    return p.swinging;
    //?}
  }

  /** Whether the replay shows block cracks from any player (read by reflection: test only). */
  private static final class SeenCracks {
    static boolean any(Minecraft mc) {
      // The renderer holds them before 26.x, the level from 26.1 on.
      for (Object owner : new Object[] {mc.levelRenderer, mc.level}) {
        try {
          var field = owner.getClass().getDeclaredField("destroyingBlocks");
          field.setAccessible(true);
          return !((java.util.Map<?, ?>) field.get(owner)).isEmpty();
        } catch (NoSuchFieldException e) {
          // try the next owner
        } catch (ReflectiveOperationException e) {
          throw new AssertionError(e);
        }
      }
      throw new AssertionError("destroyingBlocks not found");
    }
  }

  /**
   * Plays the walking recording back: the recorded player must be shown (even though this
   * mid-session recording has no tab entry for it) and end where the recorded walk ended.
   */
  private void playBackWalk(ClientGameTestContext context, Path archive, Stats stats) {
    context.runOnClient(
        mc -> {
          try {
            ReplayPlayback.start(mc, archive);
          } catch (java.io.IOException e) {
            throw new AssertionError("could not start replay", e);
          }
        });
    // Mining swings the arm and cracks the block; both must show on the recorded player.
    var sawSwing = new java.util.concurrent.atomic.AtomicBoolean();
    var sawCracks = new java.util.concurrent.atomic.AtomicBoolean();
    try {
      context.waitFor(
        mc -> {
          ReplayServer replay = ReplayPlayback.current();
          if (replay == null || replay.view() == null || mc.level == null) {
            return false;
          }
          if (mc.level.getEntity(replay.view().recordedEntityId())
                  instanceof net.minecraft.world.entity.player.Player p
              && isSwinging(p)) {
            sawSwing.set(true);
          }
          if (SeenCracks.any(mc)) {
            sawCracks.set(true);
          }
          return sawSwing.get() && sawCracks.get();
        },
        20 * 40);
    } catch (AssertionError timedOut) {
      // reported below, by what was missing
    }
    check(sawSwing.get(), "the recorded player's arm never swung while mining");
    check(sawCracks.get(), "no block cracks shown while the recorded player mined");
    context.waitFor(
        mc -> {
          ReplayServer replay = ReplayPlayback.current();
          return replay != null
              && replay.script().finished()
              && replay.view() != null
              && mc.level != null
              && mc.level.getEntity(replay.view().recordedEntityId())
                  instanceof net.minecraft.world.entity.player.Player;
        },
        20 * 120);
    // The start snapshot holds the chunks, so the world shows and the loading screen closes.
    context.waitFor(
        mc -> mc.screen == null && mc.level.getChunkSource().getLoadedChunksCount() > 0, 20 * 30);
    context.waitTicks(10); // let position interpolation settle
    context.takeScreenshot("reizo-mid-session-replay");
    // The pictures taken while recording are there for the editor from the start.
    context.waitFor(
        mc -> io.github.thexykril.reizo.fabric.playback.ClipThumbnails.count() >= 2, 20 * 10);
    Pos shown =
        context.computeOnClient(
            mc -> {
              var e = mc.level.getEntity(ReplayPlayback.current().view().recordedEntityId());
              return new Pos(e.getX(), e.getY(), e.getZ());
            });
    double offSq = shown.distanceSq(stats.lastPlayer);
    check(offSq < 0.25, "recorded player at " + shown + ", walk ended at " + stats.lastPlayer);
    context.runOnClient(
        mc -> {
          var e =
              (net.minecraft.world.entity.player.Player)
                  mc.level.getEntity(ReplayPlayback.current().view().recordedEntityId());
          check(
              e.getMainHandItem().is(net.minecraft.world.item.Items.DIAMOND_SWORD),
              "recorded player does not hold the sword: " + e.getMainHandItem());
          check(
              e.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)
                  .is(net.minecraft.world.item.Items.IRON_HELMET),
              "recorded player does not wear the helmet");
          check(
              e.getPose() == net.minecraft.world.entity.Pose.CROUCHING,
              "recorded player is not crouching at the end: " + e.getPose());
          checkSkinLayers(e);
          checkHangingEntities(mc);
        });
    checkSeeking(context, stats);
    context.runOnClient(Minecraft::disconnectWithProgressScreen);
    context.waitFor(mc -> !ReplayPlayback.isActive(), 20 * 30);
    // Leaving a server ends on the multiplayer screen; tests must end on the title screen.
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
    LOGGER.info("playBackWalk OK: recorded player shown at {}", shown);
  }

  /**
   * Seeks the finished walk replay back to the start (the world is rebuilt through a
   * reconfiguration), checks the recorded player is back near the start, then seeks forward to the
   * end and checks it is at the end again.
   */
  private void checkSeeking(ClientGameTestContext context, Stats stats) {
    Object levelBefore = context.computeOnClient(mc -> mc.level);
    int seeksBefore = ReplayPlayback.current().seeksDone();
    int rewindsBefore = ReplayPlayback.current().inPlaceRewinds();
    long durationMs = ReplayPlayback.current().script().durationMs();
    context.runOnClient(mc -> ReplayPlayback.seekBy(-durationMs));
    // Back in place (ADR 0021): the same level, no reconfiguration, the recorded player again.
    context.waitFor(
        mc -> {
          ReplayServer replay = ReplayPlayback.current();
          return replay != null
              && replay.seeksDone() > seeksBefore
              && replay.inPlaceRewinds() > rewindsBefore
              && !replay.isReconfiguring()
              && mc.level != null
              && replay.view() != null
              && mc.level.getEntity(replay.view().recordedEntityId())
                  instanceof net.minecraft.world.entity.player.Player;
        },
        20 * 30);
    context.waitTicks(5);
    check(ReplayPlayback.isActive(), "replay ended during a backwards seek");
    check(
        context.computeOnClient(mc -> mc.level == levelBefore),
        "the backwards seek rebuilt the level instead of rewinding in place");
    int recordedPlayers =
        context.computeOnClient(
            mc -> {
              int n = 0;
              for (var e : mc.level.entitiesForRendering()) {
                if (e instanceof net.minecraft.world.entity.player.Player && e != mc.player) {
                  n++;
                }
              }
              return n;
            });
    check(recordedPlayers == 1, "after rewinding there are " + recordedPlayers + " recorded players");
    Pos early = recordedPlayerPos(context);
    check(
        early.distanceSq(stats.lastPlayer) > 1.0,
        "after seeking back the recorded player is still at the end: " + early);

    context.runOnClient(mc -> ReplayPlayback.current().seek(durationMs));
    context.waitFor(mc -> ReplayPlayback.current().script().finished(), 20 * 10);
    context.waitTicks(10);
    Pos end = recordedPlayerPos(context);
    check(
        end.distanceSq(stats.lastPlayer) < 0.25,
        "after seeking forward the recorded player is at " + end + ", not " + stats.lastPlayer);
    LOGGER.info("checkSeeking OK: back to {}, forward to {}", early, end);
  }

  private static Pos recordedPlayerPos(ClientGameTestContext context) {
    return context.computeOnClient(
        mc -> {
          var e = mc.level.getEntity(ReplayPlayback.current().view().recordedEntityId());
          return new Pos(e.getX(), e.getY(), e.getZ());
        });
  }

  /**
   * Camera path: N adds a keyframe at the camera, B plays the path, and the rendered camera then
   * sits on the path at the replay time. The project is saved with the keyframes.
   */
  private void checkCameraPath(ClientGameTestContext context) {
    context.getInput().pressKey(InputConstants.KEY_N);
    context.waitTicks(2);
    check(
        ReplayEditor.path().size() == 1, "N did not add a keyframe: " + ReplayEditor.path().size());
    double eyeY = context.computeOnClient(mc -> mc.player.getEyeY());
    check(
        Math.abs(ReplayEditor.path().keyframes().get(0).y() - eyeY) < 0.01,
        "keyframe is not at the camera");

    long duration = ReplayPlayback.current().script().durationMs();
    ReplayEditor.path().clear();
    context.runOnClient(
        mc -> {
          double x = mc.player.getX();
          double y = mc.player.getEyeY() + 5;
          double z = mc.player.getZ();
          ReplayEditor.putKeyframe(new CameraKeyframe(0, x, y, z, 0, 30, 0, 50));
          ReplayEditor.putKeyframe(new CameraKeyframe(duration, x + 10, y, z, 90, 30, 0, 50));
        });
    context.getInput().pressKey(InputConstants.KEY_B);
    context.waitTicks(2);
    check(ReplayEditor.isPathPlaying(), "B did not start the camera path");
    // Pause halfway through the path (a backwards seek, so the world is rebuilt first).
    context.runOnClient(
        mc -> {
          ReplayPlayback.current().setPaused(true);
          ReplayPlayback.current().seek(duration / 2);
        });
    context.waitFor(
        mc -> {
          ReplayServer replay = ReplayPlayback.current();
          return !replay.isReconfiguring()
              && Math.abs(replay.clock().timeMs() - duration / 2) < 5
              && mc.level != null
              && mc.screen == null;
        },
        20 * 30);
    context.waitTicks(5);
    double[] cam =
        context.computeOnClient(
            mc -> {
              var p = mc.gameRenderer.getMainCamera().position();
              return new double[] {p.x, p.y, p.z, io.github.thexykril.reizo.fabric.compat.Compat.cameraYaw(mc.gameRenderer.getMainCamera())};
            });
    CameraKeyframe expected = ReplayEditor.path().sample(ReplayPlayback.current().clock().timeMs());
    check(
        Math.abs(cam[0] - expected.x()) < 0.01
            && Math.abs(cam[1] - expected.y()) < 0.01
            && Math.abs(cam[2] - expected.z()) < 0.01,
        "camera at " + java.util.Arrays.toString(cam) + ", path says " + expected);
    check(Math.abs(cam[3] - expected.yaw()) < 0.01, "camera yaw " + cam[3] + " vs " + expected);
    var saved =
        context.computeOnClient(
            mc -> {
              try {
                return ReplayEditor.store().load(ReplayEditor.project().id);
              } catch (java.io.IOException e) {
                throw new AssertionError(e);
              }
            });
    check(saved.cameraKeyframes.size() == 2, "project not saved with the keyframes");
    context.takeScreenshot("reizo-camera-path");
    context.getInput().pressKey(InputConstants.KEY_B);
    context.runOnClient(mc -> ReplayPlayback.current().setPaused(false));
    context.waitTicks(2);
    check(!ReplayEditor.isPathPlaying(), "B did not stop the camera path");
    LOGGER.info("checkCameraPath OK: camera on the path at {}", expected);
  }

  /**
   * Opens the timeline editor with its key and edits with real mouse and key input: drag a
   * keyframe, undo and redo, set the export region, seek from the ruler.
   */
  /** Drags a camera keyframe in the Compose editor and undoes it. */
  private static void composeKeyframeDrag(ClientGameTestContext context) {
    context.runOnClient(mc -> clearOneConfigNotifications());
    context.waitTicks(2);
    List<Long> before = keyframeTimes();
    double[] at = null;
    long picked = -1;
    StringBuilder seen = new StringBuilder();
    for (long t : before) {
      double[] p =
          context.computeOnClient(
              mc -> ((io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen).keyframePoint(t));
      seen.append(t).append('@').append(p == null ? "none" : p[0] + "," + p[1]).append(' ');
      if (p != null && t > 0) {
        at = p;
        picked = t;
        break;
      }
    }
    check(at != null, "no keyframe visible in the Compose timeline: "
            + seen
            + context.computeOnClient(
                mc -> ((io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen).timelineArea()));
    context.getInput().setCursorPos(at[0], at[1]);
    context.waitTicks(1);
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(1);
    for (int i = 0; i < 6; i++) {
      context.getInput().moveCursor(-5, 0);
      context.waitTicks(1);
    }
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(2);
    List<Long> after = keyframeTimes();
    Set<Long> selected =
        context.computeOnClient(
            mc -> ((io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen).selectedTimes());
    check(!after.equals(before), "Compose drag did not move keyframe " + picked + ": " + after);
    check(selected.size() == 1 && selected.iterator().next() < picked,
        "dragged keyframe not selected or not moved left: " + picked + " -> " + selected);
    context.runOnClient(mc -> ReplayEditor.undo());
    check(keyframeTimes().equals(before), "undo did not restore the keyframes: " + keyframeTimes());
    LOGGER.info("composeKeyframeDrag OK: {} -> {}", picked, selected);
  }

  /** Selects, trims and reorders clips with the mouse in the Compose editor, undoing each. */
  private static void composeClipEdits(ClientGameTestContext context) {
    var seq = context.computeOnClient(mc -> ReplayEditor.sequence());
    check(seq.size() >= 2, "need two clips for the Compose clip edits: " + seq);
    // Trim: drag the first clip's end to the left.
    double[] end = composePoint(context, 0, 1.0);
    end[0] -= 2;
    composeDrag(context, end, -24);
    var trimmed = context.computeOnClient(mc -> ReplayEditor.sequence());
    check(
        trimmed.clip(0).outMs() < seq.clip(0).outMs(),
        "dragging the clip end did not trim: " + seq + " -> " + trimmed);
    check(composeSelectedClip(context) == 0, "trimmed clip not selected");
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.sequence()).equals(seq),
        "undo did not restore the trim: " + ReplayEditor.sequence());
    // Reorder: drag the first clip onto the last one.
    double[] from = composePoint(context, 0, 0.5);
    double[] to = composePoint(context, seq.size() - 1, 0.5);
    composeDrag(context, from, to[0] - from[0]);
    var moved = context.computeOnClient(mc -> ReplayEditor.sequence());
    check(
        moved.clip(seq.size() - 1).equals(seq.clip(0)),
        "dragging a clip did not move it last: " + seq + " -> " + moved);
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.sequence()).equals(seq),
        "undo did not restore the order: " + ReplayEditor.sequence());
    LOGGER.info("composeClipEdits OK: trimmed to {}, moved to {}", trimmed, moved);
  }

  /**
   * Imports a sound file into the Compose editor's music lane, drags it later, undoes that, and adds
   * it to a short video with the export's music pass (ADR 0018). Skipped without FFmpeg.
   */
  private static void composeMusic(ClientGameTestContext context) {
    if (io.github.thexykril.reizo.core.export.FfmpegCommand.locate(null, System.getenv("PATH"))
        .isEmpty()) {
      LOGGER.warn("composeMusic SKIPPED: ffmpeg not on PATH");
      return;
    }
    java.nio.file.Path dir;
    try {
      dir = java.nio.file.Files.createTempDirectory("reizo-music");
    } catch (java.io.IOException e) {
      throw new AssertionError(e);
    }
    java.nio.file.Path song = dir.resolve("tone.wav");
    run("ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i",
        "sine=frequency=440:duration=2", "-ac", "2", "-ar", "48000", song.toString());
    var screen =
        context.computeOnClient(
            mc -> (io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen);
    context.runOnClient(mc -> screen.addMusic(song.toString(), 0));
    context.waitFor(
        mc -> {
          var info = io.github.thexykril.reizo.fabric.export.MusicFiles.info(song.toString());
          return info != null;
        },
        20 * 10);
    var info = io.github.thexykril.reizo.fabric.export.MusicFiles.info(song.toString());
    check(
        Math.abs(info.lengthMs() - 2000) <= 50 && info.peaks().length > 0,
        "music length not read: " + info.lengthMs());
    context.waitTicks(2);
    context.takeScreenshot("reizo-compose-music");
    var before = context.computeOnClient(mc -> ReplayEditor.music());
    check(before.size() == 1 && before.get(0).startMs() == 0, "music not added: " + before);
    double[] p = context.computeOnClient(mc -> screen.musicPoint(0));
    check(p != null, "music not on the timeline: " + screen.timelineArea());
    composeDrag(context, p, 30);
    var moved = context.computeOnClient(mc -> ReplayEditor.music());
    check(
        moved.get(0).startMs() > 0 && context.computeOnClient(mc -> screen.selectedMusic()) == 0,
        "dragging the music did not move it: " + moved);
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.music()).equals(before),
        "undo did not restore the music: " + ReplayEditor.music());
    // The export's music pass on a silent 2 s video: afterwards it has the tone.
    java.nio.file.Path video = dir.resolve("video.mp4");
    run("ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i",
        "color=c=black:s=64x64:d=2:r=10", "-c:v", "libx264", "-pix_fmt", "yuv420p",
        video.toString());
    String error =
        io.github.thexykril.reizo.fabric.export.MusicPass.apply(
            "ffmpeg",
            video,
            List.of(
                io.github.thexykril.reizo.core.audio.MusicItem.of(song.toString(), 500)
                    .withVolume(0.5f)),
            2000);
    check(error == null, "music pass failed: " + error);
    String volume =
        run("ffmpeg", "-hide_banner", "-i", video.toString(), "-map", "0:a", "-af",
            "volumedetect", "-f", "null", "-");
    var max = java.util.regex.Pattern.compile("max_volume: (-?[0-9.]+) dB").matcher(volume);
    check(
        max.find() && Double.parseDouble(max.group(1)) > -40,
        "music pass left the video silent: " + volume);
    context.runOnClient(mc -> ReplayEditor.setMusic(List.of(), true));
    // Cut to the beat (ADR 0033): a 120 BPM kick track; the cut between two clips moves onto a beat.
    java.nio.file.Path kicks = dir.resolve("kicks.wav");
    run("ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i",
        "aevalsrc=exprs='0.8*sin(2*PI*60*mod(t,0.5))*exp(-mod(t,0.5)/0.06)':d=12:s=48000",
        "-ac", "2", kicks.toString());
    context.runOnClient(mc -> screen.addMusic(kicks.toString(), 0));
    context.waitFor(
        mc -> io.github.thexykril.reizo.fabric.export.MusicFiles.info(kicks.toString()) != null,
        20 * 10);
    var beat = io.github.thexykril.reizo.fabric.export.MusicFiles.info(kicks.toString()).beats();
    check(Math.abs(beat.bpm() - 120) < 2, "tempo of the kick track: " + beat.bpm());
    long replayLength = context.computeOnClient(mc -> ReplayPlayback.current().script().durationMs());
    var clipsBefore = context.computeOnClient(mc -> ReplayEditor.sequence());
    context.runOnClient(
        mc ->
            ReplayEditor.editClips(
                sq ->
                    io.github.thexykril.reizo.core.timeline.Sequence.of(
                        List.of(
                            new io.github.thexykril.reizo.core.timeline.Sequence.Clip(0, 1880),
                            new io.github.thexykril.reizo.core.timeline.Sequence.Clip(
                                2500, Math.min(replayLength, 4500))))));
    context.waitTicks(2);
    context.takeScreenshot("reizo-compose-beats");
    check(context.computeOnClient(mc -> ReplayEditor.cutToBeat()), "cut to the beat moved nothing");
    long cutAt = context.computeOnClient(mc -> ReplayEditor.sequence().startOf(1));
    long nearestBeat =
        io.github.thexykril.reizo.core.timeline.BeatCuts.nearest(
            context.computeOnClient(mc -> ReplayEditor.musicBeats()), cutAt, 1000);
    check(Math.abs(cutAt - nearestBeat) <= 10 && Math.abs(cutAt - 2000) <= 40, "cut not on the beat: " + cutAt);
    context.runOnClient(mc -> ReplayEditor.undo());
    context.runOnClient(mc -> ReplayEditor.undo());
    context.runOnClient(mc -> ReplayEditor.editClips(sq -> clipsBefore));
    context.runOnClient(mc -> ReplayEditor.setMusic(List.of(), true));
    // Auto-edit (ADR 0034): a 3 s first cut of this short recording, undone in one step.
    var beforeAuto = context.computeOnClient(mc -> ReplayEditor.sequence());
    int autoClips = context.computeOnClient(mc -> ReplayEditor.autoEdit(3000));
    var auto = context.computeOnClient(mc -> ReplayEditor.sequence());
    check(
        autoClips > 0 && auto.size() == autoClips && Math.abs(auto.durationMs() - 3000) <= 1500,
        "auto-edit made no fitting first cut: " + auto + ", highlights "
            + context.computeOnClient(mc -> ReplayPlayback.highlights().size()));
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.sequence()).equals(beforeAuto),
        "undo did not remove the first cut");
    LOGGER.info("composeMusic OK: moved to {} ms, mixed peak {} dB, beat {} BPM, cut at {}", moved.get(0).startMs(), max.group(1), beat.bpm(), cutAt);
  }

  /** Zooms the Compose timeline with the wheel, fits it again, and switches camera views. */
  private static void composeZoomAndViews(ClientGameTestContext context) {
    var screen =
        context.computeOnClient(
            mc -> (io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen);
    long[] whole = context.computeOnClient(mc -> screen.visibleRange());
    double[] p = composePoint(context, 0, 0.5);
    context.getInput().setCursorPos(p[0], p[1]);
    context.waitTicks(1);
    for (int i = 0; i < 3; i++) {
      context.getInput().scroll(1); // wheel up zooms in
      context.waitTicks(1);
    }
    context.waitTicks(2);
    long[] zoomed = context.computeOnClient(mc -> screen.visibleRange());
    check(
        zoomed[1] - zoomed[0] < whole[1] - whole[0],
        "wheel did not zoom the timeline: "
            + java.util.Arrays.toString(whole)
            + " -> "
            + java.util.Arrays.toString(zoomed));
    // Clip edits still land where the zoomed timeline draws them.
    double[] q = composePoint(context, 0, 0.5);
    context.getInput().setCursorPos(q[0], q[1]);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(2);
    check(
        context.computeOnClient(mc -> screen.selectedClip()) == 0,
        "clicking a clip on the zoomed timeline missed it");
    // The click seeks, which may restart the replay; the editor comes back afterwards.
    context.waitFor(
        mc ->
            mc.screen instanceof io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen
                && mc.level != null,
        20 * 30);
    // The chosen view; it follows once the recorded player is in the world at this moment.
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.ui.Editor.setView("follow"));
    check(
        context.computeOnClient(
            mc ->
                io.github.thexykril.reizo.fabric.playback.ReplayCamera.wanted()
                    == io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.FOLLOW),
        "follow view not chosen");
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.ui.Editor.setView("free"));
    LOGGER.info(
        "composeZoomAndViews OK: {} -> {}",
        java.util.Arrays.toString(whole),
        java.util.Arrays.toString(zoomed));
  }

  /**
   * The camera track (ADR 0025): a follow shot of the recorded player drives the camera while the
   * preview plays and a path shot hands back; the player menu opens on the player under the cursor;
   * Shift leaves a followed player for the free camera.
   */
  /**
   * A camera take turns the flown camera into path keyframes, and multicam cuts land on the camera
   * track (ADR 0030); undo takes both back.
   */
  private static void composeLiveDirecting(ClientGameTestContext context) {
    long duration = context.computeOnClient(mc -> ReplayPlayback.current().script().durationMs());
    var pathBefore = context.computeOnClient(mc -> List.copyOf(ReplayEditor.path().keyframes()));
    var shotsBefore = context.computeOnClient(mc -> ReplayEditor.shots());
    // Playhead and camera are put back afterwards: later steps measure the picture they show.
    long playheadBefore = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    double[] poseBefore =
        context.computeOnClient(
            mc ->
                new double[] {
                  mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                  mc.player.getYRot(), mc.player.getXRot()
                });
    context.runOnClient(
        mc -> {
          ReplayEditor.setPathPlaying(false);
          ReplayCamera.set(mc, ReplayCamera.Mode.FREE);
          ReplayPlayback.current().setPaused(true);
          ReplayPlayback.seekTo(duration / 5);
        });
    context.waitTicks(10);
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.playback.LiveDirector.toggleTake(mc));
    for (int i = 0; i < 20; i++) {
      // Fly the camera sideways, as someone holding a key would.
      context.runOnClient(mc -> mc.player.setPos(mc.player.getX() + 0.2, mc.player.getY(), mc.player.getZ()));
      context.waitTick();
    }
    check(
        context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.LiveDirector.recordingTake()),
        "the camera take stopped by itself");
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.playback.LiveDirector.toggleTake(mc));
    int added = context.computeOnClient(mc -> ReplayEditor.path().size()) - pathBefore.size();
    check(added >= 2, "the camera take made " + added + " keyframes");
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.path().keyframes().equals(pathBefore)),
        "undo did not remove the camera take");
    // Multicam: cut to the recorded player, then to the path.
    // The recorded player shows from their first sample on: cut where they are, mid-replay.
    context.runOnClient(mc -> ReplayPlayback.seekTo(duration / 2));
    for (int i = 0;
        i < 20 * 30
            && !context.computeOnClient(
                mc ->
                    ReplayCamera.find(mc, null) != null
                        && !ReplayPlayback.current().isReconfiguring());
        i++) {
      context.waitTick();
    }
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.playback.LiveDirector.toggleMulticam(mc));
    boolean cut =
        context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.LiveDirector.cut(mc, 2, false));
    check(cut, "multicam could not cut to the recorded player");
    context.waitTicks(12);
    check(
        context.computeOnClient(mc -> ReplayCamera.mode() == ReplayCamera.Mode.FOLLOW),
        "multicam's cut did not follow the player: " + context.computeOnClient(mc -> ReplayCamera.mode()));
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.playback.LiveDirector.cut(mc, 1, false));
    context.waitTicks(6);
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.playback.LiveDirector.toggleMulticam(mc));
    var shots = context.computeOnClient(mc -> ReplayEditor.shots());
    check(
        shots.shots().stream()
            .anyMatch(
                s ->
                    s.kind() == io.github.thexykril.reizo.core.camera.CameraShot.Kind.FOLLOW
                        && s.lengthMs() >= 300),
        "multicam left no follow shot: " + shots);
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.shots().equals(shotsBefore)),
        "undo did not remove the multicam cuts");
    // A name tag over the followed player shows in the picture, over their head (ADR 0032).
    // The free camera is put back afterwards: later steps measure the picture it shows.
    double[] freeBefore =
        context.computeOnClient(
            mc ->
                new double[] {
                  mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                  mc.player.getYRot(), mc.player.getXRot()
                });
    context.runOnClient(mc -> ReplayCamera.set(mc, ReplayCamera.Mode.FOLLOW, null));
    context.waitTicks(30);
    var tag =
        context.computeOnClient(
            mc ->
                io.github.thexykril.reizo.fabric.ui.PlayerActions.addPlayerTitle(
                    mc,
                    ReplayCamera.find(mc, null),
                    io.github.thexykril.reizo.core.timeline.Title.Preset.NAME_TAG));
    check(tag != null && tag.pinned(), "no pinned name tag added: " + tag);
    // The tag sits above where the player's eyes show, from the same camera.
    float[] tagAt =
        context.computeOnClient(
            mc -> io.github.thexykril.reizo.fabric.ui.VideoOverlay.pinPoint(tag.pin(), 16 / 9f));
    double[] eyeAt =
        context.computeOnClient(
            mc -> {
              double[] pose = io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc);
              var eye = ReplayCamera.find(mc, null).getEyePosition();
              float fov = ReplayEditor.fovNow();
              return io.github.thexykril.reizo.core.camera.ScreenPoint.of(
                  pose[0],
                  pose[1],
                  pose[2],
                  pose[3],
                  pose[4],
                  ReplayEditor.rollNow(),
                  Float.isNaN(fov) ? mc.options.fov().get() : fov,
                  16 / 9.0,
                  eye.x,
                  eye.y,
                  eye.z);
            });
    LOGGER.info(
        "name tag at {}, eyes at {}",
        java.util.Arrays.toString(tagAt),
        java.util.Arrays.toString(eyeAt));
    check(
        tagAt != null && eyeAt != null && tagAt[1] < eyeAt[1] && Math.abs(tagAt[0] - eyeAt[0]) < 0.1,
        "name tag not over the followed player: tag "
            + java.util.Arrays.toString(tagAt)
            + ", eyes "
            + java.util.Arrays.toString(eyeAt));
    context.takeScreenshot("reizo-name-tag");
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.titles().stream().noneMatch(t -> t.pinned())),
        "undo did not remove the name tag");
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.ui.PlayerActions.free(mc));
    context.runOnClient(
        mc -> {
          mc.player.snapTo(
              freeBefore[0], freeBefore[1], freeBefore[2], (float) freeBefore[3], (float) freeBefore[4]);
          mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        });
    context.waitTicks(2);
    context.runOnClient(mc -> ReplayEditor.setPathPlaying(false));
    // Drag a camera path keyframe in the viewer (ADR 0035): along the ground, then undo.
    context.waitTicks(5);
    boolean pathWasShown = context.computeOnClient(mc -> PathVisualizer.isVisible());
    if (!pathWasShown) {
      context.runOnClient(mc -> PathVisualizer.toggle());
    }
    var editor =
        context.computeOnClient(
            mc -> (io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen);
    var dragKey =
        context.computeOnClient(
            mc -> {
              double[] pose = io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc);
              double yaw = Math.toRadians(pose[3]);
              var k =
                  new io.github.thexykril.reizo.core.camera.CameraKeyframe(
                      ReplayPlayback.current().replayTimeMs() + 1234,
                      pose[0] - Math.sin(yaw) * 8,
                      pose[1] - 1,
                      pose[2] + Math.cos(yaw) * 8,
                      (float) pose[3],
                      0,
                      0,
                      70);
              ReplayEditor.putKeyframe(k);
              return k;
            });
    context.waitTicks(2);
    double[] keyAt = context.computeOnClient(mc -> editor.pathKeyPoint(dragKey));
    check(keyAt != null, "dragged keyframe not in the picture");
    check(
        context.computeOnClient(mc -> editor.startPathDrag(keyAt[0] + 3, keyAt[1] + 2, false)),
        "could not grab the keyframe at " + java.util.Arrays.toString(keyAt));
    context.runOnClient(mc -> editor.dragPathTo(keyAt[0] + 60, keyAt[1] + 2));
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.playback.PathDrag.stop());
    var afterDrag =
        context.computeOnClient(
            mc ->
                ReplayEditor.path().keyframes().stream()
                    .filter(k -> k.timeMs() == dragKey.timeMs())
                    .findFirst()
                    .orElseThrow());
    double movedBy = Math.hypot(afterDrag.x() - dragKey.x(), afterDrag.z() - dragKey.z());
    check(
        movedBy > 0.3 && Math.abs(afterDrag.y() - dragKey.y()) < 1e-6,
        "dragging moved the keyframe by " + movedBy + ", height " + afterDrag.y() + " from " + dragKey.y());
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(
            mc -> ReplayEditor.path().keyframes().stream().anyMatch(k -> k.equals(dragKey))),
        "undo did not put the dragged keyframe back");
    context.runOnClient(mc -> ReplayEditor.undo());
    if (!pathWasShown) {
      context.runOnClient(mc -> PathVisualizer.toggle());
    }
    LOGGER.info("drag path keyframe OK: moved {} blocks", String.format("%.2f", movedBy));
    context.runOnClient(mc -> ReplayPlayback.seekTo(playheadBefore));
    context.waitFor(mc -> !ReplayPlayback.current().isReconfiguring(), 20 * 10);
    context.runOnClient(
        mc -> {
          mc.player.snapTo(
              poseBefore[0], poseBefore[1], poseBefore[2], (float) poseBefore[3], (float) poseBefore[4]);
          mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        });
    context.waitTicks(5);
    LOGGER.info("composeLiveDirecting OK: take {} keyframes", added);
  }

  /**
   * Wave 3 (ADR 0037 to 0040): a camera shake moves the camera, a freeze frame holds the preview
   * and zooms in, and chat becomes captions. Everything is undone afterwards.
   */
  private static void composeShakeFreezeCaptions(ClientGameTestContext context) {
    long duration = context.computeOnClient(mc -> ReplayPlayback.current().script().durationMs());
    long playheadBefore = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    var clipsBefore = context.computeOnClient(mc -> ReplayEditor.sequence());
    var titlesBefore = context.computeOnClient(mc -> List.copyOf(ReplayEditor.titles()));
    // The middle of the export range, where a freeze frame always lands in the clip.
    long mid =
        context.computeOnClient(
            mc -> {
              long in = Math.max(0, ReplayEditor.inMs());
              long out = ReplayEditor.outMs() < 0 ? duration : ReplayEditor.outMs();
              return (in + out) / 2;
            });
    boolean hadClips = !clipsBefore.isEmpty();
    context.runOnClient(
        mc -> {
          ReplayEditor.setPathPlaying(false);
          ReplayCamera.set(mc, ReplayCamera.Mode.FREE);
          ReplayPlayback.current().setPaused(true);
          if (hadClips) {
            ReplayEditor.clearClips();
          }
          ReplayPlayback.seekTo(mid);
        });
    context.waitFor(mc -> !ReplayPlayback.current().isReconfiguring(), 20 * 10);
    context.waitTicks(5);
    // Shake: an explosion shake that started a moment ago turns the still camera.
    double[] still = context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc));
    context.runOnClient(
        mc ->
            ReplayEditor.addShake(
                io.github.thexykril.reizo.core.camera.ShakeHit.of(
                    ReplayPlayback.current().replayTimeMs() - 80,
                    io.github.thexykril.reizo.core.camera.ShakeHit.Kind.EXPLOSION)));
    context.waitTicks(2);
    double[] shaken = context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc));
    double turn = Math.abs(shaken[3] - still[3]) + Math.abs(shaken[4] - still[4]);
    check(turn > 0.05, "the explosion shake did not move the camera: " + turn + " degrees");
    context.runOnClient(mc -> ReplayEditor.undo());
    context.waitTicks(2);
    double[] after = context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc));
    check(
        Math.abs(after[3] - still[3]) + Math.abs(after[4] - still[4]) < 1e-3,
        "undo did not stop the shake");
    // Auto shakes come from the recording player's hits and damage, if any.
    int autoShakes = context.computeOnClient(mc -> ReplayEditor.autoShakes());
    if (autoShakes > 0) {
      context.runOnClient(mc -> ReplayEditor.undo());
    }
    // Freeze frame: playing into it holds the replay, zooms in, then plays on.
    long freezeAt = mid + 400;
    context.runOnClient(
        mc ->
            check(
                ReplayEditor.setFreeze(
                    freezeAt,
                    new io.github.thexykril.reizo.core.timeline.SpeedCurve.Hold(
                        1500, 2, true, null)),
                "could not add a freeze frame"));
    long videoLength = context.computeOnClient(mc -> ReplayEditor.sequence().durationMs());
    context.runOnClient(mc -> ReplayPlayback.current().setPaused(false));
    context.waitFor(mc -> ReplayPlayback.current().isHeld(), 20 * 10);
    long heldAt = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    context.waitTicks(10);
    check(
        context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs()) == heldAt,
        "the replay moved during the freeze frame");
    double zoom = context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.FreezeFx.zoomNow());
    check(zoom > 1.3, "the freeze frame did not zoom in: " + zoom);
    check(
        context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.FreezeFx.spot(1.6f)) != null,
        "the freeze frame has no highlight");
    context.waitFor(mc -> !ReplayPlayback.current().isHeld(), 20 * 5);
    context.waitTicks(5);
    check(
        context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs()) > heldAt,
        "the replay did not play on after the freeze frame");
    context.runOnClient(mc -> ReplayPlayback.current().setPaused(true));
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.sequence().isEmpty()),
        "undo did not remove the freeze frame");
    if (hadClips) {
      context.runOnClient(mc -> ReplayEditor.undo());
    }
    check(
        context.computeOnClient(mc -> ReplayEditor.sequence().equals(clipsBefore)),
        "the clips did not come back");
    // Captions from chat: the server's line becomes a short-video caption.
    var chatLines = context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.ChatScan.lines(true));
    var line =
        chatLines.stream().filter(l -> l.message().contains("reizo chat caption")).findFirst();
    check(line.isPresent(), "the recorded chat line was not found: " + chatLines);
    check(!line.get().player(), "a server line counted as player chat");
    boolean inRange =
        context.computeOnClient(
            mc -> {
              long t = line.get().replayMs();
              return ReplayEditor.sequence().isEmpty()
                  ? t >= Math.max(0, ReplayEditor.inMs())
                      && (ReplayEditor.outMs() < 0 || t <= ReplayEditor.outMs())
                  : ReplayEditor.sequence().toVideo(t) >= 0;
            });
    int captions = context.computeOnClient(mc -> ReplayEditor.captionsFromChat(true));
    if (!inRange) {
      // Earlier steps may have cut that moment out of the edit: then it gets no caption.
      LOGGER.info("captions: the chat line at {} ms is outside the edit", line.get().replayMs());
      check(captions == 0, "a caption was made for a line outside the edit");
    } else {
      check(captions >= 1, "no captions from chat");
      check(
          context.computeOnClient(
              mc ->
                  ReplayEditor.titles().stream()
                      .anyMatch(
                          t ->
                              t.words().contains("reizo chat caption")
                                  && t.style()
                                      == io.github.thexykril.reizo.core.timeline.Title.Style
                                          .OUTLINE)),
          "the chat line is not a caption");
      check(
          context.computeOnClient(mc -> ReplayEditor.captionsFromChat(true)) == 0,
          "captions from chat were added twice");
      context.runOnClient(mc -> ReplayEditor.undo());
      check(
          context.computeOnClient(mc -> ReplayEditor.titles().equals(titlesBefore)),
          "undo did not remove the captions");
    }
    context.runOnClient(mc -> ReplayPlayback.seekTo(playheadBefore));
    context.waitFor(mc -> !ReplayPlayback.current().isReconfiguring(), 20 * 10);
    context.waitTicks(5);
    LOGGER.info(
        "composeShakeFreezeCaptions OK: shake {} deg, freeze zoom {}, video {} ms, {} captions, {} auto shakes",
        String.format("%.2f", turn),
        String.format("%.2f", zoom),
        videoLength,
        captions,
        autoShakes);
  }

  private static void composeCameraTrack(ClientGameTestContext context) {
    long duration = context.computeOnClient(mc -> ReplayPlayback.current().script().durationMs());
    // The camera is put back afterwards: later steps measure the picture it shows.
    double[] before =
        context.computeOnClient(
            mc ->
                new double[] {
                  mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                  mc.player.getYRot(), mc.player.getXRot()
                });
    // The recorded player shows from their first recorded sample on, which can be after the
    // playhead near the start: film the middle of the replay, where they are, then go back.
    long playheadBefore = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    boolean seeked = !context.computeOnClient(mc -> ReplayCamera.find(mc, null) != null);
    if (seeked) {
      context.runOnClient(mc -> ReplayPlayback.seekTo(duration / 2));
      context.waitTicks(5);
    }
    // The recorded player is in the world at the playhead; wait for them.
    for (int i = 0;
        i < 20 * 30
            && !context.computeOnClient(
                mc ->
                    ReplayCamera.find(mc, null) != null
                        && !ReplayPlayback.current().isReconfiguring());
        i++) {
      context.waitTick();
    }
    check(
        context.computeOnClient(mc -> ReplayCamera.find(mc, null) != null),
        "recorded player not in the world: "
            + context.computeOnClient(
                mc ->
                    "time "
                        + ReplayPlayback.current().replayTimeMs()
                        + " view "
                        + ReplayPlayback.current().view()
                        + " players "
                        + mc.level.players()
                        + " reconfiguring "
                        + ReplayPlayback.current().isReconfiguring()));
    context.runOnClient(
        mc -> {
          ReplayEditor.setShots(
              io.github.thexykril.reizo.core.camera.CameraShots.of(
                  java.util.List.of(
                      new io.github.thexykril.reizo.core.camera.CameraShot(
                          0,
                          duration,
                          io.github.thexykril.reizo.core.camera.CameraShot.Kind.FOLLOW,
                          "",
                          ""))),
              true);
          ReplayEditor.setPathPlaying(true);
        });
    context.waitTicks(3);
    check(
        context.computeOnClient(
            mc ->
                ReplayCamera.mode() == ReplayCamera.Mode.FOLLOW
                    && mc.getCameraEntity() == ReplayCamera.find(mc, null)),
        "a follow shot did not put the camera on the recorded player: "
            + context.computeOnClient(mc -> ReplayCamera.mode() + " " + mc.getCameraEntity()));
    check(
        ReplayEditor.project().cameraShots().size() == 1, "the camera track was not saved");
    String text = context.computeOnClient(mc -> studio(mc).cameraLine());
    check(text.contains("Follow"), "transport does not say the track follows: " + text);
    context.takeScreenshot("reizo-camera-track");
    // A high framing puts the follow camera well above the player (ADR 0028).
    context.runOnClient(
        mc -> {
          var track = ReplayEditor.shots();
          ReplayEditor.setShots(
              track.replace(
                  0,
                  track
                      .get(0)
                      .withFollow(
                          io.github.thexykril.reizo.core.camera.FollowStyle.of(
                              io.github.thexykril.reizo.core.camera.FollowStyle.Framing.HIGH))),
              true);
          io.github.thexykril.reizo.fabric.playback.FollowCamera.reset();
        });
    context.waitTicks(3);
    double above =
        context.computeOnClient(
            mc ->
                io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc)[1]
                    - ReplayCamera.find(mc, null).getEyeY());
    check(above > 3, "a high follow camera is only " + above + " blocks above the player");
    check(
        ReplayEditor.project().cameraShots().get(0).follow().framing()
            == io.github.thexykril.reizo.core.camera.FollowStyle.Framing.HIGH,
        "the follow framing was not saved");
    context.takeScreenshot("reizo-follow-high");
    // A path shot without keyframes leaves the live (free) camera.
    context.runOnClient(
        mc ->
            ReplayEditor.setShots(
                io.github.thexykril.reizo.core.camera.CameraShots.of(
                    java.util.List.of(
                        io.github.thexykril.reizo.core.camera.CameraShot.path(0, duration))),
                true));
    context.waitTicks(2);
    check(
        context.computeOnClient(mc -> ReplayCamera.mode() == ReplayCamera.Mode.FREE),
        "a path shot kept following");
    // Undo brings the follow shot back.
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        ReplayEditor.shots().get(0).kind()
            == io.github.thexykril.reizo.core.camera.CameraShot.Kind.FOLLOW,
        "undo did not restore the follow shot");
    // An orbit round the recorded player: path keyframes aimed at them, previewed at once.
    int keysBefore = context.computeOnClient(mc -> ReplayEditor.path().size());
    context.runOnClient(
        mc ->
            ReplayEditor.addMove(
                mc,
                io.github.thexykril.reizo.core.camera.CameraMoves.Move.ORBIT,
                ReplayCamera.find(mc, null)));
    context.waitTicks(3);
    check(
        context.computeOnClient(mc -> ReplayEditor.path().size()) >= 9
            && ReplayEditor.isPathPlaying(),
        "the orbit did not make keyframes or did not preview");
    double aimError =
        context.computeOnClient(
            mc -> {
              double[] cam = io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc);
              var who = ReplayCamera.find(mc, null);
              double dx = who.getX() - cam[0];
              double dz = who.getZ() - cam[2];
              double want = Math.toDegrees(Math.atan2(-dx, dz));
              double d = ((want - cam[3]) % 360 + 540) % 360 - 180;
              return Math.abs(d);
            });
    check(aimError < 12, "the orbit camera looks " + aimError + " degrees away from the player");
    context.takeScreenshot("reizo-camera-orbit");
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.path().size()) == keysBefore,
        "undo did not remove the orbit");
    // A POV shot with a smooth-out: over its last second the camera leaves the player's eyes for
    // the follow camera of the next shot, showing their body on the way, and arrives there when
    // the POV shot ends (ADR 0026).
    boolean wasRunning = context.computeOnClient(mc -> ReplayPlayback.current().clock().isRunning());
    long glideFrom = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    if (duration - glideFrom < 3000 && duration > 3600) {
      // Room for the glide: back to a few seconds before the end, with the player there.
      long room = duration - 3300;
      context.runOnClient(mc -> ReplayPlayback.seekTo(room));
      context.waitTicks(5);
      context.waitFor(
          mc ->
              !ReplayPlayback.current().isReconfiguring() && ReplayCamera.find(mc, null) != null,
          20 * 10);
      glideFrom = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    }
    if (duration - glideFrom < 3000) {
      LOGGER.warn("composeCameraTrack: too close to the end to check the glide ({})", glideFrom);
    } else {
      context.runOnClient(
          mc -> {
            ReplayPlayback.current().setPaused(true);
            long now = ReplayPlayback.current().replayTimeMs();
            long end = Math.max(now + 2500, duration);
            ReplayEditor.setShots(
                io.github.thexykril.reizo.core.camera.CameraShots.of(
                    java.util.List.of(
                        new io.github.thexykril.reizo.core.camera.CameraShot(
                            0,
                            now + 2000,
                            io.github.thexykril.reizo.core.camera.CameraShot.Kind.POV,
                            "",
                            "",
                            1500),
                        new io.github.thexykril.reizo.core.camera.CameraShot(
                            now + 2000,
                            end,
                            io.github.thexykril.reizo.core.camera.CameraShot.Kind.FOLLOW,
                            "",
                            ""))),
                true);
          });
      context.waitTicks(3);
      check(
          context.computeOnClient(mc -> ReplayCamera.mode() == ReplayCamera.Mode.POV),
          "the POV shot did not look through the player's eyes");
      context.runOnClient(
          mc -> {
            io.github.thexykril.reizo.fabric.playback.CameraBlend.takeFastest();
            ReplayPlayback.current().setPaused(false);
          });
      // Watch each tick until the POV shot ends: some tick must be inside the glide.
      String glide = null;
      String last = "";
      for (int i = 0; i < 80 && glide == null; i++) {
        context.waitTick();
        last =
            context.computeOnClient(
                mc -> {
                  var target = ReplayCamera.find(mc, null);
                  var camera = mc.gameRenderer.getMainCamera().position();
                  double fromEyes =
                      target == null ? -1 : camera.distanceTo(target.getEyePosition());
                  return ReplayCamera.mode()
                      + " "
                      + mc.options.getCameraType()
                      + " "
                      + io.github.thexykril.reizo.fabric.playback.CameraBlend.glidingOutOfPov()
                      + " "
                      + fromEyes;
                });
        if (last.startsWith("POV THIRD_PERSON_BACK true")
            && Double.parseDouble(last.substring(last.lastIndexOf(' ') + 1)) > 0.05) {
          glide = last;
        } else if (!last.startsWith("POV")) {
          break;
        }
      }
      check(glide != null, "no glide out of the POV shot: " + last);
      for (int i = 0;
          i < 80 && context.computeOnClient(mc -> ReplayCamera.mode() == ReplayCamera.Mode.POV);
          i++) {
        context.waitTick(); // until the POV shot ends
      }
      context.waitTicks(2);
      String landed =
          context.computeOnClient(
              mc ->
                  ReplayCamera.mode()
                      + " "
                      + io.github.thexykril.reizo.fabric.playback.CameraBlend.glidingOutOfPov());
      // The recording is short: the player may be gone by now, which leaves the free camera.
      check(
          landed.equals("FOLLOW false") || landed.startsWith("FREE"),
          "the glide did not hand over to the follow shot: " + landed);
      // No frame jumps: not where the glide leaves the eyes, nor where the follow shot takes over
      // (a cut from the eyes to the follow camera is a step of several blocks).
      // A glide of a few blocks over 1.5 s moves a few blocks per second; a cut of 4 blocks in one
      // frame is over 20 even at the 5 frames per second of a software-rendered test.
      double speed =
          context.computeOnClient(
              mc -> io.github.thexykril.reizo.fabric.playback.CameraBlend.takeFastest());
      if (landed.equals("FOLLOW false")) {
        check(speed < 15, "the camera jumped around the glide: " + speed + " blocks/s");
      }
      LOGGER.info("composeCameraTrack: fastest camera move across the glide {} blocks/s", speed);
      exportShotSwitch(context, glideFrom, duration);
    }
    context.runOnClient(
        mc -> {
          ReplayPlayback.current().setPaused(!wasRunning);
          ReplayEditor.setShots(
              io.github.thexykril.reizo.core.camera.CameraShots.of(
                  java.util.List.of(
                      new io.github.thexykril.reizo.core.camera.CameraShot(
                          0,
                          duration,
                          io.github.thexykril.reizo.core.camera.CameraShot.Kind.FOLLOW,
                          "",
                          ""))),
              true);
        });
    context.runOnClient(
        mc -> {
          ReplayEditor.setShots(io.github.thexykril.reizo.core.camera.CameraShots.empty(), true);
          ReplayEditor.setPathPlaying(false);
          ReplayCamera.set(mc, ReplayCamera.Mode.FREE);
          // Free camera a few blocks in front of the recorded player, looking at them.
          var target = ReplayCamera.find(mc, null);
          var look = target.getLookAngle().multiply(1, 0, 1).normalize();
          double x = target.getX() + look.x * 4;
          double z = target.getZ() + look.z * 4;
          float yaw = (float) Math.toDegrees(Math.atan2(-(target.getX() - x), target.getZ() - z));
          mc.player.snapTo(x, target.getY(), z, yaw, 0);
        });
    context.waitTicks(3);
    String picked =
        context.computeOnClient(
            mc -> {
              var p = io.github.thexykril.reizo.fabric.playback.PlayerPicker.at(mc, 0.5, 0.5);
              return p == null ? null : p.getName().getString();
            });
    check(picked != null, "the player in front of the camera was not picked");
    double[] centre = context.computeOnClient(mc -> studio(mc).viewCentre());
    context.getInput().setCursorPos(centre[0], centre[1]);
    context.waitTicks(1);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
    context.waitTicks(2);
    check(
        picked.equals(context.computeOnClient(mc -> studio(mc).playerMenuOpen())),
        "right-click on the player did not open their menu");
    check(
        !context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.ui.EditorFly.active()),
        "right-click on a player started flying");
    context.takeScreenshot("reizo-player-menu");
    // The menu's Follow: clicking outside closes it, a choice applies it.
    context.runOnClient(
        mc ->
            io.github.thexykril.reizo.fabric.ui.PlayerActions.view(
                mc, ReplayCamera.find(mc, null), ReplayCamera.Mode.FOLLOW));
    context.getInput().setCursorPos(4, 4);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(2);
    check(context.computeOnClient(mc -> studio(mc).playerMenuOpen()) == null, "menu stayed open");
    check(
        context.computeOnClient(mc -> ReplayCamera.mode() == ReplayCamera.Mode.FOLLOW),
        "Follow from the menu did not follow");
    // Shift leaves the player, outside the editor, like spectator mode.
    context.runOnClient(mc -> mc.setScreen(null));
    context.waitTicks(2);
    context.getInput().holdKey(InputConstants.KEY_LSHIFT);
    context.waitTicks(3);
    context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
    context.waitTicks(1);
    check(
        context.computeOnClient(
            mc ->
                ReplayCamera.wanted() == ReplayCamera.Mode.FREE
                    && mc.getCameraEntity() == mc.player),
        "Shift did not leave the followed player");
    context.runOnClient(mc -> mc.setScreen(io.github.thexykril.reizo.fabric.ui.Editor.create()));
    context.waitFor(mc -> studioOpen(mc), 20 * 5);
    // Back to the playhead the tests before left, then the camera pose: a backwards seek plays
    // the replay from its start, which puts the camera where the recorded player arrives.
    if (seeked) {
      context.runOnClient(mc -> ReplayPlayback.seekTo(playheadBefore));
      context.waitTicks(5);
    }
    context.waitFor(mc -> !ReplayPlayback.current().isReconfiguring(), 20 * 10);
    context.runOnClient(
        mc -> {
          mc.player.snapTo(before[0], before[1], before[2], (float) before[3], (float) before[4]);
          mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        });
    context.waitTicks(2);
    LOGGER.info("composeCameraTrack OK: picked {}", picked);
  }

  /**
   * The render screen stays up with the result after an export; its Done button goes back to where
   * the export started.
   */
  private static void closeRenderScreen(ClientGameTestContext context) {
    String shown =
        context.computeOnClient(
            mc ->
                mc.screen instanceof io.github.thexykril.reizo.fabric.ui.RenderScreen r
                    ? r.getShownPhase() + ""
                    : "none");
    LOGGER.info("render screen after the export: {}", shown);
    context.runOnClient(
        mc -> {
          if (mc.screen instanceof io.github.thexykril.reizo.fabric.ui.RenderScreen r) {
            r.close();
          }
        });
    context.waitTicks(2);
  }

  /**
   * The same POV-to-follow glide, rendered: the export starts straight from the editor with the
   * render screen up (never waiting for the editor to close), and the camera never jumps between
   * rendered frames across the glide and the cut to the follow shot.
   */
  private static void exportShotSwitch(ClientGameTestContext context, long from, long duration) {
    if (io.github.thexykril.reizo.core.export.FfmpegCommand.locate(null, System.getenv("PATH"))
        .isEmpty()) {
      LOGGER.warn("exportShotSwitch SKIPPED: ffmpeg not on PATH");
      return;
    }
    long cut = from + 1500;
    long out = Math.min(duration, from + 2500);
    // One range, not the clips earlier steps left: a cut between clips is a real jump.
    java.util.concurrent.atomic.AtomicReference<io.github.thexykril.reizo.core.timeline.Sequence>
        clips = new java.util.concurrent.atomic.AtomicReference<>();
    context.runOnClient(
        mc -> {
          clips.set(ReplayEditor.sequence());
          ReplayEditor.clearClips();
          ReplayPlayback.current().setPaused(true);
          ReplayEditor.setShots(
              io.github.thexykril.reizo.core.camera.CameraShots.of(
                  java.util.List.of(
                      new io.github.thexykril.reizo.core.camera.CameraShot(
                          0, cut, io.github.thexykril.reizo.core.camera.CameraShot.Kind.POV, "", "",
                          1000),
                      new io.github.thexykril.reizo.core.camera.CameraShot(
                          cut, duration,
                          io.github.thexykril.reizo.core.camera.CameraShot.Kind.FOLLOW, "", ""))),
              true);
          ReplayEditor.setRegion(true, from);
          ReplayEditor.setRegion(false, out);
        });
    java.util.concurrent.atomic.AtomicReference<ExportSession> result =
        new java.util.concurrent.atomic.AtomicReference<>();
    context.runOnClient(
        mc -> {
          var render = ReplayEditor.project().render;
          render.fps = 20;
          render.width = 0;
          render.height = 0;
          render.crf = 35;
          render.codec = "libx264";
          render.audio = false;
          render.output = "gametest-shots.mp4";
          check(ExportControls.exportCurrent(mc, result::set, mc.screen), "export did not start");
        });
    context.waitTicks(1);
    check(
        context.computeOnClient(
            mc -> mc.screen instanceof io.github.thexykril.reizo.fabric.ui.RenderScreen),
        "the render screen did not open: " + context.computeOnClient(mc -> "" + mc.screen));
    // Frames are rendered with the render screen (and so the editor's place) still up.
    context.waitFor(
        mc -> ExportSession.current() != null && ExportSession.current().framesCaptured() > 0,
        20 * 60);
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.playback.CameraBlend.takeFastest());
    context.waitFor(mc -> result.get() != null, 20 * 240);
    double speed =
        context.computeOnClient(
            mc -> io.github.thexykril.reizo.fabric.playback.CameraBlend.takeFastest());
    ExportSession s = result.get();
    check(s.state() == ExportSession.State.DONE, "shot export ended " + s.state() + ": " + s.error());
    var job = io.github.thexykril.reizo.fabric.export.RenderJob.current();
    check(
        job != null && job.phase() == io.github.thexykril.reizo.fabric.export.RenderJob.Phase.DONE,
        "render screen job: " + (job == null ? null : job.phase()));
    int expected = new io.github.thexykril.reizo.core.export.ExportPlan(from, out, 20).frameCount();
    check(s.framesCaptured() == expected, "captured " + s.framesCaptured() + " of " + expected);
    check(
        job.framesDone() == expected && job.totalFrames() == expected,
        "render screen counted " + job.framesDone() + " of " + job.totalFrames());
    boolean followed =
        context.computeOnClient(mc -> ReplayCamera.find(mc, null) != null);
    LOGGER.info("exportShotSwitch: fastest camera move in the export {} blocks/s", speed);
    if (followed) {
      check(speed < 15, "the exported camera jumped around the shot switch: " + speed + " blocks/s");
    }
    // The screen shows the end on its next frame.
    context.waitFor(
        mc ->
            !(mc.screen instanceof io.github.thexykril.reizo.fabric.ui.RenderScreen r)
                || r.getShownPhase() == io.github.thexykril.reizo.fabric.export.RenderJob.Phase.DONE,
        20 * 5);
    String percent =
        context.computeOnClient(
            mc ->
                mc.screen instanceof io.github.thexykril.reizo.fabric.ui.RenderScreen r
                    ? r.getShownPhase() + " " + r.getShownPercent()
                    : "closed: " + mc.screen);
    context.takeScreenshot("reizo-render-done");
    check(percent.equals("DONE 100"), "render screen after the export: " + percent);
    // Back to the editor, with the region cleared again.
    context.runOnClient(
        mc -> {
          ((io.github.thexykril.reizo.fabric.ui.RenderScreen) mc.screen).close();
          ReplayEditor.setRegion(true, -1);
          ReplayEditor.setRegion(false, -1);
          if (!clips.get().isEmpty()) {
            ReplayEditor.editClips(any -> clips.get());
          }
        });
    context.waitFor(mc -> studioOpen(mc), 20 * 10);
  }

  /** The new editor's keys (select all, delete, undo) and its right-click menu on a keyframe. */
  /**
   * Flying the camera without leaving the editor: right button held over the world view, then the
   * forward key and a mouse move fly and turn the free camera; letting go stops it.
   */
  private static void composeFly(ClientGameTestContext context) {
    var screen =
        context.computeOnClient(
            mc -> (io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen);
    // Near the top of the view: a right-click on a player opens their menu instead of flying.
    double[] centre = context.computeOnClient(mc -> screen.viewPoint(0.5, 0.12));
    var start = context.computeOnClient(mc -> mc.player.position());
    float yaw = context.computeOnClient(mc -> mc.player.getYRot());
    context.getInput().setCursorPos(centre[0], centre[1]);
    context.waitTicks(1);
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
    context.waitTicks(2);
    check(
        context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.ui.EditorFly.active()),
        "right button over the world view did not start flying: "
            + context.computeOnClient(
                mc ->
                    "view centre "
                        + java.util.Arrays.toString(centre)
                        + " cursor "
                        + io.github.thexykril.reizo.fabric.compat.Compat.mouseX(mc)
                        + ","
                        + io.github.thexykril.reizo.fabric.compat.Compat.mouseY(mc)
                        //? if <26.4 {
                        + " right "
                        + mc.mouseHandler.isRightPressed()
                        //?}
                        + " mode "
                        + ReplayCamera.mode()
                        + " view "
                        + io.github.thexykril.reizo.fabric.ui.Editor.currentView()
                        + " clicks "
                        + screen.flyClicks()));
    context.getInput().setCursorPos(centre[0] + 40, centre[1]);
    context.getInput().holdKey(InputConstants.KEY_W);
    context.waitTicks(20);
    context.getInput().releaseKey(InputConstants.KEY_W);
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
    context.waitTicks(2);
    var end = context.computeOnClient(mc -> mc.player.position());
    float turned = context.computeOnClient(mc -> mc.player.getYRot()) - yaw;
    check(
        !context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.ui.EditorFly.active()),
        "letting go of the right button did not stop flying");
    check(context.computeOnClient(mc -> mc.screen == screen), "flying closed the editor");
    check(end.distanceTo(start) > 1, "the camera did not fly: " + start + " -> " + end);
    check(Math.abs(turned) > 1, "the mouse did not turn the camera: " + turned);
    LOGGER.info("composeFly OK: {} -> {}, turned {}", start, end, turned);
  }

  /** Home and End go to the video's ends; "," steps one tick back, paused. */
  private static void composeNavigationKeys(ClientGameTestContext context) {
    // One clip over the whole replay, so the video's ends are the replay's.
    context.runOnClient(mc -> ReplayEditor.clearClips());
    context.waitTicks(2);
    context.getInput().pressKey(InputConstants.KEY_END);
    context.waitTicks(3);
    long end = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    context.getInput().pressKey(InputConstants.KEY_HOME);
    context.waitFor(mc -> ReplayPlayback.current().replayTimeMs() < end, 20 * 10);
    context.waitTicks(3);
    long start = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    check(end > start + 500, "Home/End did not move the playhead: end " + end + ", start " + start);
    context.getInput().pressKey(InputConstants.KEY_END);
    context.waitFor(mc -> ReplayPlayback.current().replayTimeMs() > start + 500, 20 * 10);
    context.waitTicks(3);
    long before = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    context.getInput().pressKey(InputConstants.KEY_COMMA);
    context.waitTicks(5);
    long after = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    check(
        !context.computeOnClient(mc -> ReplayPlayback.current().clock().isRunning()),
        "a tick step did not pause");
    check(after < before && after >= before - 200, "',' did not step back a tick: " + before + " -> " + after);
    LOGGER.info("composeNavigationKeys OK: start {}, end {}, step {} -> {}", start, end, before, after);
  }

  /**
   * The studio parts of the editor: T adds a title that can be dragged and deleted, a click on a
   * cut's badge picks it for a transition, and keyframe motion is set and undone.
   */
  private static void composeStudio(ClientGameTestContext context) {
    var screen =
        context.computeOnClient(
            mc -> (io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen);
    context.runOnClient(mc -> { mc.setScreen(screen); clearOneConfigNotifications(); });
    context.waitTicks(2);
    // Later checks expect the playhead where the earlier ones left it.
    long playheadBefore = context.computeOnClient(mc -> ReplayPlayback.current().replayTimeMs());
    // Two clips, split in the middle, and the playhead a quarter in, so the title has room to move.
    long[] range = context.computeOnClient(mc -> screen.visibleRange());
    long length = range[1] - range[0];
    context.runOnClient(mc -> ReplayEditor.seekVideo(length / 2));
    context.waitTicks(3);
    context.getInput().pressKey(InputConstants.KEY_C);
    context.waitTicks(2);
    context.runOnClient(mc -> ReplayEditor.seekVideo(length / 4));
    context.waitTicks(3);
    int titlesBefore = context.computeOnClient(mc -> ReplayEditor.titles().size());
    context.getInput().pressKey(InputConstants.KEY_T);
    context.waitTicks(3);
    var titles = context.computeOnClient(mc -> ReplayEditor.titles());
    check(titles.size() == titlesBefore + 1, "T did not add a title: " + titles);
    check(context.computeOnClient(mc -> screen.selectedTitle()) == titles.size() - 1, "new title not selected");
    long start = titles.get(titles.size() - 1).startMs();
    // The title over the picture, partway in.
    context.runOnClient(mc -> ReplayEditor.seekVideo(start + 700));
    context.waitTicks(10);
    context.takeScreenshot("reizo-compose-title-preview");
    double[] p = context.computeOnClient(mc -> screen.titlePoint(titles.size() - 1, 0.5));
    check(p != null, "title not on the timeline: " + screen.timelineArea());
    composeDrag(context, p, 30);
    long moved = context.computeOnClient(mc -> ReplayEditor.titles().get(ReplayEditor.titles().size() - 1).startMs());
    check(moved != start, "dragging the title did not move it: " + start);
    context.runOnClient(mc -> ReplayEditor.undo());
    check(
        context.computeOnClient(mc -> ReplayEditor.titles().get(ReplayEditor.titles().size() - 1).startMs()) == start,
        "undo did not move the title back");
    context.takeScreenshot("reizo-compose-title");
    // The shortcut sheet opens on "?" and closes again.
    context.getInput().pressKey(InputConstants.KEY_SLASH);
    context.waitTicks(2);
    context.takeScreenshot("reizo-compose-keys");
    context.getInput().pressKey(InputConstants.KEY_SLASH);
    context.waitTicks(2);
    context.getInput().pressKey(InputConstants.KEY_DELETE);
    context.waitTicks(2);
    check(context.computeOnClient(mc -> ReplayEditor.titles().size()) == titlesBefore, "Delete kept the title");
    // Keyframe motion: hold on the first keyframe, then undo.
    var keys = context.computeOnClient(mc -> ReplayEditor.path().keyframes());
    if (keys.size() >= 2) {
      long k = keys.get(0).timeMs();
      context.runOnClient(
          mc ->
              ReplayEditor.setKeyframeMotion(
                  k,
                  io.github.thexykril.reizo.core.camera.CameraKeyframe.Curve.HOLD,
                  io.github.thexykril.reizo.core.camera.CameraKeyframe.Ease.OUT));
      check(
          context.computeOnClient(mc -> ReplayEditor.path().keyframes().get(0).curve())
              == io.github.thexykril.reizo.core.camera.CameraKeyframe.Curve.HOLD,
          "keyframe motion not set");
      context.runOnClient(mc -> ReplayEditor.undo());
      check(
          context.computeOnClient(mc -> ReplayEditor.path().keyframes().get(0).curve())
              == io.github.thexykril.reizo.core.camera.CameraKeyframe.Curve.PATH,
          "undo did not restore the keyframe motion");
    }
    // A cut's badge: clicking it selects the clip after the cut.
    var seq = context.computeOnClient(mc -> ReplayEditor.sequence());
    if (seq.size() >= 2) {
      double[] badge = context.computeOnClient(mc -> screen.transitionPoint(1));
      check(badge != null, "no transition badge on the cut");
      context.getInput().setCursorPos(badge[0], badge[1]);
      context.waitTicks(1);
      context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
      context.waitTicks(3);
      check(context.computeOnClient(mc -> screen.selectedClip()) == 1, "clicking the cut did not pick it");
      context.runOnClient(
          mc ->
              ReplayEditor.setTransition(
                  1,
                  io.github.thexykril.reizo.core.timeline.Transition.of(
                      io.github.thexykril.reizo.core.timeline.Transition.Kind.DIP_BLACK)));
      context.waitTicks(2);
      context.takeScreenshot("reizo-compose-transition");
      check(
          context.computeOnClient(mc -> ReplayEditor.sequence().transitionInto(1).kind())
              == io.github.thexykril.reizo.core.timeline.Transition.Kind.DIP_BLACK,
          "transition not set");
      context.runOnClient(mc -> ReplayEditor.undo());
      // A crossfade: playing across the cut keeps the outgoing picture for the editor's preview.
      context.runOnClient(
          mc ->
              ReplayEditor.setTransition(
                  1,
                  io.github.thexykril.reizo.core.timeline.Transition.of(
                          io.github.thexykril.reizo.core.timeline.Transition.Kind.WIPE)
                      .withDuration(1200)));
      long cut = context.computeOnClient(mc -> ReplayEditor.sequence().startOf(1));
      context.runOnClient(mc -> ReplayEditor.seekVideo(Math.max(0, cut - 800)));
      context.waitTicks(5);
      context.runOnClient(mc -> ReplayPlayback.current().setPaused(false));
      context.waitFor(mc -> ReplayEditor.videoNow() > cut + 150, 20 * 15);
      context.runOnClient(mc -> ReplayPlayback.current().setPaused(true));
      context.waitFor(
          mc -> io.github.thexykril.reizo.fabric.playback.BlendPreview.heldFor(1) != null, 20 * 5);
      context.runOnClient(mc -> ReplayEditor.seekVideo(cut + 500));
      context.waitTicks(10);
      context.takeScreenshot("reizo-compose-blend");
      context.runOnClient(mc -> ReplayEditor.undo());
    }
    context.runOnClient(mc -> ReplayEditor.clearClips());
    context.waitTicks(2);
    context.runOnClient(mc -> ReplayPlayback.seekTo(playheadBefore));
    context.waitFor(
        mc ->
            mc.level != null
                && ReplayPlayback.current() != null
                && Math.abs(ReplayPlayback.current().replayTimeMs() - playheadBefore) < 500,
        20 * 20);
    // Idle and paused, the editor makes the missing clip pictures, then puts the playhead back.
    context.runOnClient(
        mc -> {
          io.github.thexykril.reizo.fabric.playback.ClipThumbnails.forget();
          io.github.thexykril.reizo.fabric.playback.FilmstripFill.setEnabled(true);
        });
    // While it steps through the replay, the viewer is covered and world sounds are silent.
    context.waitFor(
        mc ->
            io.github.thexykril.reizo.fabric.playback.FilmstripFill.active()
                && io.github.thexykril.reizo.fabric.playback.FilmstripFill.made() >= 1,
        20 * 40);
    context.runOnClient(
        mc -> {
          check(
              io.github.thexykril.reizo.fabric.playback.FilmstripFill.coverShownSinceStart(),
              "the viewer was not covered while the filmstrip fill stepped through the replay");
          var sound =
              net.minecraft.client.resources.sounds.SimpleSoundInstance.forAmbientAddition(
                  net.minecraft.sounds.SoundEvents.ITEM_PICKUP);
          check(
              mc.getSoundManager().play(sound)
                  == net.minecraft.client.sounds.SoundEngine.PlayResult.NOT_STARTED,
              "a world sound played during the filmstrip fill");
        });
    context.waitFor(mc -> io.github.thexykril.reizo.fabric.playback.FilmstripFill.made() >= 2, 20 * 40);
    for (int i = 0; i < 200 && context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.FilmstripFill.active()); i++) {
      context.waitTicks(2);
    }
    context.waitTicks(5);
    context.takeScreenshot("reizo-compose-filmstrip");
    check(
        context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.ClipThumbnails.count()) >= 1,
        "the filmstrip fill made no pictures");
    // Kept on disk, so the recording opens with its filmstrips next time.
    check(
        context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.playback.ClipThumbnails.cachedCount()) >= 1,
        "no clip picture was kept on disk");
    context.runOnClient(
        mc -> {
          io.github.thexykril.reizo.fabric.playback.FilmstripFill.touch();
          io.github.thexykril.reizo.fabric.playback.FilmstripFill.setEnabled(false);
        });
    context.runOnClient(mc -> ReplayPlayback.seekTo(playheadBefore));
    context.waitFor(
        mc ->
            mc.level != null
                && ReplayPlayback.current() != null
                && Math.abs(ReplayPlayback.current().replayTimeMs() - playheadBefore) < 500,
        20 * 20);
    context.waitTicks(5);
    LOGGER.info("composeStudio OK: title at {}, moved to {}", start, moved);
  }

  /**
   * Opens every Properties group, Settings included, with a mod setting that has no range and a
   * value that is not a number among them: the editor must keep drawing (it closed with "The UI
   * hit a rendering error" before).
   */
  private static void composeEveryPropertiesGroup(ClientGameTestContext context) {
    context.runOnClient(
        mc -> {
          io.github.thexykril.reizo.fabric.settings.KeyframedSettings.addForTests(
              new io.github.thexykril.reizo.fabric.settings.KeyframedSetting() {
                public String id() { return "test:no_range"; }
                public String group() { return "Test mod"; }
                public String label() { return "No range"; }
                public io.github.thexykril.reizo.core.effects.PropertyTracks.Kind kind() {
                  return io.github.thexykril.reizo.core.effects.PropertyTracks.Kind.NUMBER;
                }
                public double min() { return 1; }
                public double max() { return 1; }
                public double get() { return Double.NaN; }
                public void set(double value) {}
              });
          io.github.thexykril.reizo.fabric.settings.KeyframedSettings.addForTests(
              new io.github.thexykril.reizo.fabric.settings.KeyframedSetting() {
                public String id() { return "test:not_a_number"; }
                public String group() { return "Test mod"; }
                public String label() { return "Not a number"; }
                public io.github.thexykril.reizo.core.effects.PropertyTracks.Kind kind() {
                  return io.github.thexykril.reizo.core.effects.PropertyTracks.Kind.NUMBER;
                }
                public double min() { return 0; }
                public double max() { return 1; }
                public double get() { return Double.NaN; }
                public void set(double value) {}
              });
          studio(mc).openEveryGroup();
        });
    context.waitTicks(10);
    check(context.computeOnClient(RecordingGameTest::studioOpen), "opening every Properties group closed the editor");
    // A group folds and opens again, any number of times.
    check(
        context.computeOnClient(
            mc -> {
              var st = studio(mc);
              boolean ok = !st.isFolded("look");
              st.toggleFold("look");
              ok &= st.isFolded("look");
              st.toggleFold("look");
              ok &= !st.isFolded("look");
              st.toggleFold("look");
              ok &= st.isFolded("look");
              st.toggleFold("look");
              return ok && !st.isFolded("look");
            }),
        "a Properties group did not fold and open again");
    check(
        io.github.thexykril.reizo.fabric.settings.KeyframedSettings.find("test:no_range") == null,
        "a setting without a range is listed");
    context.takeScreenshot("reizo-compose-properties");
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.settings.KeyframedSettings.clearForTests());
    LOGGER.info("composeEveryPropertiesGroup OK");
  }

  private static void composeKeysAndMenu(ClientGameTestContext context) {
    var screen =
        context.computeOnClient(
            mc -> (io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen);
    List<Long> before = keyframeTimes();
    check(before.size() >= 2, "need keyframes for the key test: " + before);
    context.getInput().holdKey(InputConstants.KEY_LCONTROL);
    context.getInput().pressKey(InputConstants.KEY_A);
    context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
    context.waitTicks(2);
    Set<Long> all = context.computeOnClient(mc -> screen.selectedTimes());
    check(all.size() == before.size(), "Ctrl+A did not select every keyframe: " + all);
    context.getInput().pressKey(InputConstants.KEY_DELETE);
    context.waitTicks(2);
    check(keyframeTimes().isEmpty(), "Delete left keyframes: " + keyframeTimes());
    context.getInput().holdKey(InputConstants.KEY_LCONTROL);
    context.getInput().pressKey(InputConstants.KEY_Z);
    context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
    context.waitTicks(2);
    check(keyframeTimes().equals(before), "Ctrl+Z did not restore the keyframes: " + keyframeTimes());
    // Right-click a keyframe: the menu selects it alone.
    long target = -1;
    double[] p = null;
    for (long t : before) {
      p = context.computeOnClient(mc -> screen.keyframePoint(t));
      if (p != null && p[0] > 0) {
        target = t;
        break;
      }
    }
    check(target >= 0, "no keyframe on the (zoomed) timeline: " + before);
    context.getInput().setCursorPos(p[0], p[1]);
    context.waitTicks(1);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
    context.waitTicks(3);
    Set<Long> picked = context.computeOnClient(mc -> screen.selectedTimes());
    long clicked = target;
    check(
        picked.equals(Set.of(clicked)),
        "right-clicking keyframe " + target + " did not open its menu: selection " + picked);
    check(
        context.computeOnClient(mc -> mc.screen == screen),
        "right-click left the editor");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitTicks(2);
    if (context.computeOnClient(mc -> mc.screen != screen)) {
      context.runOnClient(mc -> mc.setScreen(screen));
      context.waitTicks(2);
    }
    LOGGER.info("composeKeysAndMenu OK: {} keyframes, menu on {}", before.size(), target);
  }

  private static double[] composePoint(ClientGameTestContext context, int clip, double fraction) {
    double[] p =
        context.computeOnClient(
            mc ->
                ((io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen)
                    .clipPoint(clip, fraction));
    check(p != null, "clip " + clip + " not on the Compose timeline");
    return p;
  }

  private static int composeSelectedClip(ClientGameTestContext context) {
    return context.computeOnClient(
        mc -> ((io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen).selectedClip());
  }

  /** Presses at a window point, moves the mouse by {@code dx} in steps and releases. */
  private static void composeDrag(ClientGameTestContext context, double[] at, double dx) {
    context.getInput().setCursorPos(at[0], at[1]);
    context.waitTicks(1);
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(1);
    for (int i = 0; i < 6; i++) {
      context.getInput().moveCursor(dx / 6, 0);
      context.waitTicks(1);
    }
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(2);
  }

  /** Dismisses every OneConfig notification on screen; does nothing without OneConfig. */
  private static void clearOneConfigNotifications() {
    if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("oneconfig")) {
      return;
    }
    try {
      Class<?> manager =
          Class.forName("org.polyfrost.oneconfig.api.notifications.v1.NotificationsManager");
      manager.getMethod("clearAll").invoke(manager.getField("INSTANCE").get(null));
    } catch (ReflectiveOperationException e) {
      throw new AssertionError("could not clear OneConfig notifications", e);
    }
  }

  private static io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen studio(Minecraft mc) {
    return (io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen) mc.screen;
  }

  private static boolean studioOpen(Minecraft mc) {
    return mc.screen instanceof io.github.thexykril.reizo.fabric.ui.ComposeTimelineScreen;
  }

  private void checkTimeline(ClientGameTestContext context) {
    long duration = ReplayPlayback.current().script().durationMs();
    long middle = duration / 2;
    context.runOnClient(
        mc ->
            ReplayEditor.putKeyframe(
                new CameraKeyframe(middle, mc.player.getX(), mc.player.getEyeY(), 0, 0, 0, 0, 70)));
    context.getInput().pressKey(InputConstants.KEY_Y);
    context.waitTicks(3);
    check(
        context.computeOnClient(RecordingGameTest::studioOpen),
        "Y did not open the editor: " + context.computeOnClient(mc -> String.valueOf(mc.screen)));
    // OneConfig's notifications (its first-launch toast, Reizo's own) sit over the window's
    // bottom-right corner and take clicks there; clear them so the drag reaches the timeline.
    // The screen's opening animation settles first, so the keyframe is where it is drawn.
    context.runOnClient(mc -> clearOneConfigNotifications());
    context.runOnClient(mc -> ReplayPlayback.current().setPaused(true));
    context.waitTicks(12);
    double[] at = context.computeOnClient(mc -> studio(mc).keyframePoint(middle));
    check(at != null, "middle keyframe not on the timeline: "
        + context.computeOnClient(mc -> studio(mc).timelineArea()));
    // Drag the middle keyframe 30 pixels to the left.
    context.getInput().setCursorPos(at[0], at[1]);
    context.waitTicks(1);
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(1);
    for (int i = 0; i < 6; i++) {
      context.getInput().moveCursor(-5, 0);
      context.waitTicks(1);
    }
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(2);
    List<Long> afterDrag = keyframeTimes();
    check(afterDrag.size() == 3, "drag changed the keyframe count: " + afterDrag);
    long moved = afterDrag.get(1);
    check(
        moved < middle - 50,
        "keyframe was not dragged left: " + middle + " -> " + moved + ", pressed at " + at[0] + ","
            + at[1] + ", timeline " + context.computeOnClient(mc -> studio(mc).timelineArea())
            + ", selected " + context.computeOnClient(mc -> studio(mc).selectedTimes())
            + ", window " + context.computeOnClient(mc -> mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight())
            + ", screen " + context.computeOnClient(mc -> String.valueOf(mc.screen)));
    Set<Long> selected = context.computeOnClient(mc -> studio(mc).selectedTimes());
    check(selected.equals(Set.of(moved)), "dragged keyframe not selected: " + selected);

    context.getInput().holdControl();
    context.getInput().pressKey(InputConstants.KEY_Z);
    context.getInput().releaseControl();
    context.waitTicks(1);
    check(keyframeTimes().get(1) == middle, "Ctrl+Z did not undo the drag: " + keyframeTimes());
    context.getInput().holdControl();
    context.getInput().pressKey(InputConstants.KEY_Y);
    context.getInput().releaseControl();
    context.waitTicks(1);
    check(keyframeTimes().get(1) == moved, "Ctrl+Y did not redo the drag: " + keyframeTimes());

    context.getInput().pressKey(InputConstants.KEY_I);
    context.waitTicks(1);
    long in = ReplayEditor.inMs();
    check(in >= 0, "I did not set the export start");
    context.takeScreenshot("reizo-timeline");
    context.getInput().holdShift();
    context.getInput().pressKey(InputConstants.KEY_I);
    context.getInput().releaseShift();
    context.waitTicks(1);
    check(ReplayEditor.inMs() == -1, "Shift+I did not clear the export start");

    // Space plays and pauses; then a click on the ruler at a quarter of the recording seeks there.
    context.getInput().pressKey(InputConstants.KEY_SPACE);
    context.waitTicks(1);
    check(ReplayPlayback.current().clock().isRunning(), "Space did not play the replay");
    context.getInput().pressKey(InputConstants.KEY_SPACE);
    context.waitTicks(1);
    check(!ReplayPlayback.current().clock().isRunning(), "Space did not pause the replay");
    int seeks = ReplayPlayback.current().seeksDone();
    var cameraBefore = context.computeOnClient(mc -> mc.player.position());
    double[] ruler = context.computeOnClient(mc -> studio(mc).rulerPoint(duration / 4));
    check(ruler != null, "no ruler");
    context.getInput().setCursorPos(ruler[0], ruler[1]);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitFor(
        mc -> {
          ReplayServer r = ReplayPlayback.current();
          return r.seeksDone() > seeks && !r.isReconfiguring() && mc.level != null;
        },
        20 * 30);
    context.waitTicks(2);
    check(
        context.computeOnClient(RecordingGameTest::studioOpen),
        "the editor did not come back after a backwards seek");
    var cameraAfter = context.computeOnClient(mc -> mc.player.position());
    check(
        cameraAfter.distanceTo(cameraBefore) < 0.5,
        "backwards seek moved the free camera: " + cameraBefore + " -> " + cameraAfter);
    long now = ReplayPlayback.current().clock().timeMs();
    // Seeks never go before the first play packet (the world starts there).
    long expected = Math.max(ReplayPlayback.current().script().startMs(), duration / 4);
    check(
        Math.abs(now - expected) < Math.max(250, duration / 20),
        "ruler click seeked to " + now + ", expected about " + expected);
    var saved =
        context.computeOnClient(
            mc -> {
              try {
                return ReplayEditor.store().load(ReplayEditor.project().id);
              } catch (java.io.IOException e) {
                throw new AssertionError(e);
              }
            });
    check(
        saved.cameraKeyframes.size() == 3 && saved.cameraKeyframes.get(1).t == moved,
        "project not saved after the timeline edit");
    checkSettingKeyframeEdits(context, duration);
    context.runOnClient(mc -> mc.setScreen(null));
    context.waitTicks(1);
    LOGGER.info(
        "checkTimeline OK: keyframe dragged {} -> {}, ruler seek to {}", middle, moved, now);
  }

  /**
   * A setting keyframe (brightness) shows on the World lane, moves with a real drag and goes away
   * when Delete is pressed with it selected.
   */
  private void checkSettingKeyframeEdits(ClientGameTestContext context, long duration) {
    long key = duration * 3 / 4;
    context.runOnClient(
        mc -> {
          ReplayEditor.settings().put("minecraft:gamma", PropertyTracks.Kind.NUMBER, key, 0.5);
          ReplayEditor.settingsChanged();
        });
    context.waitTicks(3);
    double[] at = context.computeOnClient(mc -> studio(mc).worldKeyPoint(key));
    check(at != null, "setting keyframe not on the World lane");
    context.getInput().setCursorPos(at[0], at[1]);
    context.waitTicks(1);
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(1);
    for (int i = 0; i < 6; i++) {
      context.getInput().moveCursor(-5, 0);
      context.waitTicks(1);
    }
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(2);
    List<Long> times =
        context.computeOnClient(
            mc ->
                ReplayEditor.settings().keyframes("minecraft:gamma").stream()
                    .map(PropertyTracks.Keyframe::timeMs)
                    .toList());
    check(
        times.size() == 1 && times.get(0) < key - 50,
        "setting keyframe was not dragged left: " + key + " -> " + times);
    context.getInput().pressKey(InputConstants.KEY_DELETE);
    context.waitTicks(1);
    check(
        context.computeOnClient(mc -> ReplayEditor.settings().keyframes("minecraft:gamma").isEmpty()),
        "Delete did not remove the selected setting keyframe");
    LOGGER.info("checkSettingKeyframeEdits OK: dragged {} -> {}, then deleted", key, times.get(0));
  }

  /**
   * Clips on the Video lane with real input: S splits at the playhead, a click selects a clip and
   * Delete removes it, Ctrl+Z brings it back; then the studio's own checks (trim, reorder, music,
   * zoom, keys, flying, titles, transitions).
   */
  private void checkClips(ClientGameTestContext context) {
    long duration = ReplayPlayback.current().script().durationMs();
    long middle = duration / 2;
    context.runOnClient(mc -> ReplayPlayback.current().setPaused(true));
    context.getInput().pressKey(InputConstants.KEY_Y);
    context.waitTicks(3);
    check(context.computeOnClient(RecordingGameTest::studioOpen), "Y did not open the editor for clips");
    check(ReplayEditor.sequence().isEmpty(), "clips before any edit: " + ReplayEditor.sequence());
    int seeks = ReplayPlayback.current().seeksDone();
    context.runOnClient(mc -> ReplayEditor.seekVideo(middle));
    waitSeek(context, seeks);
    context.waitTicks(10);
    // S is a movement key: it leaves the clips alone.
    context.getInput().pressKey(InputConstants.KEY_S);
    context.waitTicks(1);
    check(ReplayEditor.sequence().isEmpty(), "S, a movement key, split the replay");
    context.getInput().pressKey(InputConstants.KEY_C);
    context.waitTicks(1);
    Sequence split = ReplayEditor.sequence();
    check(split.size() == 2, "C did not split the replay in two: " + split);
    long cut = split.clip(0).outMs();
    check(
        Math.abs(cut - Math.max(middle, ReplayPlayback.current().script().startMs())) < 250,
        "split at " + cut + ", expected about " + middle);

    context.runOnClient(mc -> clearOneConfigNotifications());
    context.waitTicks(2);
    // Click the first clip and delete it; undo brings it back.
    double[] first = context.computeOnClient(mc -> studio(mc).clipPoint(0, 0.5));
    check(first != null, "first clip not on the timeline");
    context.getInput().setCursorPos(first[0], first[1]);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    // The click may seek back into the first clip, which rebuilds the world; the editor stays.
    context.waitTicks(2);
    context.waitFor(
        mc -> !ReplayPlayback.current().isReconfiguring() && mc.level != null && studioOpen(mc),
        20 * 30);
    int picked = context.computeOnClient(mc -> studio(mc).selectedClip());
    check(picked == 0, "click did not select the first clip: " + picked);
    context.getInput().pressKey(InputConstants.KEY_DELETE);
    context.waitTicks(1);
    check(
        ReplayEditor.sequence().size() == 1 && ReplayEditor.sequence().clip(0).inMs() == cut,
        "Delete did not remove the first clip: " + ReplayEditor.sequence());
    context.getInput().holdControl();
    context.getInput().pressKey(InputConstants.KEY_Z);
    context.getInput().releaseControl();
    context.waitTicks(1);
    check(ReplayEditor.sequence().equals(split), "Ctrl+Z did not restore the clip");
    var saved =
        context.computeOnClient(
            mc -> {
              try {
                return ReplayEditor.store().load(ReplayEditor.project().id);
              } catch (java.io.IOException e) {
                throw new AssertionError(e);
              }
            });
    check(saved.sequence().equals(split), "clips not saved: " + saved.sequence());
    // A slow-motion clip plays slower in the preview and is longer in the video (ADR 0029).
    long before = context.computeOnClient(mc -> ReplayEditor.sequence().durationMs());
    context.runOnClient(
        mc -> {
          int at = ReplayEditor.sequence().clipOfReplay(ReplayPlayback.current().replayTimeMs());
          ReplayEditor.setClipSpeed(
              Math.max(0, at), io.github.thexykril.reizo.core.timeline.SpeedCurve.constant(0.5), true);
        });
    context.waitTicks(2);
    long slowed = context.computeOnClient(mc -> ReplayEditor.sequence().durationMs());
    check(slowed > before, "a half-speed clip did not make the video longer: " + before + " -> " + slowed);
    double ratio =
        context.computeOnClient(
            mc -> ReplayPlayback.current().clock().speed() / ReplayPlayback.current().userSpeed());
    check(Math.abs(ratio - 0.5) < 0.01, "the preview does not play the clip at half speed: " + ratio);
    context.runOnClient(mc -> ReplayEditor.undo());
    context.waitTicks(2);
    check(
        context.computeOnClient(mc -> ReplayEditor.sequence().equals(split)),
        "undo did not restore the clip speed");
    // Speed keyframes (ADR 0043) are one curve that every clip plays; a keyframe on the Speed
    // lane is selected by a click and removed with Delete.
    long keyAt = cut + 200;
    context.runOnClient(
        mc ->
            ReplayEditor.setSpeed(
                io.github.thexykril.reizo.core.timeline.SpeedCurve.of(
                    java.util.List.of(
                        new io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(cut - 2000, 1),
                        new io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(keyAt, 0.25))),
                true));
    context.waitTicks(2);
    check(
        context.computeOnClient(
            mc ->
                ReplayEditor.sequence().size() == 2
                    && ReplayEditor.sequence().clip(0).speed().equals(ReplayEditor.speed())
                    && ReplayEditor.sequence().clip(1).speed().equals(ReplayEditor.speed())
                    && ReplayEditor.speed().points().size() == 2),
        "speed keyframes are not shared by both clips: " + ReplayEditor.sequence());
    context.takeScreenshot("reizo-speed-lane");
    double[] speedKey = context.computeOnClient(mc -> studio(mc).speedKeyPoint(keyAt));
    check(speedKey != null, "the speed keyframe is not on the Speed lane");
    context.getInput().setCursorPos(speedKey[0], speedKey[1]);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(2);
    context.waitFor(
        mc -> !ReplayPlayback.current().isReconfiguring() && mc.level != null && studioOpen(mc),
        20 * 30);
    check(
        context.computeOnClient(mc -> studio(mc).selectedSpeedKey()) == keyAt,
        "a click did not select the speed keyframe");
    context.getInput().pressKey(InputConstants.KEY_DELETE);
    context.waitTicks(1);
    check(
        context.computeOnClient(
            mc -> ReplayEditor.speed().points().stream().noneMatch(pt -> pt.replayMs() == keyAt)),
        "Delete did not remove the speed keyframe: " + ReplayEditor.speed());
    context.runOnClient(
        mc -> ReplayEditor.setSpeed(io.github.thexykril.reizo.core.timeline.SpeedCurve.NORMAL, true));
    // Playing across the cut between two clips that follow on does not seek: a seek a few ms back
    // rebuilt the world, so the picture jumped and then raced to catch up.
    int seeksBeforeCut = ReplayPlayback.current().seeksDone();
    context.runOnClient(mc -> ReplayEditor.seekVideo(Math.max(0, cut - 700)));
    waitSeek(context, seeksBeforeCut);
    int seeksAtPlay = ReplayPlayback.current().seeksDone();
    context.runOnClient(mc -> ReplayPlayback.current().setPaused(false));
    context.waitFor(mc -> ReplayPlayback.current().replayTimeMs() > cut + 400, 20 * 30);
    context.runOnClient(mc -> ReplayPlayback.current().setPaused(true));
    check(
        ReplayPlayback.current().seeksDone() == seeksAtPlay,
        "playing across the cut between clips seeked "
            + (ReplayPlayback.current().seeksDone() - seeksAtPlay)
            + " times");
    context.takeScreenshot("reizo-compose-timeline");
    composeKeyframeDrag(context);
    composeClipEdits(context);
    composeMusic(context);
    composeZoomAndViews(context);
    composeCameraTrack(context);
    composeLiveDirecting(context);
    composeShakeFreezeCaptions(context);
    composeKeysAndMenu(context);
    composeEveryPropertiesGroup(context);
    composeFly(context);
    composeNavigationKeys(context);
    composeStudio(context);
    composeUiScale(context);
    composeWindowSizes(context);
    context.runOnClient(
        mc -> {
          ReplayEditor.clearClips();
          mc.setScreen(null);
        });
    replayBarSizes(context);
    context.waitTicks(1);
    LOGGER.info("checkClips OK: split at {}", cut);
  }

  /** Window sizes the layout is checked at: 1080p and a large HiDPI-class window. */
  private static final int[][] WINDOW_SIZES = {{1920, 1080}, {2420, 1512}};

  /**
   * At full-size windows the editor is sized by OneConfig's scale (not drawn at twice its size),
   * the viewer stays the biggest thing on screen, and the floating transport fits the picture.
   */
  private static void composeWindowSizes(ClientGameTestContext context) {
    for (int[] size : WINDOW_SIZES) {
      context.getInput().resizeWindow(size[0], size[1]);
      context.waitTicks(8);
      double[] r = context.computeOnClient(mc -> studio(mc).layoutReport());
      double expectedDp =
          context.computeOnClient(
              mc -> mc.getWindow().getScreenWidth() / (double) io.github.thexykril.reizo.fabric.ui.UiScale.density());
      String at = size[0] + "x" + size[1];
      check(
          Math.abs(r[2] - expectedDp) < 2 && r[2] > 1300 && r[2] < 1700,
          "at " + at + " the editor is " + r[2] + " dp wide, OneConfig's scale asks for " + expectedDp);
      check(r[0] >= 0.3, "at " + at + " the viewer takes only " + r[0] + " of the window");
      check(r[1] <= 0, "at " + at + " the transport overflows the picture by " + r[1] + " px");
      context.takeScreenshot("reizo-editor-" + at);
      if (size == WINDOW_SIZES[0]) composePanelStates(context);
      LOGGER.info("composeWindowSizes {}: viewer {}, {} dp wide", at, r[0], r[2]);
    }
    context.getInput().resizeWindow(320, 240);
    context.waitTicks(4);
  }

  /**
   * The inspector with nothing, a shot, a title and a clip selected, for a person to look at: each
   * state must keep the editor open.
   */
  private static void composePanelStates(ClientGameTestContext context) {
    // Something of each kind to select, put back as it was afterwards.
    var before =
        context.computeOnClient(
            mc ->
                new Object[] {
                  ReplayEditor.shots(),
                  ReplayEditor.titles(),
                  ReplayEditor.sequence(),
                  ReplayEditor.isPathPlaying(),
                  io.github.thexykril.reizo.fabric.playback.ReplayCamera.mode()
                });
    context.runOnClient(
        mc -> {
          long length = ReplayPlayback.current().script().durationMs();
          if (ReplayEditor.sequence().size() < 2) ReplayEditor.editClips(q -> q.split(length / 2));
          if (ReplayEditor.titles().isEmpty()) {
            studio(mc).addTitle(io.github.thexykril.reizo.core.timeline.Title.Preset.TITLE, 200);
          }
          if (ReplayEditor.shots().shots().isEmpty()) {
            io.github.thexykril.reizo.fabric.ui.PlayerActions.addShotAt(
                mc,
                length / 4,
                length,
                io.github.thexykril.reizo.fabric.playback.ReplayCamera.find(mc, null),
                io.github.thexykril.reizo.core.camera.CameraShot.Kind.FOLLOW);
          }
        });
    context.waitTicks(2);
    int shots = context.computeOnClient(mc -> ReplayEditor.shots().shots().size());
    int titles = context.computeOnClient(mc -> ReplayEditor.titles().size());
    int clips = context.computeOnClient(mc -> ReplayEditor.sequence().size());
    String[] names = {"none", "shot", "title", "clip"};
    int[][] picks = {
      {-1, -1, -1}, {-1, -1, shots > 0 ? 0 : -1}, {-1, titles > 0 ? 0 : -1, -1}, {clips > 1 ? 1 : 0, -1, -1}
    };
    for (int i = 0; i < names.length; i++) {
      int[] pick = picks[i];
      context.runOnClient(mc -> studio(mc).selectForTests(pick[0], pick[1], pick[2]));
      context.waitTicks(4);
      check(context.computeOnClient(RecordingGameTest::studioOpen), "selecting " + names[i] + " closed the editor");
      context.takeScreenshot("reizo-panel-" + names[i]);
      if (names[i].equals("title")) composeTitleColorPicker(context);
    }
    context.runOnClient(
        mc -> {
          studio(mc).selectForTests(-1, -1, -1);
          ReplayEditor.setShots((io.github.thexykril.reizo.core.camera.CameraShots) before[0], true);
          @SuppressWarnings("unchecked")
          var oldTitles = (java.util.List<io.github.thexykril.reizo.core.timeline.Title>) before[1];
          ReplayEditor.setTitles(oldTitles, true);
          var oldClips = (io.github.thexykril.reizo.core.timeline.Sequence) before[2];
          ReplayEditor.editClips(q -> oldClips);
          // A new shot turns the preview on and points the camera; the checks after expect neither.
          ReplayEditor.setPathPlaying((Boolean) before[3]);
          io.github.thexykril.reizo.fabric.playback.ReplayCamera.set(
              mc, (io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode) before[4]);
        });
    context.waitTicks(2);
  }

  /**
   * The title's colour swatch opens OneConfig's colour picker, and a colour with its own opacity
   * (not one of the quick picks) is kept and shown.
   */
  private static void composeTitleColorPicker(ClientGameTestContext context) {
    context.runOnClient(
        mc -> {
          var items = new java.util.ArrayList<>(ReplayEditor.titles());
          items.set(0, items.get(0).withColor(0xC0FF7A1A));
          ReplayEditor.setTitles(items, true);
          studio(mc).selectForTests(-1, 0, -1);
        });
    context.waitTicks(4);
    double[] p = context.computeOnClient(mc -> studio(mc).colorSwatchPoint());
    check(p != null, "the title colour swatch is not shown");
    context.getInput().setCursorPos(p[0], p[1]);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(6);
    check(context.computeOnClient(RecordingGameTest::studioOpen), "the colour picker closed the editor");
    check(
        context.computeOnClient(mc -> ReplayEditor.titles().get(0).color()) == 0xC0FF7A1A,
        "a custom title colour was not kept");
    context.takeScreenshot("reizo-panel-color-picker");
    // Click away (over the viewer) to close the picker.
    context.getInput().setCursorPos(40, 300);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(4);
    check(context.computeOnClient(RecordingGameTest::studioOpen), "closing the colour picker closed the editor");
  }

  /** The replay bar scales with OneConfig's scale like the editor's transport, at each size. */
  private static void replayBarSizes(ClientGameTestContext context) {
    int last = 0;
    for (int[] size : WINDOW_SIZES) {
      context.getInput().resizeWindow(size[0], size[1]);
      context.waitTicks(6);
      int unit = context.computeOnClient(mc -> io.github.thexykril.reizo.fabric.ui.ReplayHud.unitPixels());
      String at = size[0] + "x" + size[1];
      check(unit >= 2 && unit >= last, "at " + at + " the replay bar draws " + unit + " px per unit");
      last = unit;
      context.takeScreenshot("reizo-replay-bar-" + at);
    }
    context.getInput().resizeWindow(320, 240);
    context.waitTicks(4);
  }

  /**
   * The studio follows OneConfig's UI scale: at 75%, 100% and 150% the timeline is drawn smaller or
   * larger, and the screens stay usable.
   */
  private static void composeUiScale(ClientGameTestContext context) {
    float[] scales = {0.75f, 1f, 1.5f};
    double[] drawn = new double[scales.length];
    double[] fullHd = new double[scales.length];
    for (int i = 0; i < scales.length; i++) {
      float s = scales[i];
      context.runOnClient(mc -> io.github.thexykril.reizo.fabric.ui.UiScale.setOverride(s));
      context.waitTicks(4);
      drawn[i] = context.computeOnClient(mc -> studio(mc).uiDensity());
      // What a 1080p window gets: the tests' own window is too small to show the steps.
      fullHd[i] = context.computeOnClient(mc -> (double) io.github.thexykril.reizo.fabric.ui.UiScale.factor(1920, 1080));
      // Window pixels per dp: OneConfig's factor on top of the window's own density (2 on a
      // HiDPI window whose framebuffer matches its size).
      double expected = context.computeOnClient(mc -> (double) io.github.thexykril.reizo.fabric.ui.UiScale.density());
      check(
          Math.abs(drawn[i] - expected) < 0.01,
          "the editor draws at " + drawn[i] + ", OneConfig's scale asks for " + expected);
      context.takeScreenshot("reizo-compose-scale-" + Math.round(s * 100));
    }
    context.runOnClient(mc -> io.github.thexykril.reizo.fabric.ui.UiScale.setOverride(0f));
    context.waitTicks(2);
    check(
        fullHd[0] < fullHd[1] && fullHd[1] < fullHd[2],
        "the UI scale setting does not change the size: " + java.util.Arrays.toString(fullHd));
    LOGGER.info(
        "composeUiScale OK: drawn {}, at 1080p {}",
        java.util.Arrays.toString(drawn),
        java.util.Arrays.toString(fullHd));
  }


  private static void waitSeek(ClientGameTestContext context, int seeksBefore) {
    context.waitFor(
        mc -> {
          ReplayServer r = ReplayPlayback.current();
          return r.seeksDone() > seeksBefore && !r.isReconfiguring() && mc.level != null;
        },
        20 * 30);
    context.waitTicks(2);
  }

  /** Holds the left button at (x, y) in GUI pixels and moves it {@code dx} in steps. */
  private static void dragMouse(ClientGameTestContext context, double scale, int x, int y, int dx) {
    context.getInput().setCursorPos((x + 0.5) * scale, (y + 0.5) * scale);
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(1);
    for (int i = 1; i <= 4; i++) {
      context.getInput().moveCursor(dx * scale / 4, 0);
      context.waitTicks(1);
    }
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(2);
  }

  /**
   * Roll and FOV keys on the free camera, stored in a new keyframe, and the camera path drawn in
   * the world (screenshot only: gizmos have no state to assert on).
   */
  private void checkFreeCamera(ClientGameTestContext context) {
    check(ReplayCamera.mode() == ReplayCamera.Mode.FREE, "camera not free: " + ReplayCamera.mode());
    context.getInput().holdKeyFor(InputConstants.KEY_I, 5);
    context.waitTicks(1);
    float roll = ReplayEditor.freeRoll();
    check(roll >= 8 && roll <= 12, "holding I did not roll right: " + roll);
    check(
        ReplayEditor.rollNow() == roll,
        "roll not applied to the camera: " + ReplayEditor.rollNow());
    float setting = context.computeOnClient(mc -> mc.options.fov().get().floatValue());
    context.getInput().holdKeyFor(InputConstants.KEY_MINUS, 10);
    context.waitTicks(1);
    float fov = ReplayEditor.fovNow();
    check(fov < setting - 7 && fov > setting - 13, "holding - did not zoom in: " + fov);
    CameraKeyframe k =
        context.computeOnClient(
            mc -> {
              ReplayEditor.path().clear();
              return ReplayEditor.addKeyframe(mc);
            });
    check(
        k != null && k.roll() == roll && k.fov() == fov,
        "keyframe did not store roll and FOV: " + k);
    context.getInput().pressKey(InputConstants.KEY_0);
    context.waitTicks(1);
    check(
        ReplayEditor.freeRoll() == 0 && Float.isNaN(ReplayEditor.fovNow()),
        "0 did not reset the camera");

    // A path in front of the camera, curving through three keyframes, for the screenshot.
    long duration = ReplayPlayback.current().script().durationMs();
    context.runOnClient(
        mc -> {
          ReplayEditor.path().clear();
          var eye = mc.player.getEyePosition();
          var look = mc.player.getLookAngle();
          var flat = look.multiply(1, 0, 1).normalize();
          var side = new net.minecraft.world.phys.Vec3(-flat.z, 0, flat.x);
          for (int i = 0; i < 3; i++) {
            var p =
                eye.add(look.scale(5 + i)).add(side.scale((i - 1) * 2)).add(0, (i - 1) * 0.5, 0);
            ReplayEditor.putKeyframe(
                new CameraKeyframe(
                    duration * i / 2, p.x, p.y, p.z, mc.player.getYRot() + 30 * (i - 1), 0, 0, 70));
          }
        });
    check(PathVisualizer.isVisible(), "path display off by default");
    context.waitTicks(3);
    context.takeScreenshot("reizo-path-display");
    context.getInput().pressKey(InputConstants.KEY_G);
    context.waitTicks(1);
    check(!PathVisualizer.isVisible(), "G did not hide the path");
    context.getInput().pressKey(InputConstants.KEY_G);
    LOGGER.info("checkFreeCamera OK: roll {} and FOV {} stored in {}", roll, fov, k);
  }

  private static List<Long> keyframeTimes() {
    return ReplayEditor.path().keyframes().stream().map(CameraKeyframe::timeMs).toList();
  }

  /**
   * Exports the running replay with FFmpeg at 20 fps, frame by frame, and checks the video has
   * exactly one frame per planned frame. Skipped (with a log line) when FFmpeg is not installed.
   */
  private void exportVideo(ClientGameTestContext context) {
    if (io.github.thexykril.reizo.core.export.FfmpegCommand.locate(null, System.getenv("PATH"))
        .isEmpty()) {
      LOGGER.warn("exportVideo SKIPPED: ffmpeg not on PATH");
      return;
    }
    // The replay may be a walk, whose recorded footsteps would fill the silences the sound checks
    // below measure; they are muted for the export.
    double playersVolume =
        context.computeOnClient(
            mc ->
                mc.options
                    .getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.PLAYERS)
                    .get());
    context.runOnClient(
        mc ->
            mc.options
                .getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.PLAYERS)
                .set(0.0));
    // The pause menu's "Export video" opens the settings, which list what this FFmpeg can encode.
    context.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
    context.waitTicks(2);
    context.runOnClient(mc -> pressButton(mc, "reizo.menu.export"));
    context.waitTicks(2);
    var offered =
        context.computeOnClient(
            mc ->
                mc.screen instanceof ExportSettingsView e
                    ? e.offeredFormats()
                    : List.<ExportFormat>of());
    check(
        offered.contains(ExportFormat.H264) && offered.contains(ExportFormat.VP9),
        "export settings did not offer H.264 and VP9: " + offered);
    // The format box shows the replay live (ADR 0041).
    int previewBefore = io.github.thexykril.reizo.fabric.playback.ExportPreview.version();
    context.waitFor(
        mc ->
            io.github.thexykril.reizo.fabric.playback.ExportPreview.version() > previewBefore
                && io.github.thexykril.reizo.fabric.playback.ExportPreview.picture() != null,
        20 * 10);
    context.waitTicks(4);
    context.takeScreenshot("reizo-export-settings");
    context.runOnClient(mc -> mc.setScreen(null));
    context.waitTicks(1);

    java.util.concurrent.atomic.AtomicReference<ExportSession> result =
        new java.util.concurrent.atomic.AtomicReference<>();
    long duration = ReplayPlayback.current().script().durationMs();
    context.runOnClient(
        mc -> {
          var render = ReplayEditor.project().render;
          render.fps = 20;
          render.width = 0; // keep the window size; no scaling on slow CI machines
          render.height = 0;
          render.crf = 30;
          render.codec = "libx264";
          render.output = "gametest-export.mp4";
          render.soundVolume = 50; // the export's own level, on top of the game's
          check(ExportControls.exportCurrent(mc, result::set), "export did not start");
        });
    // A sound in the middle of the export ends up in its sound track.
    context.waitFor(
        mc -> ExportSession.current() != null && ExportSession.current().framesCaptured() > 20,
        20 * 120);
    context.runOnClient(
        mc ->
            mc.getSoundManager()
                .play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK,
                        1f
                        //? if >=26.4 {
                        /*, 1f
                        *///?}
                        )));
    // A looping sound that moves past the camera and is stopped after a second is followed.
    context.waitFor(
        mc -> ExportSession.current() != null && ExportSession.current().framesCaptured() > 40,
        20 * 120);
    PassingLoop passing = context.computeOnClient(PassingLoop::new);
    context.runOnClient(mc -> mc.getSoundManager().play(passing));
    // Without an audio device (CI) the sound engine never ticks the sound, so the test does; then
    // the game stops it, as an entity's sound is stopped when it leaves.
    for (int i = 0; i < 20; i++) {
      context.runOnClient(mc -> passing.tick());
      context.waitTicks(1);
    }
    context.runOnClient(mc -> mc.getSoundManager().stop(passing));
    context.waitFor(mc -> result.get() != null, 20 * 240);
    closeRenderScreen(context);
    ExportSession s = result.get();
    context.runOnClient(
        mc ->
            mc.options
                .getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.PLAYERS)
                .set(playersVolume));
    check(s.state() == ExportSession.State.DONE, "export ended " + s.state() + ": " + s.error());
    check(s.soundsCaptured() >= 2, "sounds captured during the export: " + s.soundsCaptured());
    var loop =
        s.soundCues().stream()
            .filter(io.github.thexykril.reizo.core.audio.SoundCue::loop)
            .findFirst()
            .orElse(null);
    check(loop != null, "the looping sound was not followed: " + s.soundCues());
    // Find the click by name: a recorded sound can be captured before it.
    var clickCue =
        s.soundCues().stream()
            .filter(c -> !c.positional() && c.clip().contains("click"))
            .findFirst()
            .orElse(null);
    check(clickCue != null, "the button click was not captured: " + s.soundCues());
    float click = clickCue.gain();
    check(click > 0 && click <= 0.5f + 1e-4f, "sound at 50% exported with gain " + click);
    check(
        loop.endMs() - loop.timeMs() > 700 && loop.endMs() - loop.timeMs() < 1500,
        "looping sound from " + loop.timeMs() + " to " + loop.endMs() + " ms");
    check(
        loop.path().size() >= 10
            && Math.abs(loop.path().get(loop.path().size() - 1).x() - loop.x()) > 2,
        "looping sound path: " + loop.path().size() + " points");
    LOGGER.info(
        "exportVideo: loop {} to {} ms, {} path points",
        loop.timeMs(),
        loop.endMs(),
        loop.path().size());
    String streams =
        run(
            "ffprobe",
            "-v",
            "error",
            "-show_entries",
            "stream=codec_name",
            "-of",
            "csv=p=0",
            s.output().toString());
    check(streams.strip().equals("h264\naac"), "export streams: " + streams.strip());
    String volume =
        run(
            "ffmpeg",
            "-hide_banner",
            "-i",
            s.output().toString(),
            "-map",
            "0:a",
            "-af",
            "volumedetect",
            "-f",
            "null",
            "-");
    var max = java.util.regex.Pattern.compile("max_volume: (-?[0-9.]+) dB").matcher(volume);
    check(
        max.find() && Double.parseDouble(max.group(1)) > -40, "export sound is silent: " + volume);
    // In sync: the sound starts within one frame (50 ms at 20 fps) of the frame it played on.
    String silence =
        run(
            "ffmpeg",
            "-hide_banner",
            "-i",
            s.output().toString(),
            "-map",
            "0:a",
            "-af",
            "silencedetect=n=-60dB:d=0.01",
            "-f",
            "null",
            "-");
    var end = java.util.regex.Pattern.compile("silence_end: ([0-9.]+)").matcher(silence);
    check(end.find(), "no sound onset found: " + silence);
    double onsetMs = Double.parseDouble(end.group(1)) * 1000;
    check(
        Math.abs(onsetMs - s.firstSoundMs()) <= 50,
        "sound at " + onsetMs + " ms, expected " + s.firstSoundMs() + " ms; cues " + s.soundCues());
    // The click (0.28 s, half of it silent) starts again about every 0.28 s while the loop plays.
    double from = loop.timeMs() / 1000 - 0.03;
    double to = loop.endMs() / 1000;
    var onsets = java.util.regex.Pattern.compile("silence_end: ([0-9.]+)").matcher(silence);
    int repeats = 0;
    while (onsets.find()) {
      double t = Double.parseDouble(onsets.group(1));
      if (t >= from && t < to) {
        repeats++;
      }
    }
    check(repeats >= 3, "the loop started " + repeats + " times in its second: " + silence);
    check(
        !java.nio.file.Files.exists(s.output().resolveSibling("gametest-export.video.mp4")),
        "temporary video left behind");
    int expected =
        new io.github.thexykril.reizo.core.export.ExportPlan(0, duration, 20).frameCount();
    check(s.framesCaptured() == expected, "captured " + s.framesCaptured() + " of " + expected);
    String frames =
        run(
            "ffprobe",
            "-v",
            "error",
            "-count_frames",
            "-select_streams",
            "v:0",
            "-show_entries",
            "stream=nb_read_frames",
            "-of",
            "csv=p=0",
            s.output().toString());
    check(
        frames.strip().equals(Integer.toString(expected)),
        "video has " + frames.strip() + " frames, expected " + expected);
    LOGGER.info("exportVideo OK: {} frames in {}", expected, s.output());
    exportRegionVp9(context, duration);
    exportVertical(context, duration);
    exportClips(context, duration);
    exportTransitions(context, duration);
  }

  /** A second export: VP9 in WebM, only the middle half (the timeline's In/Out), at 10 fps. */
  private void exportRegionVp9(ClientGameTestContext context, long duration) {
    long in = duration / 4;
    long out = duration * 3 / 4;
    java.util.concurrent.atomic.AtomicReference<ExportSession> result =
        new java.util.concurrent.atomic.AtomicReference<>();
    context.runOnClient(
        mc -> {
          ReplayEditor.setRegion(true, in);
          ReplayEditor.setRegion(false, out);
          var render = ReplayEditor.project().render;
          render.fps = 10;
          render.codec = "libvpx-vp9";
          render.crf = 40;
          render.output = "gametest-region.mp4"; // the extension follows the format
          // Larger than the 320x240 window: the game renders at this size for the export.
          render.width = 640;
          render.height = 360;
          // Motion blur: four renders averaged per frame; still one frame each in the file.
          render.motionBlur = 4;
          check(ExportControls.exportCurrent(mc, result::set), "VP9 export did not start");
        });
    context.waitFor(mc -> result.get() != null, 20 * 240);
    closeRenderScreen(context);
    ExportSession s = result.get();
    check(
        s.state() == ExportSession.State.DONE, "VP9 export ended " + s.state() + ": " + s.error());
    check(
        s.output().getFileName().toString().equals("gametest-region.webm"),
        "VP9 export file: " + s.output());
    int expected = new io.github.thexykril.reizo.core.export.ExportPlan(in, out, 10).frameCount();
    String probe =
        run(
            "ffprobe",
            "-v",
            "error",
            "-count_frames",
            "-select_streams",
            "v:0",
            "-show_entries",
            "stream=codec_name,width,height,nb_read_frames",
            "-of",
            "csv=p=0",
            s.output().toString());
    check(
        probe.strip().startsWith("vp9,640,360," + expected),
        "VP9 export probe: " + probe.strip() + ", expected vp9,640,360," + expected);
    // Rendered, not blank: the mean brightness of the middle frame (scaled to one gray pixel).
    byte[] mean =
        runBytes(
            "ffmpeg",
            "-v",
            "error",
            "-i",
            s.output().toString(),
            "-vf",
            "select=eq(n\\," + expected / 2 + "),scale=1:1",
            "-frames:v",
            "1",
            "-f",
            "rawvideo",
            "-pix_fmt",
            "gray",
            "-");
    check(
        mean.length == 1 && (mean[0] & 0xFF) > 20,
        "export frame is blank: " + java.util.Arrays.toString(mean));
    var size =
        context.computeOnClient(
            mc ->
                mc.getMainRenderTarget().width
                    + "x"
                    + mc.getMainRenderTarget().height
                    + " window "
                    + mc.getWindow().getWidth()
                    + "x"
                    + mc.getWindow().getHeight());
    check(size.startsWith("320x240"), "render size not restored after export: " + size);
    context.runOnClient(
        mc -> {
          ReplayEditor.setRegion(true, -1);
          ReplayEditor.setRegion(false, -1);
          ReplayEditor.project().render.motionBlur = 1;
        });
    LOGGER.info("exportRegionVp9 OK: {} frames of {}..{} ms in {}", expected, in, out, s.output());
  }

  /**
   * A portrait (9:16) export (ADR 0036): the file is portrait, the GUI is about a phone wide, and
   * the bottom HUD is lifted above the band phone apps cover.
   */
  private void exportVertical(ClientGameTestContext context, long duration) {
    long in = duration / 3;
    long out = in + 1000;
    var result = new java.util.concurrent.atomic.AtomicReference<ExportSession>();
    int[] seen = {0, 0};
    int[] before =
        context.computeOnClient(
            mc -> new int[] {ReplayEditor.project().render.width, ReplayEditor.project().render.height});
    context.runOnClient(
        mc -> {
          ReplayEditor.setRegion(true, in);
          ReplayEditor.setRegion(false, out);
          var render = ReplayEditor.project().render;
          render.fps = 10;
          render.codec = "libx264";
          render.output = "gametest-vertical.mp4";
          render.width = 360;
          render.height = 640;
          render.phoneSafeArea = true;
          check(ExportControls.exportCurrent(mc, result::set), "vertical export did not start");
        });
    context.waitFor(
        mc -> {
          if (ExportSession.isExporting() && ExportSession.renderOverride() != null) {
            seen[0] = Math.max(seen[0], ExportSession.hudLift(mc.getWindow().getGuiScaledHeight()));
            seen[1] = mc.getWindow().getGuiScaledWidth();
          }
          return result.get() != null;
        },
        20 * 240);
    closeRenderScreen(context);
    ExportSession s = result.get();
    check(s.state() == ExportSession.State.DONE, "vertical export ended " + s.state() + ": " + s.error());
    String probe =
        run("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
            "stream=width,height", "-of", "csv=p=0", s.output().toString());
    check(probe.strip().equals("360,640"), "vertical export size: " + probe.strip());
    check(seen[1] == 360 && seen[0] > 0, "vertical GUI width " + seen[1] + ", HUD lift " + seen[0]);
    context.runOnClient(
        mc -> {
          ReplayEditor.setRegion(true, -1);
          ReplayEditor.setRegion(false, -1);
          ReplayEditor.project().render.width = before[0];
          ReplayEditor.project().render.height = before[1];
        });
    LOGGER.info("exportVertical OK: GUI {} wide, HUD lifted {}", seen[1], seen[0]);
  }

  /**
   * Exports two clips in reverse replay order: one file, as many frames as both clips, in clip
   * order, with no part files left behind.
   */
  private void exportClips(ClientGameTestContext context, long duration) {
    Sequence clips =
        Sequence.of(
            List.of(
                new Sequence.Clip(duration / 2, duration * 3 / 4),
                // Slow motion: half speed, twice the frames (ADR 0029).
                new Sequence.Clip(
                    duration / 8,
                    duration / 4,
                    null,
                    io.github.thexykril.reizo.core.timeline.SpeedCurve.constant(0.5))));
    java.util.concurrent.atomic.AtomicReference<ExportSession> result =
        new java.util.concurrent.atomic.AtomicReference<>();
    context.runOnClient(
        mc -> {
          ReplayEditor.editClips(s -> clips);
          // Speed keyframes are shared by every clip (ADR 0043): the same speeds as one curve.
          ReplayEditor.setSpeed(clips.sharedSpeed(), true);
          var render = ReplayEditor.project().render;
          render.fps = 10;
          render.codec = "libx264";
          render.crf = 35;
          render.output = "gametest-clips.mp4";
          check(ExportControls.exportCurrent(mc, result::set), "clip export did not start");
        });
    context.waitFor(mc -> result.get() != null, 20 * 240);
    closeRenderScreen(context);
    context.waitTicks(2);
    ExportSession s = result.get();
    check(
        s.state() == ExportSession.State.DONE, "clip export ended " + s.state() + ": " + s.error());
    Path output = ExportControls.exportsDir().resolve("gametest-clips.mp4");
    int expected = 0;
    for (Sequence.Clip c : clips.withSpeed(clips.sharedSpeed()).clips()) {
      expected +=
          new io.github.thexykril.reizo.core.export.ExportPlan(
                  c.inMs(), c.outMs(), 10, 1, 0, c.speed())
              .frameCount();
    }
    String frames =
        run(
            "ffprobe",
            "-v",
            "error",
            "-count_frames",
            "-select_streams",
            "v:0",
            "-show_entries",
            "stream=nb_read_frames",
            "-of",
            "csv=p=0",
            output.toString());
    check(
        frames.strip().equals(String.valueOf(expected)),
        "clip export has " + frames.strip() + " frames, expected " + expected);
    try (var files = java.nio.file.Files.list(output.getParent())) {
      List<String> left =
          files
              .map(p -> p.getFileName().toString())
              .filter(n -> n.startsWith("gametest-clips.mp4."))
              .toList();
      check(left.isEmpty(), "clip export left part files: " + left);
    } catch (java.io.IOException e) {
      throw new AssertionError(e);
    }
    context.runOnClient(
        mc -> {
          ReplayEditor.setSpeed(io.github.thexykril.reizo.core.timeline.SpeedCurve.NORMAL, true);
          ReplayEditor.clearClips();
        });
    LOGGER.info("exportClips OK: {} frames from {} in {}", expected, clips, output);
  }

  /**
   * Exports two clips joined by a crossfade, with a title over them (ADR 0022): the blend is mixed
   * by FFmpeg, and the video keeps the clips' total length.
   */
  private void exportTransitions(ClientGameTestContext context, long duration) {
    Sequence clips =
        Sequence.of(
                List.of(
                    new Sequence.Clip(duration / 8, duration / 4),
                    new Sequence.Clip(duration / 2, duration * 3 / 4)))
            .setTransition(
                1,
                new io.github.thexykril.reizo.core.timeline.Transition(
                    io.github.thexykril.reizo.core.timeline.Transition.Kind.CROSSFADE, 400));
    java.util.concurrent.atomic.AtomicReference<ExportSession> result =
        new java.util.concurrent.atomic.AtomicReference<>();
    context.runOnClient(
        mc -> {
          ReplayEditor.editClips(s -> clips);
          ReplayEditor.setTitles(
              List.of(
                  io.github.thexykril.reizo.core.timeline.Title.Preset.TITLE.make(
                      "Reizo", 0, clips.durationMs())),
              true);
          var render = ReplayEditor.project().render;
          render.fps = 10;
          render.codec = "libx264";
          render.crf = 35;
          render.output = "gametest-transitions.mp4";
          check(ExportControls.exportCurrent(mc, result::set), "transition export did not start");
        });
    context.waitFor(mc -> result.get() != null, 20 * 240);
    closeRenderScreen(context);
    context.waitTicks(2);
    ExportSession s = result.get();
    check(
        s.state() == ExportSession.State.DONE,
        "transition export ended " + s.state() + ": " + s.error());
    Path output = ExportControls.exportsDir().resolve("gametest-transitions.mp4");
    check(java.nio.file.Files.isRegularFile(output), "transition export wrote no file");
    String length =
        run(
            "ffprobe",
            "-v",
            "error",
            "-show_entries",
            "format=duration",
            "-of",
            "csv=p=0",
            output.toString());
    double seconds = Double.parseDouble(length.strip());
    check(
        Math.abs(seconds * 1000 - clips.durationMs()) <= 250,
        "transition export is " + seconds + " s, expected " + clips.durationMs() + " ms");
    context.runOnClient(
        mc -> {
          ReplayEditor.setTitles(List.of(), true);
          ReplayEditor.clearClips();
        });
    LOGGER.info("exportTransitions OK: {} s for {} ms of clips", seconds, clips.durationMs());
  }

  private static byte[] runBytes(String... command) {
    try {
      Process p =
          new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
      byte[] out = p.getInputStream().readAllBytes();
      p.waitFor(60, TimeUnit.SECONDS);
      return out;
    } catch (java.io.IOException e) {
      throw new AssertionError("could not run " + command[0], e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    }
  }

  private static String run(String... command) {
    try {
      Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
      String out =
          new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
      p.waitFor(60, TimeUnit.SECONDS);
      return out;
    } catch (java.io.IOException e) {
      throw new AssertionError("could not run " + command[0], e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    }
  }

  /** Presses the button on the current screen whose label is the given translation key. */
  private static void pressButton(Minecraft mc, String key) {
    var button =
        net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(mc.screen).stream()
            .filter(
                b -> b.getMessage().equals(net.minecraft.network.chat.Component.translatable(key)))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no '" + key + "' button on " + mc.screen));
    ((net.minecraft.client.gui.components.Button) button)
        .onPress(
            new net.minecraft.client.input.KeyEvent(
                InputConstants.KEY_RETURN,
                0,
                0
                //? if >=26.4 {
                /*, false
                *///?}
                ));
  }

  // ---- verification helpers ----

  private static final class Stats {
    int configPackets;
    int playPackets;
    int localPlayerFrames;
    int viewFrames;
    int hudFrames;
    int screenFrames;
    final Map<String, Integer> packetNames = new HashMap<>();
    Pos firstPlayer;
    Pos lastPlayer;

    @Override
    public String toString() {
      return "config="
          + configPackets
          + " play="
          + playPackets
          + " localPlayer="
          + localPlayerFrames
          + " hud="
          + hudFrames
          + " screen="
          + screenFrames
          + " types="
          + packetNames.size();
    }
  }

  private record Pos(double x, double y, double z) {
    double distanceSq(Pos o) {
      double dx = x - o.x;
      double dy = y - o.y;
      double dz = z - o.z;
      return dx * dx + dy * dy + dz * dz;
    }
  }

  /** Decodes every recorded packet with Minecraft's codecs; any leftover byte is a failure. */
  private static Stats verifyArchive(Path archive, RegistryAccess registries) {
    check(Files.isRegularFile(archive), "archive missing: " + archive);
    ProtocolInfo<?> config = ConfigurationProtocols.CLIENTBOUND;
    ProtocolInfo<?> play =
        GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(registries));
    Stats stats = new Stats();
    try (RecordingArchive a = RecordingArchive.open(archive);
        FrameStreamReader reader = a.openStream()) {
      List<Frame> frames = reader.readAll();
      for (Frame frame : frames) {
        FrameType type = frame.type();
        if (type == FrameType.PACKET) {
          ProtocolPhase phase = frame.packetPhase();
          Packet<?> packet = decode(phase == ProtocolPhase.PLAY ? play : config, frame);
          stats.packetNames.merge(packet.getClass().getSimpleName(), 1, Integer::sum);
          if (phase == ProtocolPhase.PLAY) {
            stats.playPackets++;
          } else {
            stats.configPackets++;
          }
        } else if (type == FrameType.LOCAL_PLAYER) {
          LocalPlayerState s = LocalPlayerState.decode(frame.payload());
          Pos p = new Pos(s.x(), s.y(), s.z());
          if (stats.firstPlayer == null) {
            stats.firstPlayer = p;
          }
          stats.lastPlayer = p;
          stats.localPlayerFrames++;
        } else if (type == FrameType.PLAYER_ATTACK) {
          io.github.thexykril.reizo.core.format.PlayerAttackState.decode(frame.payload());
        } else if (type == FrameType.PLAYER_SYSTEM) {
          io.github.thexykril.reizo.core.format.SystemState.decode(frame.payload());
        } else if (type == FrameType.PLAYER_INPUT) {
          io.github.thexykril.reizo.core.format.PlayerInputState.decode(frame.payload());
        } else if (type == FrameType.PLAYER_VIEW) {
          io.github.thexykril.reizo.core.format.PlayerViewState.decode(frame.payload());
          stats.viewFrames++;
        } else if (type == FrameType.PLAYER_HUD) {
          io.github.thexykril.reizo.core.format.PlayerHudState hud =
              io.github.thexykril.reizo.core.format.PlayerHudState.decode(frame.payload());
          check(
              io.github.thexykril.reizo.fabric.capture.HudSampler.decodeItems(hud.items(), registries)
                      .size()
                  == io.github.thexykril.reizo.fabric.capture.HudSampler.ITEM_COUNT,
              "HUD frame without the hotbar and offhand");
          check(
              io.github.thexykril.reizo.fabric.capture.HudSampler.decodeItems(
                          hud.inventory(), registries)
                      .size()
                  == io.github.thexykril.reizo.fabric.capture.HudSampler.INVENTORY_COUNT,
              "HUD frame without the main inventory");
          stats.hudFrames++;
        } else if (type == FrameType.PLAYER_SCREEN) {
          io.github.thexykril.reizo.core.format.PlayerScreenState screen =
              io.github.thexykril.reizo.core.format.PlayerScreenState.decode(frame.payload());
          if (screen.items() != null && screen.open()) {
            io.github.thexykril.reizo.fabric.capture.HudSampler.decodeItems(
                screen.items(), registries);
          }
          stats.screenFrames++;
        }
      }
    } catch (Exception e) {
      throw new AssertionError("Archive verification failed for " + archive, e);
    }
    return stats;
  }

  private static Packet<?> decode(ProtocolInfo<?> protocol, Frame frame) {
    ByteBuf buf = Unpooled.wrappedBuffer(frame.packetBytes());
    try {
      Packet<?> packet = protocol.codec().decode(buf);
      check(
          buf.readableBytes() == 0,
          packet.getClass().getSimpleName() + " left " + buf.readableBytes() + " bytes");
      return packet;
    } finally {
      buf.release();
    }
  }

  /** Waits while letting the client tick; blocking the test thread alone would stall the game. */
  private static Path await(ClientGameTestContext context, RecordingSession session) {
    context.waitFor(mc -> session.result().isDone(), 20 * 60);
    try {
      return session.result().get(1, TimeUnit.SECONDS);
    } catch (Exception e) {
      throw new AssertionError("Recording did not finish", e);
    }
  }

  private static RecordingMetadata metadata(Path archive) {
    try (RecordingArchive a = RecordingArchive.open(archive)) {
      return a.metadata();
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private static void check(boolean condition, String message) {
    if (!condition) {
      throw new AssertionError(message);
    }
  }

  /** A looping click that moves along +X past the camera, 0.4 blocks per tick. */
  private static final class PassingLoop
      extends net.minecraft.client.resources.sounds.AbstractTickableSoundInstance {
    PassingLoop(net.minecraft.client.Minecraft mc) {
      super(
          net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(),
          net.minecraft.sounds.SoundSource.MASTER,
          net.minecraft.util.RandomSource.create(1));
      var at = mc.gameRenderer.getMainCamera().position();
      this.x = at.x - 4;
      this.y = at.y;
      this.z = at.z;
      this.looping = true;
      this.delay = 0;
      this.relative = false;
    }

    @Override
    public void tick() {
      x += 0.4;
    }
  }
}
