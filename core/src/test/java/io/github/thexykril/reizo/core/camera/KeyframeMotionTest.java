/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.camera.CameraKeyframe.Curve;
import io.github.thexykril.reizo.core.camera.CameraKeyframe.Ease;
import io.github.thexykril.reizo.core.project.Project;
import org.junit.jupiter.api.Test;

class KeyframeMotionTest {
  private static CameraKeyframe k(long t, double x) {
    return new CameraKeyframe(t, x, 64, 0, 0, 0, 0, 70);
  }

  private static CameraPath line() {
    CameraPath p = new CameraPath();
    p.setInterpolation(CameraPath.Interpolation.LINEAR);
    p.put(k(0, 0));
    p.put(k(1000, 10));
    p.put(k(2000, 20));
    return p;
  }

  @Test
  void holdStaysUntilTheNextKeyframe() {
    CameraPath p = line();
    p.setMotion(0, Curve.HOLD, Ease.PATH);
    assertEquals(0, p.sample(999).x(), 1e-9);
    assertEquals(10, p.sample(1000).x(), 1e-9);
    // The next segment keeps the path's motion.
    assertEquals(15, p.sample(1500).x(), 1e-9);
  }

  @Test
  void easingShapesOnlyItsOwnSegment() {
    CameraPath p = line();
    p.setMotion(0, Curve.PATH, Ease.IN);
    assertTrue(p.sample(500).x() < 5);
    p.setMotion(0, Curve.PATH, Ease.OUT);
    assertTrue(p.sample(500).x() > 5);
    p.setMotion(0, Curve.PATH, Ease.IN_OUT);
    assertEquals(5, p.sample(500).x(), 1e-9);
    assertTrue(p.sample(250).x() < 2.5);
    assertEquals(15, p.sample(1500).x(), 1e-9);
  }

  @Test
  void pathSettingsResolveForPathKeyframes() {
    CameraPath p = line();
    assertEquals(Curve.LINEAR, p.curveOf(p.keyframes().get(0)));
    p.setInterpolation(CameraPath.Interpolation.CATMULL_ROM);
    p.setEasing(CameraPath.Easing.EASE_IN_OUT);
    assertEquals(Curve.SMOOTH, p.curveOf(p.keyframes().get(0)));
    assertEquals(Ease.IN_OUT, p.easeOf(p.keyframes().get(0)));
    p.setMotion(0, Curve.LINEAR, Ease.NONE);
    assertEquals(Curve.LINEAR, p.curveOf(p.keyframes().get(0)));
    assertEquals(Ease.NONE, p.easeOf(p.keyframes().get(0)));
  }

  @Test
  void movingAKeyframeKeepsItsMotion() {
    CameraKeyframe a = k(100, 1).withMotion(Curve.HOLD, Ease.OUT);
    CameraKeyframe b = a.at(500);
    assertEquals(Curve.HOLD, b.curve());
    assertEquals(Ease.OUT, b.ease());
    assertEquals(Curve.HOLD, a.withPose(1, 2, 3, 4, 5, 6, 70).curve());
  }

  @Test
  void motionIsSavedInTheProject() {
    CameraPath p = line();
    p.setMotion(1000, Curve.HOLD, Ease.IN);
    Project project = Project.create("id", "n", "f", 0);
    project.setCameraPath(p);
    Project back = Project.fromJson(project.toJson());
    CameraPath q = back.cameraPath();
    assertEquals(Curve.HOLD, q.keyframes().get(1).curve());
    assertEquals(Ease.IN, q.keyframes().get(1).ease());
    assertEquals(Curve.PATH, q.keyframes().get(0).curve());
    // Old projects without the fields open with the path's motion.
    assertTrue(project.toJson().contains("\"curve\": \"HOLD\""));
  }

  @Test
  void smoothOutStaysWithItsKeyframeAndIsSaved() {
    CameraPath p = line();
    assertTrue(p.setSmoothOut(1000, 800));
    assertEquals(800, p.stretchAt(1500).smoothOutMs());
    assertEquals(800, p.stretchAt(1000).smoothOutMs());
    assertEquals(0, p.stretchAt(999).smoothOutMs());
    assertEquals(0, p.stretchAt(-50).smoothOutMs(), "before the path: its first keyframe");
    p.setMotion(1000, Curve.LINEAR, Ease.IN);
    assertEquals(800, p.stretchAt(1000).smoothOutMs(), "changing the motion keeps the glide");
    Project project = Project.create("id", "n", "f", 0);
    project.setCameraPath(p);
    assertEquals(
        800, Project.fromJson(project.toJson()).cameraPath().stretchAt(1200).smoothOutMs());
  }
}
