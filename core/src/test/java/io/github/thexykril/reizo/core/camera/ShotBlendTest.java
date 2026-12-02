/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.camera.CameraShot.Kind;
import org.junit.jupiter.api.Test;

class ShotBlendTest {
  private static final CameraShot FOLLOW = new CameraShot(0, 1000, Kind.FOLLOW, "", "");
  private static final double[] BEHIND = {0, 70, -4, 170, 10};
  private static final double[] EYES = {0, 66, 0, -170, 0};

  @Test
  void glidesIntoAShotWithSmoothIn() {
    ShotBlend b = new ShotBlend();
    CameraShot pov = new CameraShot(1000, 3000, Kind.POV, "", "", 1000);
    b.pose(FOLLOW, 984, BEHIND);
    b.fov(70);
    double[] first = b.pose(pov, 1000, EYES);
    assertArrayEquals(BEHIND, first, 1e-9, "the glide starts where the last view was");
    assertEquals(70, b.fov(90), 1e-9);
    assertTrue(b.active());
    double[] half = b.pose(pov, 1500, EYES);
    assertEquals(68, half[1], 1e-9);
    // The short way round from 170 to -170 degrees: through 180.
    assertEquals(180, half[3], 1e-9);
    assertEquals(80, b.fov(90), 1e-9);
    assertArrayEquals(EYES, b.pose(pov, 2000, EYES), 1e-9);
    assertFalse(b.active());
    assertEquals(90, b.fov(90), 1e-9);
  }

  @Test
  void cutsWithoutSmoothInOrAfterASeek() {
    ShotBlend b = new ShotBlend();
    b.pose(FOLLOW, 990, BEHIND);
    assertArrayEquals(EYES, b.pose(new CameraShot(1000, 3000, Kind.POV, "", ""), 1000, EYES));

    ShotBlend seek = new ShotBlend();
    seek.pose(FOLLOW, 100, BEHIND);
    CameraShot pov = new CameraShot(1000, 3000, Kind.POV, "", "", 1000);
    assertArrayEquals(EYES, seek.pose(pov, 1200, EYES), "jumped into the shot: no glide");
  }

  @Test
  void eases() {
    assertEquals(0, ShotBlend.ease(0), 1e-9);
    assertEquals(0.5, ShotBlend.ease(0.5), 1e-9);
    assertEquals(1, ShotBlend.ease(1), 1e-9);
    assertTrue(ShotBlend.ease(0.1) < 0.1);
  }
}
