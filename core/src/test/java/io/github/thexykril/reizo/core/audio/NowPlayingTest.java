/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class NowPlayingTest {
  // Both files are 10 s long; b is trimmed by 2 s and plays 3 s.
  private static final MusicItem A = new MusicItem("a.mp3", 1_000, 0, 0, 1, 0, 0);
  private static final MusicItem B = new MusicItem("b.mp3", 20_000, 2_000, 3_000, 1, 0, 0);
  private static final List<MusicItem> ITEMS = List.of(A, B);

  private static NowPlaying at(long videoMs) {
    return NowPlaying.at(ITEMS, videoMs, p -> 10_000);
  }

  @Test
  void noMusicShowsNothing() {
    assertNull(NowPlaying.at(List.of(), 5_000, p -> 10_000));
  }

  @Test
  void beforeTheFirstTrackItWaitsPausedAtItsStart() {
    NowPlaying n = at(0);
    assertSame(A, n.item());
    assertFalse(n.playing());
    assertEquals(0, n.positionMs());
  }

  @Test
  void aPlayingTrackShowsItsFilePosition() {
    NowPlaying a = at(4_500);
    assertSame(A, a.item());
    assertTrue(a.playing());
    assertEquals(3_500, a.positionMs());
    assertEquals(10_000, a.lengthMs());
    NowPlaying b = at(21_000);
    assertSame(B, b.item());
    assertEquals(3_000, b.positionMs(), "trim counts");
  }

  @Test
  void betweenTracksTheLastOneShowsPausedAtItsEnd() {
    NowPlaying n = at(15_000);
    assertSame(A, n.item());
    assertFalse(n.playing());
    assertEquals(10_000, n.positionMs());
    NowPlaying after = at(60_000);
    assertSame(B, after.item());
    assertEquals(5_000, after.positionMs(), "b ends at its trim plus its set length");
  }

  @Test
  void overlappingTracksShowTheLaterOne() {
    MusicItem c = new MusicItem("c.mp3", 3_000, 0, 0, 1, 0, 0);
    NowPlaying n = NowPlaying.at(List.of(c, A), 5_000, p -> 10_000);
    assertSame(c, n.item());
    assertEquals(2_000, n.positionMs());
  }

  @Test
  void anUnknownLengthUsesTheSetLength() {
    NowPlaying n = NowPlaying.at(ITEMS, 21_000, p -> -1);
    assertSame(B, n.item());
    assertEquals(5_000, n.lengthMs());
  }
}
