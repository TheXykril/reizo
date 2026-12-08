/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SpeedCurveTest {
  @Test
  void constantSpeedScalesTheClip() {
    Sequence half =
        Sequence.of(List.of(new Sequence.Clip(1000, 3000, null, SpeedCurve.constant(0.5))));
    assertEquals(4000, half.durationMs(), "half speed: twice as long");
    assertEquals(2000, half.toReplay(2000));
    assertEquals(2000, half.toVideo(2000));
    Sequence lapse =
        Sequence.of(List.of(new Sequence.Clip(0, 10_000, null, SpeedCurve.constant(10))));
    assertEquals(1000, lapse.durationMs(), "time-lapse of 10");
    assertEquals(5000, lapse.toReplay(500));
  }

  @Test
  void rampIntegratesExactlyAndInvertsBack() {
    SpeedCurve ramp =
        SpeedCurve.of(
            List.of(
                new SpeedCurve.Point(1000, 1),
                new SpeedCurve.Point(2000, 0.2),
                new SpeedCurve.Point(3000, 1)));
    // 1 -> 0.2 over 1000 ms: integral of dx / (1 - 0.0008 x) = ln(5) / 0.0008
    double down = Math.log(5) / 0.0008;
    assertEquals(down, ramp.videoBetween(1000, 2000), 1e-6);
    assertEquals(500 + 2 * down + 500, ramp.videoBetween(500, 3500), 1e-6);
    for (double x = 0; x <= 4000; x += 137) {
      double v = ramp.videoBetween(0, x);
      assertEquals(x, ramp.replayAfter(0, v), 1e-6);
    }
    assertEquals(0.6, ramp.speedAt(1500), 1e-9);
  }

  @Test
  void splitKeepsTheRampOnItsMoment() {
    SpeedCurve ramp =
        SpeedCurve.of(List.of(new SpeedCurve.Point(0, 1), new SpeedCurve.Point(4000, 0.25)));
    Sequence seq = Sequence.of(List.of(new Sequence.Clip(0, 4000, null, ramp)));
    long total = seq.durationMs();
    Sequence cut = seq.split(total / 2);
    assertEquals(2, cut.size());
    assertEquals(total, cut.durationMs(), 2);
    assertEquals(ramp, cut.clip(1).speed());
  }

  @Test
  void videoTimeRunsForwardThroughAClip() {
    SpeedCurve ramp =
        SpeedCurve.of(List.of(new SpeedCurve.Point(0, 2), new SpeedCurve.Point(5000, 0.1)));
    Sequence seq = Sequence.of(List.of(new Sequence.Clip(0, 5000, null, ramp)));
    long last = -1;
    for (long v = 0; v <= seq.durationMs(); v += 50) {
      long r = seq.toReplay(v);
      assertTrue(r >= last, "replay time never runs back");
      last = r;
    }
    assertEquals(5000, seq.toReplay(seq.durationMs()));
  }

  @Test
  void normalCurvesCollapse() {
    assertTrue(SpeedCurve.of(List.of(new SpeedCurve.Point(500, 1))).isNormal());
    assertEquals(SpeedCurve.MIN, SpeedCurve.constant(0).points().get(0).speed());
  }

  @Test
  void perClipSpeedsBecomeOneCurveThatPlaysTheSame() {
    // The owner's project: a slow clip split out of the middle (ADR 0029 per-clip speed).
    Sequence old =
        Sequence.of(
            List.of(
                new Sequence.Clip(0, 29017, null, SpeedCurve.NORMAL),
                new Sequence.Clip(29017, 35139, null, SpeedCurve.constant(0.25)),
                new Sequence.Clip(35139, 55904, null, SpeedCurve.NORMAL)));
    SpeedCurve shared = old.sharedSpeed();
    assertEquals(4, shared.points().size(), shared.toString());
    Sequence now = old.withSpeed(shared);
    for (int i = 0; i < 3; i++) {
      assertEquals(old.clip(i).videoMs(), now.clip(i).videoMs(), 2, "clip " + i);
      assertEquals(shared, now.clip(i).speed());
    }
    assertEquals(0.25, shared.speedAt(30_000), 1e-9);
    assertEquals(1, shared.speedAt(10_000), 1e-9);
    assertEquals(1, shared.speedAt(40_000), 1e-9);
    // Already shared: unchanged.
    assertEquals(shared, now.sharedSpeed());
    assertEquals(SpeedCurve.NORMAL, Sequence.of(0, 1000).sharedSpeed());
  }
}
