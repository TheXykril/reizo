/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The camera track (ADR 0025): shots in replay time order that never overlap. Immutable; every edit
 * returns a new track. Where no shot covers a time, the camera path films it when it has keyframes,
 * otherwise the live camera.
 */
public final class CameraShots {
  private static final CameraShots EMPTY = new CameraShots(List.of());

  private final List<CameraShot> shots;

  private CameraShots(List<CameraShot> shots) {
    this.shots = List.copyOf(shots);
  }

  public static CameraShots empty() {
    return EMPTY;
  }

  /**
   * A track from shots in any order. Later shots win where they overlap earlier ones, as if each
   * were {@link #place placed} in turn.
   */
  public static CameraShots of(List<CameraShot> shots) {
    CameraShots track = EMPTY;
    for (CameraShot s : shots) {
      track = track.place(s);
    }
    return track;
  }

  public List<CameraShot> shots() {
    return shots;
  }

  public int size() {
    return shots.size();
  }

  public boolean isEmpty() {
    return shots.isEmpty();
  }

  public CameraShot get(int index) {
    return shots.get(index);
  }

  /** The shot filming replay time {@code timeMs}, or null for none. */
  public CameraShot at(long timeMs) {
    int i = indexAt(timeMs);
    return i < 0 ? null : shots.get(i);
  }

  /** The index of the shot filming {@code timeMs}, or -1. */
  public int indexAt(long timeMs) {
    int lo = 0;
    int hi = shots.size() - 1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      CameraShot s = shots.get(mid);
      if (timeMs < s.startMs()) {
        hi = mid - 1;
      } else if (timeMs >= s.endMs()) {
        lo = mid + 1;
      } else {
        return mid;
      }
    }
    return -1;
  }

  /**
   * Adds a shot over whatever was there: shots it overlaps are cut back, split around it, or
   * dropped when less than {@link CameraShot#MIN_MS} of them would remain.
   */
  public CameraShots place(CameraShot shot) {
    List<CameraShot> out = new ArrayList<>(shots.size() + 2);
    for (CameraShot s : shots) {
      if (s.endMs() <= shot.startMs() || s.startMs() >= shot.endMs()) {
        out.add(s);
        continue;
      }
      boolean rest = s.endMs() - shot.endMs() >= CameraShot.MIN_MS;
      if (shot.startMs() - s.startMs() >= CameraShot.MIN_MS) {
        // Split around the new shot, the glide stays with the piece that keeps the old end.
        CameraShot before = s.withTiming(s.startMs(), shot.startMs());
        out.add(rest ? before.withSmoothOut(0) : before);
      }
      if (rest) {
        out.add(s.withTiming(shot.endMs(), s.endMs()));
      }
    }
    out.add(shot);
    out.sort(Comparator.comparingLong(CameraShot::startMs));
    return new CameraShots(out);
  }

  /** Without the shot at {@code index}. */
  public CameraShots remove(int index) {
    List<CameraShot> out = new ArrayList<>(shots);
    out.remove(index);
    return new CameraShots(out);
  }

  /**
   * The shot at {@code index} replaced: its neighbours give way where the new one overlaps them.
   */
  public CameraShots replace(int index, CameraShot shot) {
    return remove(index).place(shot);
  }

  /**
   * Moves the shot at {@code index} by {@code deltaMs}, kept inside 0..{@code durationMs} and
   * stopped at its neighbours instead of covering them.
   */
  public CameraShots move(int index, long deltaMs, long durationMs) {
    CameraShot s = shots.get(index);
    long min = index == 0 ? 0 : shots.get(index - 1).endMs();
    long max = index + 1 < shots.size() ? shots.get(index + 1).startMs() : durationMs;
    long len = s.lengthMs();
    if (max - min < len) {
      return this;
    }
    long start = Math.max(min, Math.min(max - len, s.startMs() + deltaMs));
    if (start == s.startMs()) {
      return this;
    }
    List<CameraShot> out = new ArrayList<>(shots);
    out.set(index, s.withTiming(start, start + len));
    return new CameraShots(out);
  }

  /**
   * Moves one edge of the shot at {@code index} to {@code timeMs}, keeping at least {@link
   * CameraShot#MIN_MS} and stopping at the neighbour on that side.
   */
  public CameraShots trim(int index, boolean startEdge, long timeMs, long durationMs) {
    CameraShot s = shots.get(index);
    CameraShot next;
    if (startEdge) {
      long min = index == 0 ? 0 : shots.get(index - 1).endMs();
      long start = Math.max(min, Math.min(s.endMs() - CameraShot.MIN_MS, timeMs));
      next = s.withTiming(start, s.endMs());
    } else {
      long max = index + 1 < shots.size() ? shots.get(index + 1).startMs() : durationMs;
      long end = Math.min(max, Math.max(s.startMs() + CameraShot.MIN_MS, timeMs));
      next = s.withTiming(s.startMs(), end);
    }
    if (next.equals(s)) {
      return this;
    }
    List<CameraShot> out = new ArrayList<>(shots);
    out.set(index, next);
    return new CameraShots(out);
  }

  /**
   * Splits the shot filming {@code timeMs} in two there. Unchanged when no shot films it or a piece
   * would be shorter than {@link CameraShot#MIN_MS}.
   */
  public CameraShots split(long timeMs) {
    int i = indexAt(timeMs);
    if (i < 0) {
      return this;
    }
    CameraShot s = shots.get(i);
    if (timeMs - s.startMs() < CameraShot.MIN_MS || s.endMs() - timeMs < CameraShot.MIN_MS) {
      return this;
    }
    List<CameraShot> out = new ArrayList<>(shots);
    out.set(i, s.withTiming(s.startMs(), timeMs).withSmoothOut(0));
    out.add(i + 1, s.withTiming(timeMs, s.endMs()));
    return new CameraShots(out);
  }

  /**
   * Where a new shot starting at {@code timeMs} fits: from there up to the next shot, at most
   * {@code lengthMs} long and not past {@code durationMs}. Inside a shot, the new one replaces the
   * rest of it. Returns {start, end}, or null when less than {@link CameraShot#MIN_MS} is free.
   */
  public long[] room(long timeMs, long lengthMs, long durationMs) {
    long start = Math.max(0, Math.min(timeMs, durationMs));
    long end = Math.min(durationMs, start + lengthMs);
    for (CameraShot s : shots) {
      if (s.startMs() > start && s.startMs() < end) {
        end = s.startMs();
      }
    }
    return end - start < CameraShot.MIN_MS ? null : new long[] {start, end};
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof CameraShots other && other.shots.equals(shots);
  }

  @Override
  public int hashCode() {
    return shots.hashCode();
  }

  @Override
  public String toString() {
    return "CameraShots" + shots;
  }
}
