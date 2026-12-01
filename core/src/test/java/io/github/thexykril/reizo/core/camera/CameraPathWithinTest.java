/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CameraPathWithinTest {
  private static CameraKeyframe key(long t, double x) {
    return new CameraKeyframe(t, x, 64, 0, 0, 0, 0, 70);
  }

  @Test
  void keepsOnlyTheKeyframesOfOneWorld() {
    CameraPath path = new CameraPath();
    path.put(key(0, 0));
    path.put(key(1000, 10));
    path.put(key(3000, 500)); // another world from 2000 on
    CameraPath first = path.within(Long.MIN_VALUE, 2000);
    assertEquals(2, first.size());
    // Past the first world's last keyframe the camera holds there instead of flying on.
    assertEquals(10, first.sample(1800).x(), 1e-9);
    assertTrue(path.within(2000, Long.MAX_VALUE).size() == 1);
    assertTrue(path.within(5000, 6000).isEmpty());
    assertSame(path, path.within(Long.MIN_VALUE, Long.MAX_VALUE));
  }
}
