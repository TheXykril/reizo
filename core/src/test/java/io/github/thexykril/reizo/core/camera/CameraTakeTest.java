/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CameraTakeTest {
  @Test
  void keepsOneKeyframePerSpacingAndTheEnds() {
    CameraTake take = new CameraTake();
    for (long t = 1000; t <= 4000; t += 16) {
      take.add(new CameraKeyframe(t, t / 100.0, 64, 0, 0, 0, 0, 70));
    }
    List<CameraKeyframe> keys = take.keyframes();
    assertEquals(1000, keys.get(0).timeMs());
    assertEquals(take.endMs(), keys.get(keys.size() - 1).timeMs());
    assertTrue(keys.size() >= 10 && keys.size() <= 12, "about one per 300 ms: " + keys.size());
  }

  @Test
  void smoothsJitterAway() {
    CameraTake take = new CameraTake();
    for (long t = 0; t <= 2000; t += 16) {
      double jitter = (t / 16) % 2 == 0 ? 0.3 : -0.3;
      take.add(new CameraKeyframe(t, 0, 64 + jitter, 0, (float) (179 + jitter), 0, 0, 70));
    }
    for (CameraKeyframe k : take.keyframes()) {
      assertEquals(64, k.y(), 0.1);
      assertTrue(
          Math.abs(CameraPath.wrap(k.yaw() - 179)) < 0.5, "yaw averaged across 180: " + k.yaw());
    }
  }

  @Test
  void ignoresTimeGoingBack() {
    CameraTake take = new CameraTake();
    take.add(new CameraKeyframe(500, 0, 64, 0, 0, 0, 0, 70));
    take.add(new CameraKeyframe(400, 9, 64, 0, 0, 0, 0, 70));
    assertEquals(1, take.keyframes().size());
  }
}
