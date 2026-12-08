/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The clips of an edited video, in play order (ADR 0016). Each clip is a replay range {@code [inMs,
 * outMs)}; clips never overlap in replay time, so every moment of the replay appears at most once
 * in the video. Video time runs through the clips one after another. Immutable: edits return a new
 * sequence.
 */
public final class Sequence {
  /** Shortest clip an edit may leave, in ms. */
  public static final long MIN_CLIP_MS = 100;

  /** One clip: a range of the replay, played at its {@link SpeedCurve} (ADR 0029). */
  public record Clip(long inMs, long outMs, Transition transition, SpeedCurve speed) {
    public Clip {
      if (inMs < 0 || outMs <= inMs) {
        throw new IllegalArgumentException("bad clip " + inMs + ".." + outMs);
      }
      transition = transition == null ? Transition.CUT : transition;
      speed = speed == null ? SpeedCurve.NORMAL : speed;
    }

    /** A clip at normal speed. */
    public Clip(long inMs, long outMs, Transition transition) {
      this(inMs, outMs, transition, SpeedCurve.NORMAL);
    }

    /** A clip that starts with a cut. */
    public Clip(long inMs, long outMs) {
      this(inMs, outMs, Transition.CUT);
    }

    /** The same range with another transition in. */
    public Clip withTransition(Transition t) {
      return new Clip(inMs, outMs, t, speed);
    }

    /** The same range at another speed. */
    public Clip withSpeed(SpeedCurve s) {
      return new Clip(inMs, outMs, transition, s);
    }

    /** The other range, keeping the transition and speed. */
    Clip range(long in, long out) {
      return new Clip(in, out, transition, speed);
    }

    /** Length of the replay range. */
    public long lengthMs() {
      return outMs - inMs;
    }

    /** Length in the video: the replay range at the clip's speed. */
    public long videoMs() {
      return speed.isNormal()
          ? lengthMs()
          : Math.max(1, Math.round(speed.videoBetween(inMs, outMs)));
    }

    /** The replay time {@code intoMs} of video into the clip (clamped to the clip). */
    public long replayAt(long intoMs) {
      long into = Math.max(0, Math.min(intoMs, videoMs()));
      if (speed.isNormal()) {
        return inMs + into;
      }
      return Math.max(inMs, Math.min(outMs, Math.round(speed.replayAfter(inMs, into))));
    }

    /** Video ms into the clip at a replay time. */
    public long videoInto(long replayMs) {
      return speed.isNormal() ? replayMs - inMs : Math.round(speed.videoBetween(inMs, replayMs));
    }

    boolean overlaps(Clip o) {
      return inMs < o.outMs && o.inMs < outMs;
    }
  }

  private static final Sequence EMPTY = new Sequence(List.of());

  private final List<Clip> clips;

  private Sequence(List<Clip> clips) {
    this.clips = List.copyOf(clips);
  }

  public static Sequence empty() {
    return EMPTY;
  }

  /** One clip over a replay range. */
  public static Sequence of(long inMs, long outMs) {
    return new Sequence(List.of(new Clip(inMs, outMs)));
  }

  /**
   * A sequence from stored clips. Invalid clips and clips overlapping an earlier one are dropped,
   * so a damaged project still opens.
   */
  public static Sequence of(List<Clip> clips) {
    List<Clip> kept = new ArrayList<>();
    for (Clip c : clips) {
      if (c != null && kept.stream().noneMatch(c::overlaps)) {
        kept.add(c);
      }
    }
    return new Sequence(kept);
  }

  public boolean isEmpty() {
    return clips.isEmpty();
  }

  public List<Clip> clips() {
    return clips;
  }

  public int size() {
    return clips.size();
  }

  public Clip clip(int index) {
    return clips.get(index);
  }

  /** Length of the edited video. */
  public long durationMs() {
    long d = 0;
    for (Clip c : clips) {
      d += c.videoMs();
    }
    return d;
  }

  /** Video time where clip {@code index} starts. */
  public long startOf(int index) {
    long t = 0;
    for (int i = 0; i < index; i++) {
      t += clips.get(i).videoMs();
    }
    return t;
  }

  /** The clip playing at a video time (the last clip at or past the end), or -1 when empty. */
  public int indexAt(long videoMs) {
    long t = 0;
    for (int i = 0; i < clips.size(); i++) {
      long next = t + clips.get(i).videoMs();
      if (videoMs < next) {
        return i;
      }
      t = next;
    }
    return clips.size() - 1;
  }

