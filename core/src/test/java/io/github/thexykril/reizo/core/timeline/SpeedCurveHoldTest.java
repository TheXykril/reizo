/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.project.Project;
import org.junit.jupiter.api.Test;

class SpeedCurveHoldTest {
  private static final SpeedCurve.Hold TWO_S = new SpeedCurve.Hold(2000, 2, true, "recorded");

  @Test
  void aHoldAddsItsLengthToTheVideo() {
    SpeedCurve c = SpeedCurve.NORMAL.withHold(5000, TWO_S);
    assertEquals(12_000, c.videoBetween(0, 10_000), 1e-6);
    // The moment itself maps to the start of the hold; just after it, to its end.
    assertEquals(5000, c.videoBetween(0, 5000), 1e-6);
    assertEquals(7001, c.videoBetween(0, 5001), 1e-6);
  }

  @Test
  void theReplayStandsStillDuringTheHold() {
    SpeedCurve c = SpeedCurve.NORMAL.withHold(5000, TWO_S);
    assertEquals(4000, c.replayAfter(0, 4000), 1e-6);
    assertEquals(5000, c.replayAfter(0, 5500), 1e-6);
    assertEquals(5000, c.replayAfter(0, 6999), 1e-6);
    assertEquals(6000, c.replayAfter(0, 8000), 1e-6);
  }

  @Test
  void holdAtSaysHowFarIn() {
    SpeedCurve c = SpeedCurve.NORMAL.withHold(5000, TWO_S);
    assertNull(c.holdAt(0, 4999));
    SpeedCurve.HoldAt h = c.holdAt(0, 5500);
    assertNotNull(h);
    assertEquals(0.25, h.progress(), 1e-9);
    assertEquals(5000, h.point().replayMs());
    assertNull(c.holdAt(0, 7000));
    assertNull(c.holdAt(0, 8000));
  }

  @Test
  void holdsWorkWithSlowMotion() {
    SpeedCurve slow =
        SpeedCurve.constant(0.5).withHold(2000, new SpeedCurve.Hold(1000, 1, false, null));
    // 2 s of replay at half speed is 4 s of video, then the 1 s hold, then 2 s more for 1 s.
    assertEquals(7000, slow.videoBetween(0, 3000), 1e-6);
    assertEquals(2000, slow.replayAfter(0, 4500), 1e-6);
    assertEquals(2500, slow.replayAfter(0, 6000), 1e-6);
    assertEquals(0.5, slow.speedAt(2500), 1e-9);
  }

  @Test
  void removingTheHoldGivesNormalSpeedBack() {
    SpeedCurve c = SpeedCurve.NORMAL.withHold(5000, TWO_S);
    assertTrue(c.withHold(5000, null).isNormal());
    SpeedCurve ramp =
        SpeedCurve.of(
            java.util.List.of(new SpeedCurve.Point(0, 1), new SpeedCurve.Point(10_000, 0.5)));
    assertEquals(ramp, ramp.withHold(4000, TWO_S).withHold(4000, null));
  }

  @Test
  void speedEditsKeepTheFreeze() {
    SpeedCurve c = SpeedCurve.NORMAL.withHold(5000, TWO_S);
    SpeedCurve faster = c.with(new SpeedCurve.Point(5000, 2));
    assertEquals(TWO_S, faster.holds().get(0).hold());
    assertEquals(TWO_S, faster.without(5000).holds().get(0).hold());
  }

  @Test
  void savedInTheProject() {
    Project p = Project.create("id", "n", "f", 0);
    Sequence s = Sequence.of(0, 10_000).setSpeed(0, SpeedCurve.NORMAL.withHold(3000, TWO_S));
    p.setSequence(s);
    Sequence back = Project.fromJson(p.toJson()).sequence();
    assertEquals(s, back);
    assertEquals(12_000, back.durationMs());
  }
}
