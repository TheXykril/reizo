/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import java.util.ArrayList;
import java.util.List;

/**
 * A camera shake that starts at a moment of the replay (ADR 0038): a punch for an impact, a long
 * rumble for an explosion, or a rhythm of heavy footsteps. It is added on top of whatever camera
 * shows the moment (path, follow, point of view, free), and is a function of replay time only, so
 * the preview and every export shake the same way.
 *
 * @param timeMs replay time the shake starts
 * @param kind the preset
 * @param strength 0 to 2 (1 is the preset's normal strength)
 * @param durationMs how long it lasts; 0 uses the preset's length
 */
public record ShakeHit(long timeMs, Kind kind, float strength, long durationMs) {
  /** The shake presets. */
  public enum Kind {
    /** A short, sharp jolt: a hit landed or taken, a landing. */
    IMPACT(450, 1.6, 2.6, 1.2, 0.05, 17, 9),
    /** A violent jolt that rumbles out: an explosion. */
    EXPLOSION(1600, 3.5, 5.0, 2.6, 0.22, 11, 3.2),
    /** Heavy steps: a dip of the camera every step for the whole length. */
    FOOTSTEPS(3000, 0.35, 1.3, 0.5, 0.045, 14, 14);

    /** Default length, ms. */
    public final long lengthMs;

    final double yaw;
    final double pitch;
    final double roll;
    final double move;
    final double hz;
    final double decay;

    Kind(
        long lengthMs,
        double yaw,
        double pitch,
        double roll,
        double move,
        double hz,
        double decay) {
      this.lengthMs = lengthMs;
      this.yaw = yaw;
      this.pitch = pitch;
      this.roll = roll;
      this.move = move;
      this.hz = hz;
      this.decay = decay;
    }
  }

  /** Time between two footsteps, ms. */
  public static final long STEP_MS = 560;

  public ShakeHit {
    kind = kind == null ? Kind.IMPACT : kind;
    strength = Float.isFinite(strength) ? Math.max(0, Math.min(2, strength)) : 1;
    durationMs = durationMs <= 0 ? kind.lengthMs : Math.min(60_000, durationMs);
  }

  /** A shake of a preset at its normal strength and length. */
  public static ShakeHit of(long timeMs, Kind kind) {
    return new ShakeHit(timeMs, kind, 1, 0);
  }

  /** When the shake has died out, replay time. */
  public long endMs() {
    return timeMs + durationMs;
  }

  /** The same shake at another time. */
  public ShakeHit at(long newTimeMs) {
    return new ShakeHit(newTimeMs, kind, strength, durationMs);
  }

  /** Number of components {@link #sum} returns: yaw, pitch, roll (degrees), x, y, z (blocks). */
  public static final int SIZE = 6;

  /**
   * The shake of one hit at a replay time, added into {@code out} as {yaw, pitch, roll, dx, dy,
   * dz}. Position offsets are in camera space (right, up, forward).
   */
  public void addTo(double timeMs, double[] out) {
    double t = (timeMs - this.timeMs) / 1000.0;
    if (t < 0 || timeMs > endMs() || strength <= 0) {
      return;
    }
    double s = strength;
    double len = durationMs / 1000.0;
    // A seed from the start time, so two hits never shake alike.
    double seed = (this.timeMs * 0.6180339887) % 1 * 2 * Math.PI;
    if (kind == Kind.FOOTSTEPS) {
      // Each step: the camera drops and tips forward, then springs back.
      double step = STEP_MS / 1000.0;
      double into = t % step;
      int n = (int) (t / step);
      double side = (n % 2 == 0) ? 1 : -1;
      double env = Math.exp(-into * kind.decay) * Math.sin(Math.min(Math.PI, into * kind.hz * 2));
      double fade = Math.min(1, (len - t) / 0.3);
      env *= Math.max(0, fade) * s;
      out[0] += env * kind.yaw * side;
      out[1] += env * kind.pitch;
      out[2] += env * kind.roll * side;
      out[4] -= env * kind.move;
      return;
    }
    // A jolt that dies out: fast at first, slower as it fades (a rumble).
    double attack = Math.min(1, t / 0.025);
    double env = attack * Math.exp(-t * kind.decay / Math.max(0.2, len)) * Math.max(0, 1 - t / len);
    double f = kind.hz * (1 - 0.45 * t / len);
    double tau = 2 * Math.PI;
    out[0] += s * env * kind.yaw * wobble(tau * f * t, seed);
    out[1] += s * env * kind.pitch * wobble(tau * f * 1.13 * t, seed + 1.9);
    out[2] += s * env * kind.roll * wobble(tau * f * 0.87 * t, seed + 3.7);
    out[3] += s * env * kind.move * wobble(tau * f * 0.71 * t, seed + 5.3);
    out[4] += s * env * kind.move * wobble(tau * f * 0.93 * t, seed + 0.7);
    out[5] += s * env * kind.move * 0.5 * wobble(tau * f * 0.61 * t, seed + 2.9);
  }

  /** The sum of all shakes at a replay time: {yaw, pitch, roll, dx, dy, dz}. */
  public static double[] sum(List<ShakeHit> hits, double timeMs) {
    double[] out = new double[SIZE];
    for (ShakeHit h : hits) {
      h.addTo(timeMs, out);
    }
    return out;
  }

  /** Whether any shake is moving at a replay time. */
  public static boolean anyAt(List<ShakeHit> hits, double timeMs) {
    for (ShakeHit h : hits) {
      if (timeMs >= h.timeMs && timeMs <= h.endMs()) {
        return true;
      }
    }
    return false;
  }

  private static double wobble(double x, double seed) {
    return 0.7 * Math.sin(x + seed) + 0.3 * Math.sin(2.3 * x + seed * 1.7);
  }

  /**
   * Shakes for the action in a recording: an impact when the recording player takes damage or dies,
   * a lighter one when they land a hit. Hits closer than 150 ms to the last one are skipped.
   */
  public static List<ShakeHit> fromHighlights(
      List<io.github.thexykril.reizo.core.timeline.Highlights.Moment> moments) {
    List<ShakeHit> out = new ArrayList<>();
    long last = -1_000_000;
    for (var m : moments) {
      float strength =
          switch (m.kind()) {
            case HURT -> (float) Math.min(1.4, 0.5 + m.weight() * 0.25);
            case DEATH -> 1.8f;
            case HIT -> (float) Math.min(0.6, 0.35 * Math.max(0.5, m.weight()));
            default -> 0;
          };
      if (strength <= 0 || m.timeMs() - last < 150) {
        continue;
      }
      out.add(new ShakeHit(m.timeMs(), Kind.IMPACT, strength, 0));
      last = m.timeMs();
    }
    return out;
  }
}
