/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FramingGuideTest {
  @Test
  void verticalCropsTheSidesOfAWidePicture() {
    double[] c = FramingGuide.VERTICAL.crop(16.0 / 9.0);
    double w = (9.0 / 16.0) / (16.0 / 9.0);
    assertArrayEquals(new double[] {(1 - w) / 2, 0, w, 1}, c, 1e-9);
  }

  @Test
  void scopeCropsTopAndBottom() {
    double[] c = FramingGuide.SCOPE.crop(16.0 / 9.0);
    assertEquals(1, c[2], 1e-9);
    assertEquals((16.0 / 9.0) / 2.39, c[3], 1e-9);
  }

  @Test
  void cyclesBackToOff() {
    FramingGuide g = FramingGuide.OFF;
    for (int i = 0; i < FramingGuide.values().length; i++) {
      g = g.next();
    }
    assertEquals(FramingGuide.OFF, g);
  }
}
