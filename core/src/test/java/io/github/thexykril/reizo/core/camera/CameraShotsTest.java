/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.thexykril.reizo.core.camera.CameraShot.Kind;
import io.github.thexykril.reizo.core.project.Project;
import io.github.thexykril.reizo.core.timeline.TimelineState;
import java.util.List;
import org.junit.jupiter.api.Test;

class CameraShotsTest {
  private static CameraShot follow(long a, long b, String who) {
    return new CameraShot(a, b, Kind.FOLLOW, who, who.isEmpty() ? "" : "P" + who);
  }

  @Test
  void findsTheShotAtATime() {
    CameraShots t = CameraShots.of(List.of(CameraShot.path(0, 1000), follow(2000, 3000, "")));
    assertEquals(Kind.PATH, t.at(0).kind());
    assertEquals(Kind.PATH, t.at(999).kind());
    assertNull(t.at(1000));
    assertNull(t.at(1500));
    assertEquals(Kind.FOLLOW, t.at(2000).kind());
    assertNull(t.at(3000));
    assertEquals(1, t.indexAt(2500));
    assertEquals(-1, t.indexAt(-5));
  }

  @Test
  void placingCutsSplitsOrDropsWhatItCovers() {
    CameraShots t = CameraShots.empty().place(CameraShot.path(0, 10_000));
    // In the middle: the old shot is split around the new one.
    t = t.place(follow(4000, 6000, "a"));
    assertEquals(3, t.size());
    assertEquals(4000, t.get(0).endMs());
    assertEquals(Kind.FOLLOW, t.get(1).kind());
    assertEquals(6000, t.get(2).startMs());
    // Over the end of one and the start of the next: both are cut back.
    t = t.place(new CameraShot(3000, 7000, Kind.POV, "b", "Pb"));
    assertEquals(3, t.size());
    assertEquals(3000, t.get(0).endMs());
    assertEquals(Kind.POV, t.get(1).kind());
    assertEquals(7000, t.get(2).startMs());
    // A piece shorter than the minimum is dropped rather than kept as a sliver.
    t = t.place(CameraShot.path(3100, 9900));
    assertEquals(2, t.size());
    assertEquals(3000, t.get(0).endMs());
    assertEquals(3100, t.get(1).startMs());
    assertEquals(9900, t.get(1).endMs());
  }

  @Test
  void movesAndTrimsStopAtNeighboursAndBounds() {
    CameraShots t =
        CameraShots.of(
            List.of(CameraShot.path(0, 1000), follow(2000, 3000, "a"), follow(5000, 6000, "b")));
    assertEquals(5000, t.move(1, 5000, 10_000).get(1).endMs()); // stops at the next shot
    assertEquals(1000, t.move(1, -5000, 10_000).get(1).startMs()); // and at the one before
    assertEquals(10_000, t.move(2, 9000, 10_000).get(2).endMs()); // and at the end
    assertSame(t, t.move(1, 0, 10_000));
    assertEquals(1000, t.trim(1, true, 0, 10_000).get(1).startMs());
    assertEquals(3000 - CameraShot.MIN_MS, t.trim(1, true, 2900, 10_000).get(1).startMs());
    assertEquals(5000, t.trim(1, false, 9000, 10_000).get(1).endMs());
  }

  @Test
  void splitsAndFindsRoom() {
    CameraShots t = CameraShots.of(List.of(follow(1000, 5000, "a"), CameraShot.path(8000, 9000)));
    CameraShots s = t.split(3000);
    assertEquals(3, s.size());
    assertEquals(3000, s.get(0).endMs());
    assertEquals("a", s.get(1).target());
    assertSame(t, t.split(1100)); // too close to the edge
    assertSame(t, t.split(6000)); // in a gap
    assertArrayEquals(new long[] {5000, 8000}, t.room(5000, 10_000, 20_000));
    assertArrayEquals(new long[] {9000, 12_000}, t.room(9000, 3000, 12_000));
    // Inside a shot the new one takes over the rest of it.
    assertArrayEquals(new long[] {2000, 8000}, t.room(2000, 10_000, 20_000));
    assertNull(t.room(7900, 10_000, 20_000));
  }

  @Test
  void pathShotsCarryNoPlayer() {
    CameraShot p = new CameraShot(0, 500, Kind.PATH, "someone", "Someone");
    assertEquals("", p.target());
    assertEquals("", p.targetName());
    assertEquals(true, follow(0, 500, "").recordedPlayer());
    assertThrows(IllegalArgumentException.class, () -> CameraShot.path(500, 500));
    assertThrows(IllegalArgumentException.class, () -> CameraShot.path(-1, 500));
  }

  @Test
  void smoothInStaysOnTheShotAndNotOnPiecesLeftBehind() {
    CameraShot pov = new CameraShot(0, 4000, Kind.POV, "", "", 9_000);
    assertEquals(CameraShot.MAX_SMOOTH_MS, pov.smoothInMs());
    assertEquals(4000, pov.smoothInEffectiveMs(), "never longer than the shot");
    CameraShots t = CameraShots.of(List.of(pov.withSmoothIn(800)));
    t = t.split(2000);
    assertEquals(800, t.get(0).smoothInMs());
    assertEquals(0, t.get(1).smoothInMs());
    t = CameraShots.of(List.of(pov.withSmoothIn(800))).place(follow(1000, 2000, "a"));
    assertEquals(800, t.get(0).smoothInMs());
    assertEquals(0, t.get(2).smoothInMs());
    assertEquals(800, t.get(0).withTiming(0, 500).withCamera(Kind.FOLLOW, "", "").smoothInMs());
  }

  @Test
  void projectsKeepTheTrackAndSkipBrokenShots() {
    Project p = Project.create("id", "name", "file.reizo", 1L);
    CameraShots t =
        CameraShots.of(
            List.of(
                CameraShot.path(0, 1000),
                new CameraShot(1000, 4000, Kind.POV, "0-0-0-0-1", "Alex", 750)));
    p.setCameraShots(t);
    String json = p.toJson();
    Project back = Project.fromJson(json);
    assertEquals(t, back.cameraShots());
    // Older projects have no shots; broken entries are skipped.
    back.shots = null;
    assertEquals(CameraShots.empty(), back.cameraShots());
    Project.Shot bad = new Project.Shot();
    bad.start = 5;
    bad.end = 2;
    Project.Shot unknownKind = new Project.Shot();
    unknownKind.start = 0;
    unknownKind.end = 900;
    unknownKind.kind = "DRONE";
    back.shots = new java.util.ArrayList<>(List.of(bad, unknownKind));
    assertEquals(List.of(CameraShot.path(0, 900)), back.cameraShots().shots());
  }

  @Test
  void undoSnapshotsCarryTheTrack() {
    CameraShots t = CameraShots.of(List.of(follow(0, 1000, "")));
    TimelineState s =
        TimelineState.of(
            new CameraPath(),
            new io.github.thexykril.reizo.core.effects.EffectTrack(),
            new io.github.thexykril.reizo.core.effects.PropertyTracks(),
            -1,
            -1,
            io.github.thexykril.reizo.core.timeline.Sequence.empty(),
            List.of(),
            List.of(),
            t);
    assertEquals(t, s.shots());
    assertEquals(CameraShots.empty(), TimelineState.of(new CameraPath(), -1, -1).shots());
  }
}
