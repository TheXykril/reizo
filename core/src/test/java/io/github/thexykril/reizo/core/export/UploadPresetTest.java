/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UploadPresetTest {
  @Test
  void phoneSitesAreVertical() {
    assertTrue(UploadPreset.TIKTOK.vertical());
    assertTrue(UploadPreset.REELS.vertical());
    assertTrue(UploadPreset.SHORTS.vertical());
    assertFalse(UploadPreset.YOUTUBE.vertical());
    assertEquals(30, UploadPreset.REELS.fps());
  }

  @Test
  void shutterAngleIsAPartOfTheFrame() {
    assertEquals(0.5, UploadPreset.shutter(180), 1e-9);
    assertEquals(0.25, UploadPreset.shutter(90), 1e-9);
    assertEquals(1.0, UploadPreset.shutter(720), 1e-9);
  }

  @Test
  void matchesIgnoresShutterWithoutBlur() {
    assertTrue(UploadPreset.YOUTUBE.matches(1920, 1080, 60, 1, 90));
    assertTrue(UploadPreset.CINEMA.matches(1920, 1080, 24, 8, 180));
    assertFalse(UploadPreset.CINEMA.matches(1920, 1080, 24, 8, 90));
  }

  @Test
  void narrowerShutterBlursOverLessOfTheFrame() {
    ExportPlan wide = new ExportPlan(0, 1000, 10, 4, UploadPreset.shutter(360));
    ExportPlan narrow = new ExportPlan(0, 1000, 10, 4, UploadPreset.shutter(90));
    assertEquals(75, wide.videoTimeOfSample(3), 1e-9);
    assertEquals(18.75, narrow.videoTimeOfSample(3), 1e-9);
  }
}
