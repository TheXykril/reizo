/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.ShakeHit;
import java.util.ArrayList;
import java.util.List;

/**
 * Camera shakes in a replay (ADR 0038): the project's shakes, plus a shake for each explosion that
 * goes off near the camera while explosion shake is on. Added on top of whatever placed the camera
 * this frame.
 */
public final class ShakeFx {
  /** Explosions seen during this playback, as shakes (not saved: replaying finds them again). */
  private static final List<ShakeHit> explosions = new ArrayList<>();

  /** Where the camera was last frame, for the distance to an explosion. */
  private static double camX;

  private static double camY;
  private static double camZ;
  private static boolean camKnown;

  /** Roll offset of this frame's shake, degrees. */
  private static float roll;

  private ShakeFx() {}

  /**
   * The shake of this frame: {yaw, pitch, roll, right, up, forward}, or null when nothing shakes.
   */
  public static double[] now() {
    ReplayServer server = ReplayPlayback.current();
    if (server == null) {
      roll = 0;
      return null;
    }
    long t = server.replayTimeMs();
    List<ShakeHit> all = ReplayEditor.shakes();
    synchronized (explosions) {
      // A seek back before an explosion forgets it: playing on finds it again.
      explosions.removeIf(h -> h.timeMs() > t + 100 || h.endMs() < t - 5000);
      if (!explosions.isEmpty()) {
        all = new ArrayList<>(all);
        all.addAll(explosions);
      }
    }
    if (!ShakeHit.anyAt(all, t)) {
      roll = 0;
      return null;
    }
    double[] s = ShakeHit.sum(all, t);
    roll = (float) s[2];
    return s;
  }

  /** Roll of this frame's shake in degrees (0 for none). Set by {@link #now()}. */
  public static float roll() {
    return roll;
  }

  /** Remembers where the camera is, after the shake. */
  public static void cameraAt(double x, double y, double z) {
    camX = x;
    camY = y;
    camZ = z;
    camKnown = true;
  }

  /**
   * An explosion went off in the replay: shakes the camera, harder the closer it is (none past 48
   * blocks) and the bigger it is.
   */
  public static void explosion(double x, double y, double z, float radius) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || !ReplayEditor.shakeOnExplosions() || !camKnown) {
      return;
    }
    double d = Math.sqrt((x - camX) * (x - camX) + (y - camY) * (y - camY) + (z - camZ) * (z - camZ));
    double size = Math.max(0.5, Math.min(2, radius / 4.0));
    double strength = size * Math.max(0, 1 - d / 48);
    if (strength < 0.05) {
      return;
    }
    long t = server.replayTimeMs();
    synchronized (explosions) {
      explosions.removeIf(h -> Math.abs(h.timeMs() - t) < 50);
      explosions.add(new ShakeHit(t, ShakeHit.Kind.EXPLOSION, (float) Math.min(1.6, strength), 0));
    }
  }

  /** Forgets the explosions of a replay that closed. */
  public static void reset() {
    synchronized (explosions) {
      explosions.clear();
    }
    camKnown = false;
    roll = 0;
  }
}
