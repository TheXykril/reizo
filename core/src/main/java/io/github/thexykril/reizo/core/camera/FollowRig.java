/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

/**
 * The follow camera: a camera that glides behind a moving subject instead of being bolted to it.
 *
 * <p>Each update takes the subject's eye position, velocity and facing, and the time that passed.
 * The rig keeps a heading that turns smoothly towards where the subject travels (or faces, when it
 * stands still), wants to sit {@link #distance} behind that heading and {@link #height} above the
 * eyes, and moves there on a critically damped spring, so it catches up without overshooting. It
 * looks at a point a little ahead of the subject, smoothed the same way.
 *
 * <p>A {@link FollowStyle} chooses where round the subject the camera sits (ADR 0028). The rig is
 * smarter than a fixed offset: it pulls back when the subject moves fast, moves lazier vertically
 * so jumps do not bob the picture, cuts instead of gliding after a teleport, and can keep a second
 * point (someone the subject fights) in the picture.
 *
 * <p>Time is the replay's, not the wall clock's: a paused replay holds the camera still, and an
 * export, which steps the replay frame by frame, moves it the way the preview did. Pure math with
 * no game types, so it can be tested on its own.
 */
public final class FollowRig {
  /** Blocks behind the subject. */
  public double distance = 4.5;

  /** Blocks above the subject's eyes. */
  public double height = 0.8;

  /** Seconds the camera takes to settle behind a moved subject; larger is floatier. */
  public double smoothness = 0.45;

  /** Seconds the heading takes to swing round behind a turning subject. */
  public double turnTime = 0.7;

  /** Seconds of the subject's motion the camera looks ahead by. */
  public double lookAhead = 0.3;

  /** Where the camera sits round the subject (ADR 0028). */
  private FollowStyle.Framing framing = FollowStyle.Framing.BEHIND;

  /** Degrees turned round the subject from the framing's place, or orbit degrees per second. */
  private double angle;

  /** Below this speed (blocks per second) the camera stays behind the subject's facing. */
  private static final double WALK = 1.5;

  /** A subject that moves further than this between two updates was teleported: cut, not glide. */
  private static final double TELEPORT = 16;

  /** Sideways offset of a shoulder camera, blocks. */
  private static final double SHOULDER = 0.9;

  private boolean placed;
  private double heading; // degrees, Minecraft yaw
  private double orbit; // degrees circled so far
  private double pull = 1; // distance factor: the camera pulls back at speed
  private double focusWeight;
  private final double[] focusPoint = new double[3];
  private final double[] lastEye = new double[3];
  private final double[] pos = new double[3];
  private final double[] vel = new double[3];
  private final double[] look = new double[3];
  private final double[] lookVel = new double[3];

  /** Forgets the camera's state, so the next update places it straight behind the subject. */
  public void reset() {
    placed = false;
  }

  /** Takes a follow style's framing, distance, height and smoothness. */
  public void style(FollowStyle style) {
    if (style.framing() != framing) {
      orbit = 0;
    }
    framing = style.framing();
    distance = style.distance();
    height = style.height();
    smoothness = style.smoothness();
    angle = style.angle();
  }

  /**
   * Moves the rig on by {@code dt} seconds towards the subject.
   *
   * @param eye the subject's eye position
   * @param velocity the subject's velocity in blocks per second
   * @param yaw the subject's facing (Minecraft yaw, degrees)
   */
  public void update(double[] eye, double[] velocity, double yaw, double dt) {
    update(eye, velocity, yaw, null, dt);
  }

