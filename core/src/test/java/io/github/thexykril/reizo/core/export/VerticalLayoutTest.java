/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.export;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class VerticalLayoutTest {
  @Test
  void portraitGuiIsAboutAPhoneWide() {
    // 1080x1920 from a 1920x1080 window at scale 3: a wide rule would give scale 2 (540 wide).
    assertEquals(3, VerticalLayout.guiScale(1080, 1920, 1920, 1080, 3));
    assertEquals(2, VerticalLayout.guiScale(720, 1280, 1920, 1080, 3));
    assertEquals(6, VerticalLayout.guiScale(2160, 3840, 1920, 1080, 3));
  }

  @Test
  void wideExportsKeepTheirShare() {
    assertEquals(6, VerticalLayout.guiScale(3840, 2160, 1920, 1080, 3));
    assertEquals(3, VerticalLayout.guiScale(1920, 1080, 1920, 1080, 3));
  }

  @Test
  void bottomBandIsLeftClear() {
    // 1080x1920 at scale 3 is 640 GUI units tall: the bottom HUD moves up 90.
    assertEquals(90, VerticalLayout.lift(640));
  }
}
