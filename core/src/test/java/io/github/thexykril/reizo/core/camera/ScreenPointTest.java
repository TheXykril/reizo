/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScreenPointTest {
  @Test
  void pointAheadIsInTheMiddle() {
    double[] p = ScreenPoint.of(0, 0, 0, 0, 0, 0, 70, 16 / 9.0, 0, 0, 10);
    assertEquals(0.5, p[0], 1e-9);
    assertEquals(0.5, p[1], 1e-9);
    assertEquals(10, p[2], 1e-9);
  }

  @Test
  void pointBehindIsNull() {
    assertNull(ScreenPoint.of(0, 0, 0, 0, 0, 0, 70, 1, 0, 0, -5));
  }

  @Test
  void higherPointIsNearerTheTop() {
    double[] p = ScreenPoint.of(0, 0, 0, 0, 0, 0, 70, 1, 0, 2, 10);
    assertTrue(p[1] < 0.5);
  }

  @Test
  void topEdgeMatchesTheFieldOfView() {
    // At 90 degrees vertical FOV, a point as high as it is far is on the top edge.
    double[] p = ScreenPoint.of(0, 0, 0, 0, 0, 0, 90, 1, 0, 10, 10);
    assertEquals(0, p[1], 1e-9);
  }

  @Test
  void yawNinetyLooksToMinusX() {
    double[] p = ScreenPoint.of(0, 0, 0, 90, 0, 0, 70, 1, -10, 0, 0);
    assertEquals(0.5, p[0], 1e-9);
    double[] side = ScreenPoint.of(0, 0, 0, 0, 0, 0, 70, 1, -1, 0, 10);
    // At yaw 0 (looking +z) the right vector is -x, so a point at -x shows right of centre.
    assertTrue(side[0] > 0.5);
  }
}
