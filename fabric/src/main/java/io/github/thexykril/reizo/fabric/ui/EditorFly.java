/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.thexykril.reizo.fabric.compat.Compat;
import io.github.thexykril.reizo.fabric.playback.ReplayCamera;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

/**
 * Flying the free camera from inside the editor: while the right mouse button is held over the
 * world view, the mouse looks around and the movement keys fly, the way a video editor's viewport or
 * a level editor's camera works. The editor stays open the whole time.
 *
 * <p>The cursor is captured without {@code MouseHandler.grabMouse}, which would close the screen.
 * Mouse motion arrives through {@code MouseHandlerMixin}; movement keys are passed to their key
 * mappings, which the camera player reads every tick even with a screen open.
 */
public final class EditorFly {
  private static boolean active;
  private static boolean hasLast;
  private static double lastX;
  private static double lastY;

  /** Where the cursor was when flying started; it comes back there. */
  private static double cursorX;

  private static double cursorY;

  /** Spectator flying speed bounds; the vanilla default is 0.05. */
  private static final float MIN_SPEED = 0.005f;

  private static final float MAX_SPEED = 0.6f;

  private EditorFly() {}

  public static boolean active() {
    return active;
  }

  /**
   * Starts flying from the view the editor shows now: a camera path or the follow and POV views
   * hand over to the free camera at the same spot, so nothing jumps.
   */
  public static boolean start(Minecraft mc) {
    if (active || mc.player == null || !ReplayPlayback.isActive()) {
      return false;
    }
    if (!"free".equals(Editor.currentView())) {
      double[] pose = Compat.cameraPose(mc);
      Editor.setView("free");
      if (pose != null) {
        mc.player.snapTo(
            pose[0], pose[1] - mc.player.getEyeHeight(), pose[2], (float) pose[3], (float) pose[4]);
      }
    }
    if (ReplayCamera.mode() != ReplayCamera.Mode.FREE) {
      return false; // the view could not change (no camera player)
    }
    active = true;
    cursorX = mc.mouseHandler.xpos();
    cursorY = mc.mouseHandler.ypos();
    // The first motion is measured from where the button went down.
    hasLast = true;
    lastX = cursorX;
    lastY = cursorY;
    Compat.captureCursor(mc, true, cursorX, cursorY);
    return true;
  }

  /** Stops flying: frees the cursor and lets go of every movement key. */
  public static void stop(Minecraft mc) {
    if (!active) {
      return;
    }
    active = false;
    hasLast = false;
    KeyMapping.releaseAll();
    Compat.captureCursor(mc, false, cursorX, cursorY);
  }

  /**
   * A key went down or up while the editor is open. Movement keys (forward, back, sideways, up,
   * down, sprint) fly the camera while flying; their release always passes on, so a key let go
   * after the right button is never stuck.
   *
   * @return true when the key was used for flying
   */
  public static boolean key(Minecraft mc, KeyEvent event, boolean down) {
    if (down && !active) {
      return false;
    }
    var o = mc.options;
    KeyMapping[] moves = {
      o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint
    };
    for (KeyMapping k : moves) {
      if (k.matches(event)) {
        KeyMapping.set(InputConstants.getKey(event), down);
        return down || active;
      }
    }
    return false;
  }

  /**
   * Whether a key is one of the player's movement keys (forward, back, sideways, sneak, sprint, as
   * bound in Controls). The editor's own shortcuts leave these alone, so they never fire when
   * someone reaches for the camera; jump stays free for play/pause.
   */
  public static boolean isMovementKey(Minecraft mc, KeyEvent event) {
    var o = mc.options;
    for (KeyMapping k :
        new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyShift, o.keySprint}) {
      if (k.matches(event)) {
        return true;
      }
    }
    return false;
  }

  /** The mouse wheel while flying: faster or slower, like spectator mode. */
  public static boolean scroll(Minecraft mc, double amount) {
    if (!active || mc.player == null || amount == 0) {
      return false;
    }
    var abilities = mc.player.getAbilities();
    float speed = abilities.getFlyingSpeed() * (float) Math.pow(1.2, Math.signum(amount));
    abilities.setFlyingSpeed(Math.max(MIN_SPEED, Math.min(MAX_SPEED, speed)));
    return true;
  }

  /**
   * Once a frame: stops flying when the window lost focus. (Letting go of the right button arrives
   * as the screen's mouse release; {@code MouseHandler.isRightPressed} is not kept up to date while
   * a screen is open, so it cannot be used here.)
   */
  public static void frame(Minecraft mc) {
    if (active && !mc.isWindowActive()) {
      stop(mc);
    }
  }

  /** Flying speed relative to the default, for the editor's hint. */
  public static float speedFactor(Minecraft mc) {
    return mc.player == null ? 1f : mc.player.getAbilities().getFlyingSpeed() / 0.05f;
  }

  /**
   * Mouse motion from the window (absolute position, and the relative motion where the platform
   * reports it). Turns the camera while flying.
   */
  public static void mouseMoved(Minecraft mc, double x, double y, double dx, double dy) {
    if (!active) {
      hasLast = false;
      return;
    }
    if (Double.isNaN(dx)) {
      if (!hasLast) {
        hasLast = true;
        lastX = x;
        lastY = y;
        return;
      }
      dx = x - lastX;
      dy = y - lastY;
      lastX = x;
      lastY = y;
    }
    if (mc.player == null || !mc.isWindowActive()) {
      return;
    }
    // The same curve as the game's own mouse look.
    double s = mc.options.sensitivity().get() * 0.6 + 0.2;
    double f = s * s * s * 8.0;
    double ix = mc.options.invertMouseX().get() ? -1 : 1;
    double iy = mc.options.invertMouseY().get() ? -1 : 1;
    mc.player.turn(dx * f * ix, dy * f * iy);
  }
}
