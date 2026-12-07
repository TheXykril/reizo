/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * How fast a clip plays (ADR 0029): slow motion below 1, time-lapse above, and ramps between. The
 * speed is set at points in replay time and changes in a straight line between them; before the
 * first point and after the last it holds. No points (or one at 1) is normal speed.
 *
 * <p>Points sit in replay time, not in the clip, so trimming or splitting a clip leaves a ramp on
 * the moment it was made for. Video time is the integral of 1 / speed over replay time; both ways
 * are computed exactly, piece by piece (a straight-line speed integrates to a logarithm), so long
 * clips do not drift.
 *
 * <p>A point can also hold (ADR 0039): a freeze frame. The video stops on the point's moment for
 * the hold's length, then plays on. The hold starts at the point's video time.
 */
public final class SpeedCurve {
  /** Slowest speed: one twentieth. */
  public static final double MIN = 0.05;

  /** Fastest speed: a time-lapse of 50 times. */
  public static final double MAX = 50;

  /** Longest freeze frame, ms. */
  public static final long MAX_HOLD = 30_000;

  /**
   * A freeze frame (ADR 0039): how long the picture holds, how far it zooms in (1 = not), whether
   * the subject is lit while the rest dims, and who the subject is (a player's name, {@code
   * "recorded"} for the recording player, or null for the middle of the picture).
   */
  public record Hold(long ms, float zoom, boolean highlight, String target) {
    public Hold {
      ms = Math.max(0, Math.min(MAX_HOLD, ms));
      zoom = Float.isFinite(zoom) ? Math.max(1, Math.min(4, zoom)) : 1;
      target = target == null || target.isBlank() ? null : target;
    }

    /** A hold with another length. */
    public Hold withMs(long newMs) {
      return new Hold(newMs, zoom, highlight, target);
    }
  }

  /** A point of the curve: the speed at a replay time, and a freeze frame there or null. */
  public record Point(long replayMs, double speed, Hold hold) {
    public Point {
      if (replayMs < 0) {
        throw new IllegalArgumentException("replayMs < 0");
      }
      speed = Double.isFinite(speed) ? Math.max(MIN, Math.min(MAX, speed)) : 1;
      hold = hold == null || hold.ms() <= 0 ? null : hold;
    }

    public Point(long replayMs, double speed) {
      this(replayMs, speed, null);
    }

    /** How long the picture holds here, ms (0 for none). */
    public long holdMs() {
      return hold == null ? 0 : hold.ms();
    }
  }

  /** A freeze frame being shown: its point and how far into it, 0 to 1. */
  public record HoldAt(Point point, double progress) {}

  /** Normal speed. */
  public static final SpeedCurve NORMAL = new SpeedCurve(List.of());

  private final List<Point> points;

  /** F at each point: video ms from the first point to it. */
  private final double[] at;

  private SpeedCurve(List<Point> sorted) {
    this.points = List.copyOf(sorted);
    at = new double[points.size()];
    for (int i = 1; i < points.size(); i++) {
      at[i] =
          at[i - 1]
              + points.get(i - 1).holdMs()
              + piece(points.get(i - 1), points.get(i), points.get(i).replayMs());
    }
  }

  /** A curve through these points (sorted; a later point at the same time wins). */
  public static SpeedCurve of(List<Point> points) {
    if (points == null || points.isEmpty()) {
      return NORMAL;
    }
    List<Point> sorted = new ArrayList<>();
    for (Point p : points) {
      if (p == null) {
        continue;
      }
      sorted.removeIf(q -> q.replayMs() == p.replayMs());
      sorted.add(p);
    }
    sorted.sort(Comparator.comparingLong(Point::replayMs));
    if (sorted.size() == 1 && sorted.get(0).speed() == 1 && sorted.get(0).hold() == null) {
      return NORMAL;
    }
    return sorted.isEmpty() ? NORMAL : new SpeedCurve(sorted);
  }

  /** One speed all along. */
  public static SpeedCurve constant(double speed) {
    return of(List.of(new Point(0, speed)));
  }

  public List<Point> points() {
    return points;
  }

  /** Whether the clip plays at normal speed throughout. */
  public boolean isNormal() {
    return points.isEmpty();
  }

  /** Whether the speed is the same everywhere. */
  public boolean isConstant() {
    return points.stream().map(Point::speed).distinct().count() <= 1 && holds().isEmpty();
  }

  /** The speed at a replay time. */
  public double speedAt(double replayMs) {
    if (points.isEmpty()) {
      return 1;
    }
    int i = segment(replayMs);
    if (i < 0) {
      return points.get(0).speed();
    }
    if (i >= points.size() - 1) {
      return points.get(points.size() - 1).speed();
    }
    Point a = points.get(i);
    Point b = points.get(i + 1);
    double t = (replayMs - a.replayMs()) / (double) (b.replayMs() - a.replayMs());
    return a.speed() + (b.speed() - a.speed()) * t;
  }

  /** Video milliseconds between two replay times ({@code to} may be before {@code from}). */
  public double videoBetween(double fromMs, double toMs) {
    return f(toMs) - f(fromMs);
  }

  /** The replay time reached {@code videoMs} of video after replay time {@code fromMs}. */
  public double replayAfter(double fromMs, double videoMs) {
    return inverse(f(fromMs) + videoMs);
  }

