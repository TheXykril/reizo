/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.ProtocolPhase;
import io.github.thexykril.reizo.core.playback.Supersession.Scope;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SupersessionTest {
  // Test packets are {scope, key}: 0 other, 1 chunk load, 2 forget, 3 chunk change, 4 entity,
  // 5 remove entity (key is the removed id).
  private static final Supersession.Classifier FAKE =
      new Supersession.Classifier() {
        @Override
        public Scope scope(byte[] p) {
          return Scope.values()[p[0]];
        }

        @Override
        public long key(byte[] p, Scope scope) {
          return p[1];
        }

        @Override
        public int[] removed(byte[] p) {
          return new int[] {p[1]};
        }
      };

  private static Frame play(int timeMs, int scope, int key) {
    return Frame.packet(timeMs, ProtocolPhase.PLAY, new byte[] {(byte) scope, (byte) key});
  }

  private static ReplayScript script(Frame... play) {
    List<Frame> frames = new ArrayList<>();
    frames.add(Frame.packet(0, ProtocolPhase.CONFIGURATION, new byte[] {9}));
    frames.addAll(List.of(play));
    return ReplayScript.of(frames);
  }

  @Test
  void chunkDataIsDeadOnceTheChunkIsSentAgainOrUnloaded() {
    ReplayScript s =
        script(
            play(0, 0, 0), // login-ish
            play(100, 1, 7), // load chunk 7
            play(200, 3, 7), // change chunk 7
            play(300, 3, 8), // change to a chunk not loaded: kept
            play(400, 1, 7), // chunk 7 again
            play(500, 2, 7)); // unload chunk 7
    int[] dead = Supersession.deadAt(s.timeline(), FAKE);
    int never = Supersession.NEVER;
    assertEquals(List.of(never, 400, 400, never, 500, never), box(dead));
  }

  @Test
  void entityUpdatesAreDeadOnceItIsRemovedAndANewOneStartsFresh() {
    ReplayScript s =
        script(
            play(0, 4, 3), // add entity 3
            play(100, 4, 3), // move it
            play(200, 4, 4), // another entity
            play(300, 5, 3), // remove entity 3
            play(400, 4, 3)); // a new entity 3
    int[] dead = Supersession.deadAt(s.timeline(), FAKE);
    int never = Supersession.NEVER;
    assertEquals(List.of(300, 300, never, never, never), box(dead));
  }

  @Test
  void dueLeavesOutOnlyWhatIsDeadByTheTimeAskedFor() {
    ReplayScript s = script(play(0, 1, 1), play(100, 3, 1), play(1000, 1, 1), play(1100, 0, 0));
    s.setDeadAt(Supersession.deadAt(s.timeline(), FAKE));
    // Played in small steps nothing is left out: the chunk is shown until it is replaced.
    assertEquals(2, s.due(500).size());
    assertEquals(2, s.due(2000).size());
    assertEquals(0, s.skippedPlayPackets());
    // A jump past the replacement leaves the first chunk and its change out.
    s.rewind();
    List<ReplayScript.Entry> jump = s.due(2000);
    assertEquals(2, jump.size());
    assertEquals(1000, jump.get(0).timeMs());
    assertEquals(2, s.skippedPlayPackets());
    // A jump to before the replacement sends everything up to then.
    s.rewind();
    assertEquals(2, s.due(999).size());
  }

  private static List<Integer> box(int[] a) {
    List<Integer> out = new ArrayList<>();
    for (int v : a) {
      out.add(v);
    }
    return out;
  }
}
