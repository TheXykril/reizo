/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import java.util.Objects;

/**
 * How a follow camera frames its player (ADR 0028): where it sits around them, how far, how high,
 * how loosely it trails, and how much it shakes as if hand-held.
 *
 * @param framing where the camera sits around the player
 * @param distance blocks from the player's eyes
 * @param height blocks above the player's eyes
 * @param smoothness seconds the camera takes to settle after the player moves; larger is floatier
 * @param angle degrees the camera is turned round the player from the framing's place (positive
 *     turns it to the player's left as seen from behind); for {@link Framing#ORBIT}, degrees per
 *     second it circles
 * @param shake hand-held shake, 0 (none) to 1 (strong)
 */
public record FollowStyle(
    Framing framing,
    double distance,
    double height,
    double smoothness,
    double angle,
    double shake) {

  /** The style a new follow camera starts with. */
  public static final FollowStyle DEFAULT = new FollowStyle(Framing.BEHIND, 4.5, 0.8, 0.45, 0, 0);

  public static final double MIN_DISTANCE = 1;
  public static final double MAX_DISTANCE = 30;
  public static final double MIN_HEIGHT = -3;
  public static final double MAX_HEIGHT = 20;
  public static final double MIN_SMOOTHNESS = 0.05;
  public static final double MAX_SMOOTHNESS = 3;

  /** Where the camera sits around the player. */
  public enum Framing {
    /** Behind the way they travel, the classic chase camera. */
    BEHIND(0, 0),
    /** Behind and to the right, the player on the left of the picture. */
    SHOULDER_RIGHT(0, 1),
    /** Behind and to the left, the player on the right of the picture. */
    SHOULDER_LEFT(0, -1),
    /** Beside them, a profile shot. */
    SIDE(90, 0),
    /** In front, looking back at them. */
    FRONT(180, 0),
    /** High above and behind, looking down. */
    HIGH(0, 0),
    /** Circles round them. */
    ORBIT(0, 0);

    /** Degrees the camera sits round from straight behind. */
    final double around;

    /** Sideways offset of the camera: +1 right of the player, -1 left (as seen from behind). */
    final double side;

    Framing(double around, double side) {
      this.around = around;
      this.side = side;
    }
  }

  public FollowStyle {
    framing = Objects.requireNonNullElse(framing, Framing.BEHIND);
    distance = clamp(finite(distance, 4.5), MIN_DISTANCE, MAX_DISTANCE);
    height = clamp(finite(height, 0.8), MIN_HEIGHT, MAX_HEIGHT);
    smoothness = clamp(finite(smoothness, 0.45), MIN_SMOOTHNESS, MAX_SMOOTHNESS);
    angle = clamp(finite(angle, 0), -180, 180);
    shake = clamp(finite(shake, 0), 0, 1);
  }

  /** A framing with the distance and height that suit it. */
  public static FollowStyle of(Framing framing) {
    return switch (framing) {
      case SHOULDER_RIGHT, SHOULDER_LEFT -> new FollowStyle(framing, 2.6, 0.35, 0.3, 0, 0);
      case SIDE -> new FollowStyle(framing, 4.5, 0.3, 0.45, 0, 0);
      case FRONT -> new FollowStyle(framing, 4, 0.4, 0.45, 0, 0);
      case HIGH -> new FollowStyle(framing, 6, 7, 0.6, 0, 0);
      case ORBIT -> new FollowStyle(framing, 6, 1.5, 0.5, 20, 0);
      case BEHIND -> DEFAULT;
    };
  }

  /** The same style in another framing, keeping the other values. */
  public FollowStyle withFraming(Framing f) {
    return new FollowStyle(
        f, distance, height, smoothness, f == Framing.ORBIT && angle == 0 ? 20 : angle, shake);
  }

  public FollowStyle withDistance(double v) {
    return new FollowStyle(framing, v, height, smoothness, angle, shake);
  }

  public FollowStyle withHeight(double v) {
    return new FollowStyle(framing, distance, v, smoothness, angle, shake);
  }

  public FollowStyle withSmoothness(double v) {
    return new FollowStyle(framing, distance, height, v, angle, shake);
  }

  public FollowStyle withAngle(double v) {
    return new FollowStyle(framing, distance, height, smoothness, v, shake);
  }

  public FollowStyle withShake(double v) {
    return new FollowStyle(framing, distance, height, smoothness, angle, v);
  }

  private static double finite(double v, double fallback) {
    return Double.isFinite(v) ? v : fallback;
  }

  private static double clamp(double v, double lo, double hi) {
    return Math.max(lo, Math.min(hi, v));
  }
}
