/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class BeatCutsTest {
  @Test
  void beatsMoveIntoVideoTime() {
    long[] file = {0, 500, 1000, 1500, 2000};
    // Starts at 10 s in the video, playing from 0.5 s into the file, for 1.2 s.
    assertArrayEquals(
        new long[] {10_000, 10_500, 11_000}, BeatCuts.inVideo(file, 10_000, 500, 1200));
  }

  @Test
  void cutsLandOnBeats() {
    Sequence s =
        Sequence.of(
            List.of(
                new Sequence.Clip(0, 1900),
                new Sequence.Clip(5000, 7100),
                new Sequence.Clip(9000, 12_000)));
    long[] beats = new long[40];
    for (int i = 0; i < beats.length; i++) {
      beats[i] = i * 500L;
    }
    Sequence snapped = BeatCuts.snapCuts(s, beats, 250, 60_000);
    assertEquals(2000, snapped.startOf(1));
    assertEquals(4000, snapped.startOf(2));
    // The clips keep where they start in the recording.
    assertEquals(5000, snapped.clip(1).inMs());
  }

  @Test
  void cutOutOfReachStays() {
    Sequence s = Sequence.of(List.of(new Sequence.Clip(0, 1700), new Sequence.Clip(5000, 6000)));
    Sequence snapped = BeatCuts.snapCuts(s, new long[] {0, 2500}, 250, 60_000);
    assertEquals(1700, snapped.startOf(1));
  }
}
