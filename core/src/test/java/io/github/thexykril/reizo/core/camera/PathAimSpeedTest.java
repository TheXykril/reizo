/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PathAimSpeedTest {
  private static CameraKeyframe at(long t, double x) {
    return new CameraKeyframe(t, x, 64, 0, 0, 0, 0, 70);
  }

  @Test
  void evenSpeedIgnoresKeyframeSpacing() {
    CameraPath path = new CameraPath();
    path.setInterpolation(CameraPath.Interpolation.LINEAR);
    path.put(at(0, 0));
    path.put(at(1000, 1)); // 1 block in 1 s
    path.put(at(2000, 11)); // 10 blocks in 1 s
    path.setEasing(CameraPath.Easing.EVEN);
    assertEquals(5.5, path.sample(1000).x(), 0.05, "half the time, half the way");
    assertEquals(2.75, path.sample(500).x(), 0.05);
    path.setEasing(CameraPath.Easing.LINEAR);
    assertEquals(1, path.sample(1000).x(), 1e-9, "keyframe timing again");
  }

  @Test
  void evenSpeedStillPassesEveryKeyframe() {
    CameraPath path = new CameraPath();
    path.put(at(0, 0));
    path.put(at(3000, 4));
    path.put(at(4000, 8));
    path.setEasing(CameraPath.Easing.EVEN_IN_OUT);
    assertEquals(0, path.sample(0).x(), 1e-9);
    assertEquals(8, path.sample(4000).x(), 1e-9);
    assertEquals(4, path.sample(2000).x(), 0.1, "symmetric easing: the middle at half time");
  }

  @Test
  void aimTurnsOntoANewTarget() {
    CameraPath path = new CameraPath();
    path.put(at(0, 0));
    path.put(at(1000, 1).withAim(CameraKeyframe.AIM_RECORDED, "Steve"));
    path.put(at(2000, 2));
    CameraPath.Aim before = path.aimAt(500);
    assertEquals("", before.to());
    CameraPath.Aim start = path.aimAt(1010);
    assertEquals(CameraKeyframe.AIM_RECORDED, start.to());
    assertEquals("", start.from());
    assertTrue(start.blend() < 0.1);
    CameraPath.Aim later = path.aimAt(1800);
    assertEquals(1, later.blend(), 1e-9);
    assertEquals(CameraKeyframe.AIM_RECORDED, path.sample(1500).aim());
  }

  @Test
  void shakeEasesBetweenKeyframes() {
    CameraPath path = new CameraPath();
    path.put(at(0, 0).withShake(0));
    path.put(at(1000, 1).withShake(1));
    assertEquals(0.5, path.sample(500).shake(), 0.01);
  }

  @Test
  void orbitCirclesAndAimsAtThePlayer() {
    double[] eye = {0, 65, 0};
    List<CameraKeyframe> keys =
        CameraMoves.make(
            CameraMoves.Move.ORBIT,
            eye,
            0,
            new double[] {6, 67, 0},
            70,
            1000,
            8000,
            CameraKeyframe.AIM_RECORDED,
            "Steve");
    assertEquals(9, keys.size());
    assertEquals(1000, keys.get(0).timeMs());
    assertEquals(9000, keys.get(8).timeMs());
    for (CameraKeyframe k : keys) {
      assertEquals(6, Math.hypot(k.x(), k.z()), 1e-6);
      assertTrue(k.aimed());
    }
  }

  @Test
  void dollyZoomKeepsThePlayerTheSameSize() {
    double[] eye = {0, 65, 0};
    List<CameraKeyframe> keys =
        CameraMoves.make(
            CameraMoves.Move.DOLLY_ZOOM, eye, 0, new double[] {0, 65, -10}, 40, 0, 4000, "", "");
    CameraKeyframe a = keys.get(0);
    CameraKeyframe b = keys.get(1);
    double da = Math.abs(a.z());
    double db = Math.abs(b.z());
    assertTrue(db < da);
    assertEquals(
        Math.tan(Math.toRadians(a.fov() / 2)) * da,
        Math.tan(Math.toRadians(b.fov() / 2)) * db,
        1e-3);
  }
}
