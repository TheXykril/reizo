/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.PlayerAttackState;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AutoEditTest {
  private static List<Highlights.Moment> fightAt(long... times) {
    List<Highlights.Moment> m = new ArrayList<>();
    for (long t : times) {
      for (int i = 0; i < 6; i++) {
        m.add(new Highlights.Moment(t + i * 300L, Highlights.Kind.HIT, 1));
      }
    }
    return m;
  }

  @Test
  void picksTheFightsInOrder() {
    List<Sequence.Clip> clips = AutoEdit.plan(fightAt(20_000, 80_000), 0, 120_000, 20_000);
    assertEquals(2, clips.size());
    assertTrue(clips.get(0).inMs() < 20_000 && clips.get(0).outMs() > 21_500, "" + clips);
    assertTrue(clips.get(1).inMs() < 80_000 && clips.get(1).outMs() > 81_500, "" + clips);
    for (Sequence.Clip c : clips) {
      assertTrue(c.lengthMs() >= AutoEdit.MIN_CLIP_MS && c.lengthMs() <= AutoEdit.MAX_CLIP_MS + 1);
    }
  }

  @Test
  void stopsAtTheWantedLength() {
    long[] times = new long[20];
    for (int i = 0; i < times.length; i++) {
      times[i] = 10_000 + i * 15_000L;
    }
    List<Sequence.Clip> clips = AutoEdit.plan(fightAt(times), 0, 320_000, 30_000);
    long total = clips.stream().mapToLong(Sequence.Clip::lengthMs).sum();
    assertTrue(total >= 30_000 && total < 30_000 + AutoEdit.MAX_CLIP_MS, "total " + total);
    for (int i = 1; i < clips.size(); i++) {
      assertTrue(clips.get(i).inMs() >= clips.get(i - 1).outMs(), "overlap: " + clips);
    }
    // A clean sequence comes out of it.
    Sequence.of(clips);
  }

  @Test
  void shortWantedLengthTrimsRoundThePeak() {
    // One hit in a 4.7 s recording, 3 s wanted: one clip of at most 4 s round the hit.
    List<Sequence.Clip> clips =
        AutoEdit.plan(
            List.of(new Highlights.Moment(3000, Highlights.Kind.HIT, 1)), 1028, 5755, 3000);
    assertEquals(1, clips.size());
    assertTrue(clips.get(0).lengthMs() <= 4000, "" + clips);
    assertTrue(clips.get(0).inMs() <= 3000 && clips.get(0).outMs() >= 3000, "" + clips);
  }

  @Test
  void quietRecordingGetsEvenClips() {
    List<Sequence.Clip> clips = AutoEdit.plan(List.of(), 1000, 101_000, 20_000);
    assertEquals(5, clips.size());
    assertTrue(clips.get(0).inMs() >= 1000);
  }

  @Test
  void shortRecordingIsKeptWhole() {
    List<Sequence.Clip> clips = AutoEdit.plan(fightAt(1000), 0, 8000, 30_000);
    assertEquals(List.of(new Sequence.Clip(0, 8000)), clips);
  }

  @Test
  void highlightsFromFrames() {
    List<Frame> frames =
        List.of(
            new Frame(500, FrameType.PLAYER_ATTACK.id(), new PlayerAttackState(3, 2.5f).encode()));
    List<Highlights.Moment> m = Highlights.of(frames, List.of(4000));
    assertEquals(2, m.size());
    assertEquals(Highlights.Kind.HIT, m.get(0).kind());
    assertEquals(Highlights.Kind.MARKER, m.get(1).kind());
  }
}
