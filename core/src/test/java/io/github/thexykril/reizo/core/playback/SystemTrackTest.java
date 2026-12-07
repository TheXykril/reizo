/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.SystemState;
import io.github.thexykril.reizo.core.recording.SystemSampler;
import java.util.List;
import org.junit.jupiter.api.Test;

class SystemTrackTest {
  private static final long MB = 1024 * 1024;

  private static SystemState state(long usedMb, int battery) {
    return new SystemState(usedMb * MB, 4096 * MB, battery, SystemState.CHARGING, 90);
  }

  @Test
  void stateRoundTripsAndRejectsBadValues() throws FormatException {
    SystemState s = state(1500, 87);
    assertEquals(s, SystemState.decode(s.encode()));
    assertTrue(s.hasBattery());
    assertFalse(state(1, SystemState.NO_BATTERY).hasBattery());
    byte[] bad = new SystemState(-1, 0, 50, 0, 0).encode();
    assertThrows(FormatException.class, () -> SystemState.decode(bad));
    assertThrows(FormatException.class, () -> SystemState.decode(new byte[] {1, 0}));
  }

  @Test
  void samplerWritesAtMostOnceASecondAndOnlyChanges() {
    SystemSampler sampler = new SystemSampler();
    long second = SystemSampler.INTERVAL_NANOS;
    assertNotNull(sampler.sample(0, state(1000, 50)));
    assertNull(sampler.sample(second / 2, state(1200, 50)));
    // Less than a megabyte more: the widget shows the same.
    assertNull(sampler.sample(second, new SystemState(1000 * MB + 10, 4096 * MB, 50, 1, 90)));
    assertNotNull(sampler.sample(2 * second, state(1200, 50)));
    assertNotNull(sampler.sample(3 * second, state(1200, 49)));
  }

  @Test
  void stateHoldsUntilTheNextSample() {
    SystemTrack t =
        SystemTrack.of(
            List.of(
                new Frame(100, FrameType.PLAYER_SYSTEM.id(), state(1000, 50).encode()),
                new Frame(2000, FrameType.PLAYER_SYSTEM.id(), state(1300, 49).encode())));
    assertEquals(state(1000, 50), t.at(0));
    assertEquals(state(1000, 50), t.at(1999));
    assertEquals(state(1300, 49), t.at(5000));
    assertTrue(SystemTrack.of(List.of()).isEmpty());
    assertNull(SystemTrack.of(List.of()).at(0));
  }
}
