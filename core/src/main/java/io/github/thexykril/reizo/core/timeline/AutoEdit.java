/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Builds a first cut from a recording's highlights (ADR 0034): the busiest stretches, each a few
 * seconds around its peak, in recording order, until the wanted length is reached. Without any
 * highlight it spreads even clips over the recording.
 */
public final class AutoEdit {
  /** Score bins: one per 250 ms. */
  static final int BIN_MS = 250;

  /** Shortest and longest clip. */
  public static final long MIN_CLIP_MS = 2000;

  public static final long MAX_CLIP_MS = 9000;

  /** Lead-in before a peak and run-out after it. */
  static final long LEAD_MS = 2000;

  static final long TAIL_MS = 1800;

  /** Recording time kept between two picked stretches. */
  static final long GAP_MS = 1000;

  private AutoEdit() {}

  /**
   * The clips of a first cut, in recording order.
   *
   * @param moments the highlights, any order
   * @param startMs where the recording's world starts (no clip before it)
   * @param durationMs the recording's length
   * @param targetMs the wanted video length (clips stop being added past it)
   */
  public static List<Sequence.Clip> plan(
      List<Highlights.Moment> moments, long startMs, long durationMs, long targetMs) {
    long start = Math.max(0, startMs);
    long length = durationMs - start;
    if (length < MIN_CLIP_MS) {
      return List.of();
    }
    long target = Math.max(MIN_CLIP_MS, Math.min(targetMs, length));
    if (target >= length) {
      return List.of(new Sequence.Clip(start, durationMs));
    }
    int bins = (int) (length / BIN_MS) + 1;
    double[] score = score(moments, start, bins);
    double peak = 0;
    for (double s : score) {
      peak = Math.max(peak, s);
    }
    List<long[]> picked = new ArrayList<>();
    long total = 0;
    if (peak > 0) {
      boolean[] used = new boolean[bins];
      while (total < target) {
        int best = -1;
        for (int i = 0; i < bins; i++) {
          if (!used[i] && (best < 0 || score[i] > score[best])) {
            best = i;
          }
        }
        if (best < 0 || score[best] < peak * 0.12) {
          break;
        }
        // Grow round the peak while the action goes on, within the clip limits.
        int lo = best;
        int hi = best;
        while (lo > 0
            && !used[lo - 1]
            && score[lo - 1] > score[best] * 0.35
            && (hi - lo + 1) * BIN_MS < MAX_CLIP_MS - LEAD_MS - TAIL_MS) {
          lo--;
        }
        while (hi + 1 < bins
            && !used[hi + 1]
            && score[hi + 1] > score[best] * 0.35
            && (hi - lo + 1) * BIN_MS < MAX_CLIP_MS - LEAD_MS - TAIL_MS) {
          hi++;
        }
        long a = Math.max(start, start + (long) lo * BIN_MS - LEAD_MS);
        long b = Math.min(durationMs, start + (long) (hi + 1) * BIN_MS + TAIL_MS);
        if (b - a < MIN_CLIP_MS) {
          b = Math.min(durationMs, a + MIN_CLIP_MS);
          a = Math.max(start, b - MIN_CLIP_MS);
        }
        // No longer than what is left of the wanted length (with a second to spare), round the
        // peak: a short first cut is not one long clip.
        long cap = Math.max(MIN_CLIP_MS, target - total + 1000);
        if (b - a > cap) {
          long centre = start + (long) best * BIN_MS + BIN_MS / 2;
          a = Math.max(a, Math.min(centre - cap / 2, b - cap));
          b = a + cap;
        }
        // Keep clear of what is picked already.
        for (long[] p : picked) {
          if (a < p[1] + GAP_MS && b > p[0] - GAP_MS) {
            if (a >= p[0]) {
              a = p[1] + GAP_MS;
            } else {
              b = p[0] - GAP_MS;
            }
          }
        }
        int from = (int) Math.max(0, (a - LEAD_MS - start) / BIN_MS);
        int to = (int) Math.min(bins - 1, (b + TAIL_MS - start) / BIN_MS);
        for (int i = Math.min(from, lo); i <= Math.max(to, hi); i++) {
          used[i] = true;
        }
        if (b - a >= MIN_CLIP_MS) {
          picked.add(new long[] {a, b});
          total += b - a;
        }
      }
    }
    if (picked.isEmpty()) {
      // Nothing stands out: even clips spread over the recording.
      int count = (int) Math.max(1, Math.min(12, target / 4000));
      long each = Math.max(MIN_CLIP_MS, Math.min(MAX_CLIP_MS, target / count));
      for (int i = 0; i < count; i++) {
        long centre = start + length * (2L * i + 1) / (2L * count);
        long a = Math.max(start, centre - each / 2);
        picked.add(new long[] {a, Math.min(durationMs, a + each)});
      }
    }
    picked.sort(Comparator.comparingLong(p -> p[0]));
    List<Sequence.Clip> clips = new ArrayList<>();
    for (long[] p : picked) {
      clips.add(new Sequence.Clip(p[0], p[1]));
    }
    return clips;
  }

  /** Highlight weight spread over time (a 1.5 s bell round each moment). */
  static double[] score(List<Highlights.Moment> moments, long start, int bins) {
    double[] score = new double[bins];
    int reach = 3000 / BIN_MS;
    double sigma = 1500.0 / BIN_MS;
    for (Highlights.Moment m : moments) {
      int c = (int) ((m.timeMs() - start) / BIN_MS);
      for (int i = Math.max(0, c - reach); i <= Math.min(bins - 1, c + reach); i++) {
        double d = (i - c) / sigma;
        score[i] += m.weight() * Math.exp(-0.5 * d * d);
      }
    }
    return score;
  }
}
