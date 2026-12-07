/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import java.util.Arrays;

/**
 * Cutting to the music's beat (ADR 0033): beats in video time, and moving the cuts between clips
 * onto them.
 */
public final class BeatCuts {
  private BeatCuts() {}

  /**
   * The beats of a music item in video time: each beat of the file that plays, moved by where the
   * item starts and where in the file it starts playing.
   *
   * @param fileBeats beats in the file, ascending
   * @param startMs where the music starts in the video
   * @param trimMs where in the file it starts playing
   * @param playedMs how long it plays in the video
   */
  public static long[] inVideo(long[] fileBeats, long startMs, long trimMs, long playedMs) {
    long[] out = new long[fileBeats.length];
    int n = 0;
    for (long b : fileBeats) {
      long into = b - trimMs;
      if (into >= 0 && into <= playedMs) {
        out[n++] = startMs + into;
      }
    }
    return Arrays.copyOf(out, n);
  }

  /** The beat nearest a time within {@code reachMs}, or -1 for none. */
  public static long nearest(long[] beats, long videoMs, long reachMs) {
    long best = -1;
    long bestDistance = Long.MAX_VALUE;
    for (long b : beats) {
      long d = Math.abs(b - videoMs);
      if (d <= reachMs && d < bestDistance) {
        best = b;
        bestDistance = d;
      }
    }
    return best;
  }

  /**
   * Moves every cut between clips onto the nearest beat within {@code reachMs}, by lengthening or
   * shortening the clip before it; later clips move along. A cut that cannot reach its beat (the
   * clip has no more recording, or would get too short) stays where it is.
   */
  public static Sequence snapCuts(Sequence seq, long[] beats, long reachMs, long replayDurationMs) {
    Sequence s = seq;
    for (int i = 1; i < s.size(); i++) {
      long cut = s.startOf(i);
      long beat = nearest(beats, cut, reachMs);
      if (beat < 0 || beat == cut) {
        continue;
      }
      Sequence.Clip before = s.clip(i - 1);
      long wantVideo = before.videoMs() + (beat - cut);
      if (wantVideo < Sequence.MIN_CLIP_MS) {
        continue;
      }
      long out = outFor(before, wantVideo);
      Sequence moved = s.trimEnd(i - 1, out, replayDurationMs);
      if (Math.abs(moved.startOf(i) - beat) < Math.abs(cut - beat)) {
        s = moved;
      }
    }
    return s;
  }

  /** The replay end that gives a clip a video length, at its speed. */
  private static long outFor(Sequence.Clip c, long videoMs) {
    if (c.speed().isNormal()) {
      return c.inMs() + videoMs;
    }
    return Math.round(c.speed().replayAfter(c.inMs(), videoMs));
  }
}
