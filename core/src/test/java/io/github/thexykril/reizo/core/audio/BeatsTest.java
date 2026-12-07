/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BeatsTest {
  private static final int RATE = 48_000;

  /** A kick drum (decaying 60 Hz thump) every beat from {@code firstMs}, over quiet noise. */
  private static float[] kicks(double bpm, long firstMs, int seconds) {
    float[] s = new float[RATE * seconds * 2];
    java.util.Random r = new java.util.Random(7);
    double beat = 60.0 / bpm * RATE;
    for (int i = 0; i < s.length / 2; i++) {
      double v = (r.nextDouble() - 0.5) * 0.02;
      double since = i - firstMs / 1000.0 * RATE;
      if (since >= 0) {
        double into = since % beat;
        v += Math.sin(2 * Math.PI * 60 * into / RATE) * Math.exp(-into / (RATE * 0.06)) * 0.8;
      }
      s[2 * i] = (float) v;
      s[2 * i + 1] = (float) v;
    }
    return s;
  }

  @Test
  void findsTempoAndPhase() {
    Beats b = Beats.of(kicks(128, 250, 20), RATE);
    assertEquals(128, b.bpm(), 1.5);
    long[] beats = b.beatsMs();
    assertTrue(beats.length > 30, "beats: " + beats.length);
    double step = 60_000 / 128.0;
    for (long t : beats) {
      double off = (t - 250) % step;
      double dist = Math.min(off, step - off);
      assertTrue(dist <= 30, "beat at " + t + " is " + dist + " ms off the grid");
    }
  }

  @Test
  void slowerTempo() {
    Beats b = Beats.of(kicks(90, 0, 20), RATE);
    assertEquals(90, b.bpm(), 1.5);
  }

  @Test
  void silenceAndShortSoundsHaveNoBeat() {
    assertTrue(Beats.of(new float[RATE * 2 * 2], RATE).isEmpty());
    assertTrue(Beats.of(new float[RATE * 2 * 10], RATE).isEmpty());
  }

  @Test
  void nearestBeat() {
    Beats b = new Beats(120, new long[] {0, 500, 1000});
    assertEquals(500, b.nearest(620));
    assertEquals(1000, b.nearest(800));
    assertEquals(0, b.nearest(-50));
    assertEquals(1000, b.nearest(5000));
  }
}
