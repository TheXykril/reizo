/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.LocalPlayerState;
import io.github.thexykril.reizo.core.format.PlayerViewState;
import io.github.thexykril.reizo.core.recording.ViewSampler;
import java.util.List;
import org.junit.jupiter.api.Test;

class ViewTrackTest {
  private static Frame tick(int timeMs, double x, float yaw) {
    return new Frame(
        timeMs,
        FrameType.LOCAL_PLAYER.id(),
        new LocalPlayerState(1, x, 64, 0, yaw, 0, yaw, yaw, 0, 0, 0).encode());
  }

  private static Frame view(int timeMs, float yaw, float fov, int perspective) {
    return new Frame(
        timeMs,
        FrameType.PLAYER_VIEW.id(),
        new PlayerViewState(yaw, 10, fov, perspective).encode());
  }

  @Test
  void positionHoldsBetweenSamplesThenMovesOverTheLastTick() {
    ViewTrack t = ViewTrack.of(List.of(tick(0, 0, 0), tick(50, 1, 0), tick(500, 2, 0)));
    assertNull(t.position(-1));
    assertEquals(0.5, t.position(25)[0], 1e-9);
    // Standing still from 50 to 450, then one tick's step.
    assertEquals(1, t.position(300)[0], 1e-9);
    assertEquals(1.5, t.position(475)[0], 1e-9);
    assertEquals(2, t.position(900)[0], 1e-9);
  }

  @Test
  void aTeleportIsShownAtOnce() {
    ViewTrack t = ViewTrack.of(List.of(tick(0, 0, 0), tick(50, 100, 0)));
    assertEquals(0, t.position(40)[0], 1e-9);
    assertEquals(100, t.position(50)[0], 1e-9);
  }

  @Test
  void lookComesFromFrameSamplesWhenRecorded() {
    ViewTrack old = ViewTrack.of(List.of(tick(0, 0, 0), tick(50, 0, 90)));
    assertFalse(old.hasView());
    assertEquals(45, old.look(25)[0], 1e-4);
    assertTrue(Float.isNaN(old.fov(25)));
    assertEquals(-1, old.perspective(25));

    ViewTrack t =
        ViewTrack.of(
            List.of(
                tick(0, 0, 0),
                tick(50, 0, 90),
                view(0, 0, 70, 0),
                view(8, 30, 70, 0),
                view(16, 90, 80, 1)));
    assertTrue(t.hasView());
    // Between frames 8 and 16 the look moves 30 to 90, not along the tick's 0 to 90.
    assertEquals(60, t.look(12)[0], 1e-4);
    assertEquals(10, t.look(12)[1], 1e-4);
    assertEquals(75, t.fov(12), 1e-4);
    assertEquals(0, t.perspective(12));
    assertEquals(1, t.perspective(16));
  }

  @Test
  void zoomScalesOnlyWhenNarrowerThanABow() {
    ViewTrack t =
        ViewTrack.of(
            List.of(
                view(0, 0, 90, 0),
                view(1000, 0, 99, 0), // sprinting
                view(1100, 0, 76.5f, 0), // a drawn bow
                view(1200, 0, 22.5f, 0), // zoomed in
                view(1300, 0, 90, 0)));
    assertEquals(90, t.baseFov(), 1e-4);
    assertEquals(1, t.zoom(500), 1e-4);
    assertEquals(1, t.zoom(1050), 1e-4);
    assertEquals(1, t.zoom(1150), 1e-4);
    assertEquals(22.5f / 90 / 0.85f, t.zoom(1250), 1e-4);
    assertEquals(1, ViewTrack.of(List.of()).zoom(0), 1e-4);
  }

  @Test
  void lookTurnsTheShortWayAcrossTheWrap() {
    ViewTrack t = ViewTrack.of(List.of(view(0, 170, 70, 0), view(10, -170, 70, 0)));
    assertEquals(180, t.look(5)[0], 1e-4);
  }

  @Test
  void samplerWritesChangesAtMostEveryFewMilliseconds() {
    ViewSampler s = new ViewSampler();
    long ms = 1_000_000L;
    PlayerViewState a = new PlayerViewState(0, 0, 70, 0);
    PlayerViewState b = new PlayerViewState(5, 0, 70, 0);
    assertEquals(a, s.sample(0, a));
    assertNull(s.sample(4 * ms, b)); // too soon
    assertEquals(b, s.sample(9 * ms, b)); // written on a later frame
    assertNull(s.sample(30 * ms, b)); // unchanged
    PlayerViewState f5 = new PlayerViewState(5, 0, 70, 1);
    assertEquals(f5, s.sample(31 * ms, f5)); // perspective changes go at once
  }
}
