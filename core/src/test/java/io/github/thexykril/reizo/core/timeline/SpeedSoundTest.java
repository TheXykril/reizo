/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SpeedSoundTest {
  @Test
  void autoFollowsTheSpeedAndQuietsFastTimeLapses() {
    assertEquals(0.5f, SpeedSound.AUTO.pitch(1, 0.5), 1e-6);
    assertEquals(2f, SpeedSound.AUTO.pitch(1, 2), 1e-6);
    assertEquals(SpeedSound.MIN_PITCH, SpeedSound.AUTO.pitch(1, 0.05), 1e-6);
    assertEquals(1.2f, SpeedSound.AUTO.pitch(1.2f, 1), 1e-6);
    assertFalse(SpeedSound.AUTO.muted(4));
    assertTrue(SpeedSound.AUTO.muted(10));
    assertFalse(SpeedSound.AUTO.muted(0.1));
  }

  @Test
  void keepMuteAndFollow() {
    assertEquals(1f, SpeedSound.KEEP.pitch(1, 0.25), 1e-6);
    assertFalse(SpeedSound.KEEP.muted(30));
    assertTrue(SpeedSound.MUTE.muted(0.5));
    assertFalse(SpeedSound.MUTE.muted(1));
    assertFalse(SpeedSound.FOLLOW.muted(30));
    assertEquals(SpeedSound.MAX_PITCH, SpeedSound.FOLLOW.pitch(1, 30), 1e-6);
    assertEquals(SpeedSound.AUTO, SpeedSound.parse(null));
    assertEquals(SpeedSound.MUTE, SpeedSound.parse("mute"));
  }
}