  /** The replay time shown at a video time (clamped to the video). */
  public long toReplay(long videoMs) {
    if (clips.isEmpty()) {
      return Math.max(0, videoMs);
    }
    int i = indexAt(Math.max(0, videoMs));
    Clip c = clips.get(i);
    long into = Math.max(0, videoMs) - startOf(i);
    return c.replayAt(into);
  }

  /** The clip that shows a replay time, or -1 when that moment was cut out. */
  public int clipOfReplay(long replayMs) {
    for (int i = 0; i < clips.size(); i++) {
      Clip c = clips.get(i);
      if (replayMs >= c.inMs && replayMs < c.outMs) {
        return i;
      }
    }
    return -1;
  }

  /**
   * The video time that shows a replay time, or -1 when that moment was cut out. The end of a clip
   * maps to the end of that clip in the video.
   */
  public long toVideo(long replayMs) {
    if (clips.isEmpty()) {
      return replayMs;
    }
    int i = clipOfReplay(replayMs);
    if (i < 0) {
      for (int j = 0; j < clips.size(); j++) {
        if (clips.get(j).outMs == replayMs) {
          return startOf(j) + clips.get(j).videoMs();
        }
      }
      return -1;
    }
    return startOf(i) + clips.get(i).videoInto(replayMs);
  }

  /**
   * Splits the clip at a video time in two. Unchanged when the cut is closer than {@link
   * #MIN_CLIP_MS} to the clip's ends.
   */
  public Sequence split(long videoMs) {
    if (clips.isEmpty()) {
      return this;
    }
    int i = indexAt(videoMs);
    Clip c = clips.get(i);
    long at = c.replayAt(videoMs - startOf(i));
    if (at - c.inMs < MIN_CLIP_MS || c.outMs - at < MIN_CLIP_MS) {
      return this;
    }
    List<Clip> next = new ArrayList<>(clips);
    next.set(i, c.range(c.inMs, at));
    next.add(i + 1, new Clip(at, c.outMs, Transition.CUT, c.speed));
    return new Sequence(next);
  }

  /** Removes a clip; the clips after it move up. */
  public Sequence delete(int index) {
    if (index < 0 || index >= clips.size() || clips.size() == 1) {
      return this;
    }
    List<Clip> next = new ArrayList<>(clips);
    next.remove(index);
    return new Sequence(next);
  }

  /** Moves a clip to another position in the play order. */
  public Sequence move(int from, int to) {
    if (from < 0 || from >= clips.size()) {
      return this;
    }
    to = Math.max(0, Math.min(clips.size() - 1, to));
    if (from == to) {
      return this;
    }
    List<Clip> next = new ArrayList<>(clips);
    Clip c = next.remove(from);
    next.add(to, c);
    return new Sequence(next);
  }

  /**
   * Sets a clip's replay start, kept inside {@code [0, outMs - MIN_CLIP_MS]} and clear of the other
   * clips' ranges.
   */
  public Sequence trimStart(int index, long inMs) {
    Clip c = clips.get(index);
    long low = 0;
    for (Clip o : clips) {
      if (o != c && o.outMs <= c.inMs) {
        low = Math.max(low, o.outMs);
      }
    }
    long in = Math.max(low, Math.min(inMs, c.outMs - MIN_CLIP_MS));
    return replace(index, c.range(in, c.outMs));
  }

  /**
   * Sets a clip's replay end, kept inside {@code [inMs + MIN_CLIP_MS, replayDurationMs]} and clear
   * of the other clips' ranges.
   */
  public Sequence trimEnd(int index, long outMs, long replayDurationMs) {
    Clip c = clips.get(index);
    long high = replayDurationMs;
    for (Clip o : clips) {
      if (o != c && o.inMs >= c.outMs) {
        high = Math.min(high, o.inMs);
      }
    }
    long out = Math.min(high, Math.max(outMs, c.inMs + MIN_CLIP_MS));
    return replace(index, c.range(c.inMs, out));
  }

  /**
   * Sets the transition into clip {@code index} (the first clip has none). Its length is kept
   * within both clips it joins.
   */
  public Sequence setTransition(int index, Transition t) {
    if (index <= 0 || index >= clips.size()) {
      return this;
    }
    Clip c = clips.get(index);
    long room = Math.min(c.videoMs(), clips.get(index - 1).videoMs());
    Transition fitted = t == null ? Transition.CUT : t.withDuration(Math.min(t.durationMs(), room));
    return replace(index, c.withTransition(fitted));
  }

  /** Plays clip {@code index} at another speed (ADR 0029). */
  public Sequence setSpeed(int index, SpeedCurve speed) {
    if (index < 0 || index >= clips.size()) {
      return this;
    }
    return replace(index, clips.get(index).withSpeed(speed));
  }

