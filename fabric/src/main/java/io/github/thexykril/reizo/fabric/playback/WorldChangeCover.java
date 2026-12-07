/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.CameraShot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The loading screen of a world change in a replay (a server switch, a respawn into another
 * dimension, a backwards seek that rebuilds the world). It goes up before the client starts dropping
 * the old world, and stays until the new world is there and so is the player the camera is on, so
 * the view never jumps when they appear. The editor (or a Reizo panel) open before comes back after.
 * Render thread only.
 */
public final class WorldChangeCover {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Replay");

  /** Longest wait for the world change itself. */
  private static final long CHANGE_MS = 30_000;

  /** Longest wait for the camera's player once the new world is there. */
  private static final long PLAYER_MS = 3_000;

  private static boolean active;
  private static int handled;
  private static int toAcknowledge;
  private static Object levelBefore;
  private static long since;
  private static long worldSince;
  private static int readyFrames;
  private static boolean levelReady;
  private static Screen restore;

  private WorldChangeCover() {}

  /** Once a frame: puts the cover up when the replay asks for it, and takes it down once ready. */
  public static void frame(Minecraft mc, ReplayServer server) {
    if (server == null) {
      reset();
      return;
    }
    if (mc.level != null
        && mc.player != null
        && !vanillaLoading(mc.screen)
        && !server.isReconfiguring()) {
      server.openingShown();
    }
    if (toAcknowledge != 0) {
      // The cover was drawn in the frame before this one.
      server.coverShown(toAcknowledge);
      toAcknowledge = 0;
    }
    int asked = server.coverRequests();
    if (io.github.thexykril.reizo.fabric.export.ExportSession.isExporting()) {
      // An export waits for the world itself and would capture or cancel on any screen.
      handled = asked;
      if (active) {
        active = false;
        restore = null;
        if (mc.screen instanceof CoverScreen) {
          mc.setScreen(null);
        }
      }
      return;
    }
    if (asked > handled) {
      handled = asked;
      begin(mc);
      toAcknowledge = asked;
      return;
    }
    if (!active) {
      return;
    }
    long now = System.currentTimeMillis();
    if (worldSince == 0 && mc.level != null && mc.level != levelBefore && !server.isReconfiguring()) {
      worldSince = now;
    }
    boolean ready;
    if (worldSince == 0) {
      ready = now - since > CHANGE_MS;
    } else {
      boolean playerThere = !needsPlayer() || ReplayCamera.mode() != ReplayCamera.Mode.FREE;
      boolean levelThere = levelReady || !vanillaLoading(mc.screen);
      readyFrames = playerThere && levelThere ? readyFrames + 1 : 0;
      // A few frames with the player in view, so the camera has settled on them.
      ready = readyFrames > 3 || now - worldSince > PLAYER_MS;
    }
    if (ready) {
      end(mc);
    } else if (mc.screen == null) {
      // The game closed its own loading screen before the player arrived.
      mc.setScreen(new CoverScreen());
    }
  }

  /**
   * The game's loading screen found the new world ready. While the camera's player has not arrived,
   * the cover takes its place and true is returned; otherwise the loading screen closes as usual.
   */
  public static boolean takeOverFromLoadingScreen() {
    if (!active) {
      return false;
    }
    // The loading screen stays as it is, looking as it always does, until the player is there.
    levelReady = true;
    return true;
  }

  /** Whether a world change is being covered. */
  public static boolean active() {
    return active;
  }

  private static void begin(Minecraft mc) {
    if (!active) {
      restore = isReizo(mc.screen) ? mc.screen : ReplayPlayback.lastReizoScreen();
    }
    LOGGER.info("World change: loading screen up");
    active = true;
    levelBefore = mc.level;
    since = System.currentTimeMillis();
    worldSince = 0;
    readyFrames = 0;
    levelReady = false;
    mc.setScreen(new CoverScreen());
  }

  private static void end(Minecraft mc) {
    LOGGER.info(
        "World change: loading screen down (world {}, ready frames {})",
        worldSince != 0,
        readyFrames);
    active = false;
    Screen back = restore;
    restore = null;
    if (mc.screen == null || mc.screen instanceof CoverScreen || vanillaLoading(mc.screen)) {
      mc.setScreen(back);
    }
  }

  /** Whether the camera needs a player who is not in the world yet (it would look at nothing). */
  public static boolean cameraWaitsForPlayer() {
    return needsPlayer() && ReplayCamera.mode() == ReplayCamera.Mode.FREE;
  }

  private static boolean needsPlayer() {
    CameraShot shot = ReplayEditor.shotNow();
    if (shot != null) {
      return shot.kind().needsPlayer();
    }
    return ReplayCamera.wanted() != ReplayCamera.Mode.FREE;
  }

  private static boolean isReizo(Screen screen) {
    return screen != null
        && !(screen instanceof CoverScreen)
        && screen.getClass().getName().startsWith("io.github.thexykril.reizo.");
  }

  /** A loading screen: the game's own or the cover. */
  public static boolean vanillaLoading(Screen screen) {
    return screen instanceof CoverScreen || gameLoading(screen);
  }

  /** One of the game's own loading screens. */
  public static boolean gameLoading(Screen screen) {
    return screen instanceof net.minecraft.client.gui.screens.LevelLoadingScreen
        || screen instanceof net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen
        || (screen != null && screen.getClass().getSimpleName().equals("ReceivingLevelScreen"));
  }

  /** Back to nothing, as when a replay ends. */
  public static void reset() {
    active = false;
    handled = 0;
    toAcknowledge = 0;
    levelBefore = null;
    restore = null;
  }

  /** The cover itself: the game's own loading screen. */
  static final class CoverScreen extends net.minecraft.client.gui.screens.LevelLoadingScreen {
    CoverScreen() {
      // The game's own loading screen, with a tracker of its own until the game hands it the real
      // one (it reuses an open loading screen when it starts loading the next level).
      super(
          new net.minecraft.client.multiplayer.LevelLoadTracker(),
          net.minecraft.client.gui.screens.LevelLoadingScreen.Reason.OTHER);
    }
  }
}
