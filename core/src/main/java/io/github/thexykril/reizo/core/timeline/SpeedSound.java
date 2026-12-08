/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

/**
 * What the game's sounds do while a clip plays faster or slower than normal (ADR 0042). Slow motion
 * that keeps every sound at its normal pitch sounds wrong (a hit lands in slow motion with a crisp
 * normal-speed "thud"), and a time-lapse plays dozens of sounds a second on top of each other.
 */
public enum SpeedSound {
  /**
   * Sounds follow the speed, like slowed or sped-up film: lower and longer in slow motion, higher
   * and shorter when fast. A time-lapse faster than {@link #QUIET_ABOVE} is silent.
   */
  AUTO,
  /** Sounds follow the speed at any speed, time-lapse included. */
  FOLLOW,
  /** Sounds keep their normal pitch and length; they only come closer together or further apart. */
  KEEP,
  /** No game sounds while the speed is not normal. Music and the editor's own audio still play. */
  MUTE;

  /** Above this speed {@link #AUTO} leaves the game sounds out. */
  public static final double QUIET_ABOVE = 4;

  /** Lowest pitch a speed can give a sound (two octaves down). */
  public static final float MIN_PITCH = 0.25f;

  /** Highest pitch a speed can give a sound (two octaves up). */
  public static final float MAX_PITCH = 4f;

  /** Speeds this close to 1 count as normal. */
  private static final double NORMAL = 1e-3;

  /** The pitch a sound of pitch {@code pitch} plays at when the world runs at {@code speed}. */
  public float pitch(float pitch, double speed) {
    if (!Double.isFinite(speed) || Math.abs(speed - 1) < NORMAL || this == KEEP || this == MUTE) {
      return pitch;
    }
    float shifted = (float) (pitch * speed);
    return Math.max(MIN_PITCH, Math.min(MAX_PITCH, shifted));
  }

  /** Whether game sounds are left out at this speed. */
  public boolean muted(double speed) {
    if (!Double.isFinite(speed) || Math.abs(speed - 1) < NORMAL) {
      return false;
    }
    return this == MUTE || (this == AUTO && speed > QUIET_ABOVE + NORMAL);
  }

  /** The setting saved as {@code name}, or {@link #AUTO} for anything else. */
  public static SpeedSound parse(String name) {
    if (name != null) {
      for (SpeedSound s : values()) {
        if (s.name().equalsIgnoreCase(name)) {
          return s;
        }
      }
    }
    return AUTO;
  }
}
