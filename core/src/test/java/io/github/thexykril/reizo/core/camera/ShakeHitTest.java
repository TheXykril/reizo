/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.project.Project;
import io.github.thexykril.reizo.core.timeline.Highlights;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShakeHitTest {
  private static double size(double[] s) {
    return Math.abs(s[0]) + Math.abs(s[1]) + Math.abs(s[2]);
  }

  @Test
  void nothingBeforeOrAfter() {
    ShakeHit h = ShakeHit.of(1000, ShakeHit.Kind.IMPACT);
    assertArrayEquals(new double[6], ShakeHit.sum(List.of(h), 999), 0);
    assertArrayEquals(new double[6], ShakeHit.sum(List.of(h), 1000 + h.durationMs() + 1), 0);
    assertFalse(ShakeHit.anyAt(List.of(h), 5000));
  }

  @Test
  void anImpactDiesOut() {
    ShakeHit h = ShakeHit.of(0, ShakeHit.Kind.IMPACT);
    double early = 0;
    double late = 0;
    for (int t = 20; t < 120; t += 5) {
      early = Math.max(early, size(ShakeHit.sum(List.of(h), t)));
    }
    for (int t = 330; t < 440; t += 5) {
      late = Math.max(late, size(ShakeHit.sum(List.of(h), t)));
    }
    assertTrue(early > 1, "a jolt at first: " + early);
    assertTrue(late < early / 3, "then it fades: " + late);
  }

  @Test
  void anExplosionShakesHarderAndLongerThanAnImpact() {
    double impact = 0;
    double explosion = 0;
    for (int t = 0; t < 300; t += 5) {
      impact =
          Math.max(impact, size(ShakeHit.sum(List.of(ShakeHit.of(0, ShakeHit.Kind.IMPACT)), t)));
      explosion =
          Math.max(
              explosion, size(ShakeHit.sum(List.of(ShakeHit.of(0, ShakeHit.Kind.EXPLOSION)), t)));
    }
    assertTrue(explosion > impact * 1.5);
    assertTrue(ShakeHit.anyAt(List.of(ShakeHit.of(0, ShakeHit.Kind.EXPLOSION)), 1200));
  }

  @Test
  void footstepsDipTheCameraEveryStep() {
    ShakeHit h = new ShakeHit(0, ShakeHit.Kind.FOOTSTEPS, 1, 4000);
    int dips = 0;
    boolean down = false;
    for (int t = 0; t < 4000; t += 10) {
      double y = ShakeHit.sum(List.of(h), t)[4];
      if (y < -0.01 && !down) {
        dips++;
      }
      down = y < -0.01;
    }
    assertEquals(4000 / ShakeHit.STEP_MS + 1, dips, 1);
  }

  @Test
  void sameMomentShakesTheSameWay() {
    ShakeHit h = ShakeHit.of(5000, ShakeHit.Kind.EXPLOSION);
    assertArrayEquals(ShakeHit.sum(List.of(h), 5123), ShakeHit.sum(List.of(h), 5123), 0);
  }

  @Test
  void hitsAndDamageBecomeImpacts() {
    var moments =
        List.of(
            new Highlights.Moment(1000, Highlights.Kind.HIT, 1),
            new Highlights.Moment(1050, Highlights.Kind.HIT, 1),
            new Highlights.Moment(2000, Highlights.Kind.HURT, 2),
            new Highlights.Moment(3000, Highlights.Kind.SPEED, 2));
    var shakes = ShakeHit.fromHighlights(moments);
    assertEquals(2, shakes.size());
    assertTrue(shakes.get(1).strength() > shakes.get(0).strength());
  }

  @Test
  void savedInTheProject() {
    Project p = Project.create("id", "n", "f", 0);
    p.setShakes(List.of(new ShakeHit(400, ShakeHit.Kind.FOOTSTEPS, 0.5f, 2000)));
    Project back = Project.fromJson(p.toJson());
    assertEquals(
        List.of(new ShakeHit(400, ShakeHit.Kind.FOOTSTEPS, 0.5f, 2000)), back.shakeItems());
    assertTrue(back.shakeOnExplosions);
  }
}