  /** The same curve with points added or moved: a point at the same time is replaced. */
  public SpeedCurve with(Point p) {
    List<Point> next = new ArrayList<>(points);
    if (p.hold() == null) {
      // A new speed at a freeze frame keeps the freeze.
      for (Point q : points) {
        if (q.replayMs() == p.replayMs() && q.hold() != null) {
          p = new Point(p.replayMs(), p.speed(), q.hold());
        }
      }
    }
    next.add(p);
    return of(next);
  }

  /** The curve without its point at {@code replayMs}. */
  public SpeedCurve without(long replayMs) {
    List<Point> next = new ArrayList<>(points);
    Hold kept = null;
    for (Point q : points) {
      if (q.replayMs() == replayMs) {
        kept = q.hold();
      }
    }
    next.removeIf(q -> q.replayMs() == replayMs);
    SpeedCurve rest = of(next);
    // Removing a speed point keeps a freeze frame there.
    return kept == null ? rest : rest.withHold(replayMs, kept);
  }

  /** The points that hold (freeze frames), in time order. */
  public List<Point> holds() {
    List<Point> out = new ArrayList<>();
    for (Point p : points) {
      if (p.hold() != null) {
        out.add(p);
      }
    }
    return out;
  }

  /**
   * The freeze frame shown {@code videoMs} after replay time {@code fromMs} plays, or null when the
   * picture moves then.
   */
  public HoldAt holdAt(double fromMs, double videoMs) {
    if (points.isEmpty()) {
      return null;
    }
    double y = f(fromMs) + videoMs;
    for (int i = 0; i < points.size(); i++) {
      Point p = points.get(i);
      if (p.hold() != null && y >= at[i] && y < at[i] + p.holdMs()) {
        return new HoldAt(p, (y - at[i]) / p.holdMs());
      }
    }
    return null;
  }

  /** The same curve with a freeze frame at a replay time (null removes it). */
  public SpeedCurve withHold(long replayMs, Hold hold) {
    List<Point> next = new ArrayList<>(points);
    double speed = speedAt(replayMs);
    next.removeIf(q -> q.replayMs() == replayMs);
    if (hold == null) {
      // A point that only held goes with its hold; one that sets a speed stays.
      SpeedCurve rest = of(next);
      if (Math.abs(rest.speedAt(replayMs) - speed) < 1e-9) {
        return rest;
      }
    }
    next.add(new Point(replayMs, speed, hold));
    return of(next);
  }

  /** F(x): video ms from the first point to replay time x (negative before it). */
  private double f(double x) {
    if (points.isEmpty()) {
      return x;
    }
    int i = segment(x);
    if (i < 0) {
      Point first = points.get(0);
      return (x - first.replayMs()) / first.speed();
    }
    // A hold counts once its moment has passed: the point's own time maps to the hold's start.
    double held = x > points.get(i).replayMs() ? points.get(i).holdMs() : 0;
    if (i >= points.size() - 1) {
      Point last = points.get(points.size() - 1);
      return at[points.size() - 1] + held + (x - last.replayMs()) / last.speed();
    }
    return at[i] + held + piece(points.get(i), points.get(i + 1), x);
  }

  /** The replay time x with F(x) = y. */
  private double inverse(double y) {
    if (points.isEmpty()) {
      return y;
    }
    Point first = points.get(0);
    if (y <= 0) {
      return first.replayMs() + y * first.speed();
    }
    int n = points.size();
    if (y >= at[n - 1]) {
      Point last = points.get(n - 1);
      double after = y - at[n - 1] - last.holdMs();
      return last.replayMs() + Math.max(0, after) * last.speed();
    }
    int lo = 0;
    int hi = n - 1;
    while (lo < hi - 1) {
      int mid = (lo + hi) >>> 1;
      if (at[mid] <= y) {
        lo = mid;
      } else {
        hi = mid;
      }
    }
    Point a = points.get(lo);
    Point b = points.get(lo + 1);
    double v = y - at[lo] - a.holdMs();
    if (v <= 0) {
      return a.replayMs();
    }
    double k = slope(a, b);
    if (Math.abs(k) < 1e-12) {
      return a.replayMs() + v * a.speed();
    }
    // s(x) = s0 + k (x - x0); v = ln(s(x) / s0) / k  =>  x = x0 + s0 (e^(k v) - 1) / k
    return a.replayMs() + a.speed() * Math.expm1(k * v) / k;
  }

  /** Video ms from point a to replay time x, with the speed going in a line from a to b. */
  private static double piece(Point a, Point b, double x) {
    double dx = x - a.replayMs();
    double k = slope(a, b);
    if (Math.abs(k) < 1e-12) {
      return dx / a.speed();
    }
    return Math.log1p(k * dx / a.speed()) / k;
  }

  private static double slope(Point a, Point b) {
    long span = b.replayMs() - a.replayMs();
    return span <= 0 ? 0 : (b.speed() - a.speed()) / span;
  }

  /** The last point at or before x: -1 before the first. */
  private int segment(double x) {
    int lo = 0;
    int hi = points.size() - 1;
    int best = -1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      if (points.get(mid).replayMs() <= x) {
        best = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return best;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof SpeedCurve s && s.points.equals(points);
  }

  @Override
  public int hashCode() {
    return points.hashCode();
  }

  @Override
  public String toString() {
    return "SpeedCurve" + points;
  }
}
