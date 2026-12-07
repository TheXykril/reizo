/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.timeline.SpeedCurve;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * What a freeze frame (ADR 0039) does to the picture while it holds: the camera punches in on the
 * subject (narrower field of view, turned toward them), and with highlight on, everything but the
 * subject dims and loses its color, with a ring around them.
 */
public final class FreezeFx {
  /** Part of the hold spent zooming in, and zooming back out at its end. */
  private static final double IN = 0.22;

  private static final double OUT = 0.14;

  private FreezeFx() {}

  /** How far the freeze's look is applied, 0 to 1, at a point of the hold. */
  public static double envelope(double progress) {
    double in = smooth(Math.min(1, progress / IN));
    double out = smooth(Math.min(1, (1 - progress) / OUT));
    return Math.max(0, Math.min(in, out));
  }

  private static double smooth(double x) {
    x = Math.max(0, Math.min(1, x));
    return x * x * (3 - 2 * x);
  }

  /** The zoom factor now (1 when no freeze zooms). */
  public static double zoomNow() {
    SpeedCurve.HoldAt h = ReplayPlayback.current() == null ? null : ReplayEditor.holdNow();
    if (h == null) {
      return 1;
    }
    return 1 + (h.point().hold().zoom() - 1) * envelope(h.progress());
  }

  /** A field of view narrowed by the freeze's zoom. */
  public static float fov(float fov) {
    double z = zoomNow();
    if (z <= 1.0001) {
      return fov;
    }
    double half = Math.toRadians(fov) / 2;
    return (float) Math.toDegrees(2 * Math.atan(Math.tan(half) / z));
  }

  /** The freeze's subject, or null for the middle of the picture. */
  private static Entity subject(SpeedCurve.Hold hold) {
    if (hold.target() == null) {
      return null;
    }
    Entity e = PathAim.target(hold.target());
    return e == Minecraft.getInstance().getCameraEntity() ? null : e;
  }

  /**
   * The camera's {yaw, pitch} turned toward the freeze's subject as it zooms in, or null when it
   * stays.
   */
  public static float[] aim(float yaw, float pitch, double cx, double cy, double cz) {
    SpeedCurve.HoldAt h = ReplayPlayback.current() == null ? null : ReplayEditor.holdNow();
    if (h == null || h.point().hold().zoom() <= 1.0001) {
      return null;
    }
    Entity e = subject(h.point().hold());
    if (e == null) {
      return null;
    }
    float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
    var at = e.getPosition(partial).add(0, e.getBbHeight() * 0.6, 0);
    double dx = at.x - cx;
    double dy = at.y - cy;
    double dz = at.z - cz;
    double flat = Math.sqrt(dx * dx + dz * dz);
    if (flat + Math.abs(dy) < 1e-3) {
      return null;
    }
    double toYaw = Math.toDegrees(Math.atan2(-dx, dz));
    double toPitch = Math.toDegrees(-Math.atan2(dy, flat));
    double e2 = envelope(h.progress());
    double dYaw = ((toYaw - yaw) % 360 + 540) % 360 - 180;
    return new float[] {(float) (yaw + dYaw * e2), (float) (pitch + (toPitch - pitch) * e2)};
  }

  /**
   * The highlight's spot for the image effect: {u, v (from the bottom), radius (fraction of the
   * height), strength}; null when nothing is highlighted.
   */
  public static float[] spot(float aspect) {
    SpeedCurve.HoldAt h = ReplayPlayback.current() == null ? null : ReplayEditor.holdNow();
    if (h == null || !h.point().hold().highlight()) {
      return null;
    }
    double strength = envelope(h.progress());
    if (strength <= 0.001) {
      return null;
    }
    SpeedCurve.Hold hold = h.point().hold();
    float u = 0.5f;
    float v = 0.5f;
    float radius = 0.2f;
    Entity e = subject(hold);
    if (e != null) {
      Minecraft mc = Minecraft.getInstance();
      double[] pose = io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc);
      float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      var mid = e.getPosition(partial).add(0, e.getBbHeight() * 0.55, 0);
      float fov = ReplayEditor.fovNow();
      if (Float.isNaN(fov)) {
        fov = PovView.fovNow();
      }
      if (Float.isNaN(fov)) {
        fov = mc.options.fov().get().floatValue();
      }
      fov = fov(fov);
      if (pose != null) {
        double[] p =
            io.github.thexykril.reizo.core.camera.ScreenPoint.of(
                pose[0],
                pose[1],
                pose[2],
                pose[3],
                pose[4],
                ReplayEditor.rollNow(),
                fov,
                aspect,
                mid.x,
                mid.y,
                mid.z);
        if (p != null) {
          u = (float) p[0];
          v = (float) (1 - p[1]);
          // About the subject's height on screen: their size over the distance, through the lens.
          double dist = Math.max(0.5, p[2]);
          double tall = e.getBbHeight() / (2 * dist * Math.tan(Math.toRadians(fov) / 2));
          radius = (float) Math.max(0.06, Math.min(0.45, tall * 0.75));
        }
      }
    }
    return new float[] {u, v, radius, (float) strength};
  }
}