  /**
   * Every clip at one speed curve (ADR 0043): speed keyframes belong to the replay's moments, not
   * to clips, so all clips share them.
   */
  public Sequence withSpeed(SpeedCurve speed) {
    SpeedCurve s = speed == null ? SpeedCurve.NORMAL : speed;
    boolean same = true;
    for (Clip c : clips) {
      same &= c.speed.equals(s);
    }
    if (same) {
      return this;
    }
    List<Clip> next = new ArrayList<>(clips.size());
    for (Clip c : clips) {
      next.add(c.withSpeed(s));
    }
    return of(next);
  }

  /**
   * One speed curve for the whole replay that plays every clip as its own curve did (ADR 0043): for
   * projects made when each clip had its own speed (ADR 0029). Where all clips share a curve it is
   * returned as is. Clips that overlap in replay time take the later clip's speed there.
   */
  public SpeedCurve sharedSpeed() {
    if (clips.isEmpty()) {
      return SpeedCurve.NORMAL;
    }
    SpeedCurve first = clips.get(0).speed;
    boolean same = true;
    boolean anySpeed = false;
    for (Clip c : clips) {
      same &= c.speed.equals(first);
      anySpeed |= !c.speed.isNormal();
    }
    if (same || !anySpeed) {
      return first;
    }
    List<Clip> byTime = new ArrayList<>(clips);
    byTime.sort(Comparator.comparingLong(Clip::inMs));
    List<SpeedCurve.Point> points = new ArrayList<>();
    for (Clip c : byTime) {
      long last = Math.max(c.inMs, c.outMs - 1);
      points.removeIf(p -> p.replayMs() >= c.inMs && p.replayMs() <= last);
      points.add(new SpeedCurve.Point(c.inMs, c.speed.speedAt(c.inMs)));
      for (SpeedCurve.Point p : c.speed.points()) {
        if (p.replayMs() > c.inMs && p.replayMs() < last) {
          points.add(p);
        } else if (p.replayMs() == c.inMs && p.hold() != null) {
          points.set(points.size() - 1, p);
        }
      }
      if (last > c.inMs) {
        points.add(new SpeedCurve.Point(last, c.speed.speedAt(last)));
      }
    }
    points.sort(Comparator.comparingLong(SpeedCurve.Point::replayMs));
    // Leave out points that change nothing: the same speed as both neighbours, and no freeze.
    List<SpeedCurve.Point> kept = new ArrayList<>();
    for (int i = 0; i < points.size(); i++) {
      SpeedCurve.Point p = points.get(i);
      double before = i > 0 ? points.get(i - 1).speed() : p.speed();
      double after = i + 1 < points.size() ? points.get(i + 1).speed() : p.speed();
      boolean flat = Math.abs(before - p.speed()) < 1e-9 && Math.abs(after - p.speed()) < 1e-9;
      if (!flat || p.hold() != null) {
        kept.add(p);
      }
    }
    return SpeedCurve.of(kept);
  }

  /** The transition into clip {@code index}; a cut for the first clip. */
  public Transition transitionInto(int index) {
    if (index <= 0 || index >= clips.size()) {
      return Transition.CUT;
    }
    return clips.get(index).transition;
  }

  /**
   * How far a dip transition covers the picture at a video time: 0 (clear) to 1 (all colour), and
   * which kind; null when no dip is active.
   */
  public Dip dipAt(long videoMs) {
    for (int i = 1; i < clips.size(); i++) {
      Transition t = clips.get(i).transition;
      if (!t.kind().isDip()) {
        continue;
      }
      float a = t.dipAmount(startOf(i), videoMs);
      if (a > 0) {
        return new Dip(t.kind(), a);
      }
    }
    return null;
  }

  /** A dip at one moment: its kind and how much it covers. */
  public record Dip(Transition.Kind kind, float amount) {}

  private Sequence replace(int index, Clip clip) {
    List<Clip> next = new ArrayList<>(clips);
    next.set(index, clip);
    return new Sequence(next);
  }

  /** Clips in replay order (for drawing what was cut out). */
  public List<Clip> byReplayTime() {
    List<Clip> sorted = new ArrayList<>(clips);
    sorted.sort(Comparator.comparingLong(Clip::inMs));
    return sorted;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof Sequence s && s.clips.equals(clips);
  }

  @Override
  public int hashCode() {
    return clips.hashCode();
  }

  @Override
  public String toString() {
    return "Sequence" + clips;
  }
}
