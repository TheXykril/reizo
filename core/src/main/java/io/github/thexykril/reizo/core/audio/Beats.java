/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.audio;

import java.util.Arrays;

/**
 * The beat of a piece of music (ADR 0033): its tempo and the time of each beat in the file, found
 * from how the loudness rises (onsets). Good enough for music with a steady beat; a free-tempo
 * piece gets a best guess.
 *
 * @param bpm beats per minute; 0 when no beat was found
 * @param beatsMs time of each beat in the file, ascending
 */
public record Beats(double bpm, long[] beatsMs) {
  public static final Beats NONE = new Beats(0, new long[0]);

  /** Analysis step: one onset value per 10 ms. */
  static final int HOP_MS = 10;

  private static final double MIN_BPM = 70;
  private static final double MAX_BPM = 180;

  public Beats {
    beatsMs = beatsMs == null ? new long[0] : beatsMs.clone();
  }

  @Override
  public long[] beatsMs() {
    return beatsMs.clone();
  }

  public boolean isEmpty() {
    return beatsMs.length == 0;
  }

  /** Length of one beat in ms; 0 when there is no beat. */
  public long beatMs() {
    return bpm <= 0 ? 0 : Math.round(60_000 / bpm);
  }

  /** Finds the beat of interleaved stereo samples at a sample rate. */
  public static Beats of(float[] stereo, int sampleRate) {
    if (stereo == null || sampleRate <= 0) {
      return NONE;
    }
    int hop = sampleRate * HOP_MS / 1000;
    int frames = stereo.length / 2;
    int n = frames / hop;
    if (n < 400) {
      // Under 4 seconds: too short to tell a beat.
      return NONE;
    }
    // Onset strength: how much the (log) loudness of each 10 ms step rises over the last ones.
    // Low frequencies carry the beat; a simple low-pass gives them more weight.
    double[] energy = new double[n];
    double low = 0;
    for (int i = 0; i < n; i++) {
      double e = 0;
      double el = 0;
      for (int j = i * hop; j < (i + 1) * hop; j++) {
        double m = (stereo[2 * j] + stereo[2 * j + 1]) * 0.5;
        low += (m - low) * 0.05;
        e += m * m;
        el += low * low;
      }
      energy[i] = Math.log1p(1000 * (e + 4 * el) / hop);
    }
    double[] onset = new double[n];
    for (int i = 1; i < n; i++) {
      double before = energy[i - 1];
      if (i > 1) {
        before = Math.max(before, energy[i - 2]);
      }
      onset[i] = Math.max(0, energy[i] - before);
    }
    // Remove a moving average so loud passages do not swamp quiet ones.
    double[] env = new double[n];
    int w = 50;
    double sum = 0;
    for (int i = 0; i < n; i++) {
      sum += onset[i];
      if (i >= w) {
        sum -= onset[i - w];
      }
      env[i] = Math.max(0, onset[i] - sum / Math.min(i + 1, w));
    }
    // Tempo: the lag whose autocorrelation is strongest, leaning towards 120 BPM.
    int minLag = (int) Math.floor(60_000 / MAX_BPM / HOP_MS);
    int maxLag = (int) Math.ceil(60_000 / MIN_BPM / HOP_MS);
    double best = 0;
    int bestLag = 0;
    double[] score = new double[maxLag + 2];
    for (int lag = minLag; lag <= maxLag + 1; lag++) {
      double s = 0;
      for (int i = lag; i < n; i++) {
        s += env[i] * env[i - lag];
      }
      score[lag] = s / (n - lag);
    }
    for (int lag = minLag; lag <= maxLag; lag++) {
      double bpm = 60_000.0 / (lag * HOP_MS);
      double octave = Math.log(bpm / 120) / Math.log(2);
      double s = score[lag] * Math.exp(-0.5 * octave * octave / 0.5);
      if (s > best) {
        best = s;
        bestLag = lag;
      }
    }
    if (bestLag == 0 || best <= 0) {
      return NONE;
    }
    // A finer period from the neighbouring lags (parabola through the three scores).
    double period = bestLag;
    double a = score[bestLag - 1];
    double b = score[bestLag];
    double c = score[bestLag + 1];
    double d = a - 2 * b + c;
    if (d < 0) {
      period += Math.max(-0.5, Math.min(0.5, 0.5 * (a - c) / d));
    }
    // Phase: where a comb of that period collects the most onset strength.
    double bestPhase = 0;
    double phaseScore = -1;
    for (int p = 0; p < bestLag; p++) {
      double s = 0;
      for (double t = p; t < n; t += period) {
        int i = (int) Math.round(t);
        if (i < n) {
          s += env[i];
        }
      }
      if (s > phaseScore) {
        phaseScore = s;
        bestPhase = p;
      }
    }
    // Each beat moves to the strongest onset within 30 ms of the grid, which follows small drifts.
    long[] beats = new long[(int) ((n - bestPhase) / period) + 1];
    int count = 0;
    double drift = 0;
    for (double t = bestPhase; t + drift < n; t += period) {
      int at = (int) Math.round(t + drift);
      int pick = at;
      double strongest = 0;
      for (int i = Math.max(0, at - 3); i <= Math.min(n - 1, at + 3); i++) {
        if (env[i] > strongest) {
          strongest = env[i];
          pick = i;
        }
      }
      drift += (pick - at) * 0.25;
      beats[count++] = (long) pick * HOP_MS;
    }
    return new Beats(60_000.0 / (period * HOP_MS), Arrays.copyOf(beats, count));
  }

  /** The beat nearest a time in the file, or -1 when there are none. */
  public long nearest(long fileMs) {
    if (beatsMs.length == 0) {
      return -1;
    }
    int i = Arrays.binarySearch(beatsMs, fileMs);
    if (i >= 0) {
      return beatsMs[i];
    }
    int after = -i - 1;
    if (after == 0) {
      return beatsMs[0];
    }
    if (after >= beatsMs.length) {
      return beatsMs[beatsMs.length - 1];
    }
    long x = beatsMs[after - 1];
    long y = beatsMs[after];
    return fileMs - x <= y - fileMs ? x : y;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof Beats other && bpm == other.bpm && Arrays.equals(beatsMs, other.beatsMs);
  }

  @Override
  public int hashCode() {
    return Double.hashCode(bpm) * 31 + Arrays.hashCode(beatsMs);
  }
}