  /**
   * Moves the rig on by {@code dt} seconds towards the subject, keeping {@code focus} (another
   * point of interest, such as someone the subject fights; null for none) in the picture too.
   */
  public void update(double[] eye, double[] velocity, double yaw, double[] focus, double dt) {
    if (placed && dt > 0 && dist(eye, lastEye) > TELEPORT) {
      placed = false; // a teleport or respawn: cut to the new place
    }
    System.arraycopy(eye, 0, lastEye, 0, 3);
    double speed = Math.hypot(velocity[0], velocity[2]);
    double wanted = speed > WALK ? Math.toDegrees(Math.atan2(-velocity[0], velocity[2])) : yaw;
    // Fast (sprinting, flying, riding): pull back so the subject has room in the picture.
    double speed3 = Math.sqrt(speed * speed + velocity[1] * velocity[1]);
    double wantPull = 1 + 0.7 * clamp01((speed3 - 5) / 25);
    if (focus != null) {
      System.arraycopy(focus, 0, focusPoint, 0, 3);
    }
    if (!placed) {
      heading = framing == FollowStyle.Framing.ORBIT ? yaw : wanted;
      orbit = 0;
      pull = wantPull;
      focusWeight = focus != null ? 1 : 0;
    } else if (dt > 0) {
      if (framing == FollowStyle.Framing.ORBIT) {
        orbit = (orbit + angle * dt) % 360;
      } else {
        heading += wrap(wanted - heading) * (1 - Math.exp(-dt * 3 / turnTime));
      }
      pull += (wantPull - pull) * (1 - Math.exp(-dt / 0.8));
      focusWeight += ((focus != null ? 1 : 0) - focusWeight) * (1 - Math.exp(-dt / 0.5));
    }
    double[] goal = goal(eye);
    double[] lookGoal = {
      eye[0] + velocity[0] * lookAhead,
      eye[1] + velocity[1] * lookAhead * 0.5,
      eye[2] + velocity[2] * lookAhead
    };
    double side = framing.side * SHOULDER;
    if (side != 0) {
      // Look past the subject, parallel to the camera's offset: they sit off-centre, the way an
      // over-the-shoulder shot frames them.
      double[] right = right(heading);
      lookGoal[0] += right[0] * side;
      lookGoal[2] += right[1] * side;
    }
    if (focusWeight > 1e-3) {
      // Keep the other point in the picture: look between the two.
      double w = 0.5 * focusWeight;
      for (int i = 0; i < 3; i++) {
        lookGoal[i] += ((eye[i] + focusPoint[i]) / 2 - lookGoal[i]) * w;
      }
    }
    if (!placed) {
      System.arraycopy(goal, 0, pos, 0, 3);
      System.arraycopy(lookGoal, 0, look, 0, 3);
      java.util.Arrays.fill(vel, 0);
      java.util.Arrays.fill(lookVel, 0);
      placed = true;
      return;
    }
    if (dt <= 0) {
      return;
    }
    // Vertically the camera is lazier, so a jump or a step does not bob the picture.
    spring(pos, vel, goal, smoothness, smoothness * 1.6, dt);
    spring(look, lookVel, lookGoal, smoothness * 0.4, smoothness * 0.8, dt);
  }

  /** The camera's position. */
  public double[] position() {
    return pos.clone();
  }

  /** Yaw that looks from the camera at the look point (Minecraft degrees). */
  public float yaw() {
    return (float) Math.toDegrees(Math.atan2(-(look[0] - pos[0]), look[2] - pos[2]));
  }

  /** Pitch that looks from the camera at the look point (Minecraft degrees, down is positive). */
  public float pitch() {
    double dx = look[0] - pos[0];
    double dz = look[2] - pos[2];
    return (float) Math.toDegrees(-Math.atan2(look[1] - pos[1], Math.hypot(dx, dz)));
  }

  /** The point the camera looks at. */
  public double[] lookPoint() {
    return look.clone();
  }

  /** Where the camera wants to be: round the heading by the framing, above the eyes. */
  private double[] goal(double[] eye) {
    double around = framing == FollowStyle.Framing.ORBIT ? orbit : framing.around + angle;
    double r = Math.toRadians(heading + around);
    double d = distance * pull;
    // Minecraft yaw 0 faces +z; forward is (-sin, cos), so behind is (sin, -cos).
    double[] g = {eye[0] + Math.sin(r) * d, eye[1] + height, eye[2] - Math.cos(r) * d};
    if (framing.side != 0) {
      double[] right = right(heading);
      g[0] += right[0] * framing.side * SHOULDER;
      g[2] += right[1] * framing.side * SHOULDER;
    }
    return g;
  }

  /** The subject's right as seen from behind, {x, z}, for a heading. */
  private static double[] right(double headingDegrees) {
    double r = Math.toRadians(headingDegrees);
    return new double[] {-Math.cos(r), -Math.sin(r)};
  }

  /**
   * A critically damped spring step (the closed form, so it moves the same at any frame rate for a
   * subject that holds still over the step), with its own settle time for the vertical axis.
   */
  private static void spring(
      double[] x, double[] v, double[] goal, double time, double verticalTime, double dt) {
    for (int i = 0; i < 3; i++) {
      double omega = 2 / Math.max(i == 1 ? verticalTime : time, 1e-3);
      double e = omega * dt;
      double decay = 1 / (1 + e + 0.48 * e * e + 0.235 * e * e * e);
      double change = x[i] - goal[i];
      double temp = (v[i] + omega * change) * dt;
      v[i] = (v[i] - omega * temp) * decay;
      x[i] = goal[i] + (change + temp) * decay;
    }
  }

  private static double dist(double[] a, double[] b) {
    double dx = a[0] - b[0];
    double dy = a[1] - b[1];
    double dz = a[2] - b[2];
    return Math.sqrt(dx * dx + dy * dy + dz * dz);
  }

  private static double clamp01(double v) {
    return Math.max(0, Math.min(1, v));
  }

  private static double wrap(double degrees) {
    double d = degrees % 360;
    if (d > 180) {
      d -= 360;
    } else if (d < -180) {
      d += 360;
    }
    return d;
  }
}
