/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.camera.CameraShot.Kind;
import org.junit.jupiter.api.Test;

class ShotBlendTest {
  private static final double[] BEHIND = {0, 70, -4, 170, 10};
  private static final double[] EYES = {0, 66, 0, -170, 0};

  @Test
  void glidesOverTheEndOfTheShotAndArrivesWhereItEnds() {
    CameraShot follow = new CameraShot(0, 3000, Kind.FOLLOW, "", "", 1000);
    assertTrue(Double.isNaN(ShotBlend.amount(follow, 1999)), "before the glide");
    assertEquals(0, ShotBlend.amount(follow, 2000), 1e-9);
    assertEquals(0.5, ShotBlend.amount(follow, 2500), 1e-9);
    assertTrue(ShotBlend.amount(follow, 2999) > 0.99);
    assertTrue(Double.isNaN(ShotBlend.amount(follow, 3000)), "the next shot films from here");
    double[] half = ShotBlend.between(BEHIND, EYES, 0.5);
    assertEquals(68, half[1], 1e-9);
    // The short way round from 170 to -170 degrees: through 180.
    assertEquals(180, half[3], 1e-9);
  }

  @Test
  void cutsWithoutSmoothOut() {
    assertTrue(Double.isNaN(ShotBlend.amount(new CameraShot(0, 3000, Kind.POV, "", ""), 2900)));
    assertTrue(Double.isNaN(ShotBlend.amount(null, 10)));
    // Never longer than the shot.
    assertEquals(0, ShotBlend.amount(new CameraShot(500, 1000, Kind.POV, "", "", 4000), 500), 1e-9);
  }

  @Test
  void eases() {
    assertEquals(0, ShotBlend.ease(0), 1e-9);
    assertEquals(0.5, ShotBlend.ease(0.5), 1e-9);
    assertEquals(1, ShotBlend.ease(1), 1e-9);
    assertTrue(ShotBlend.ease(0.1) < 0.1);
  }
}
