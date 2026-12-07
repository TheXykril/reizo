/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LensTest {
  @Test
  void fiftyMillimetreIsAboutTwentySevenDegrees() {
    assertEquals(27.0, Lens.fovOf(50), 0.1);
  }

  @Test
  void roundTrips() {
    for (double fov : new double[] {10, 30, 70, 110, 150}) {
      assertEquals(fov, Lens.fovOf(Lens.mmOf(fov)), 1e-9);
    }
  }
}
