/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.thexykril.reizo.core.format.PlayerScreenState;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScreenMouseTrackTest {
  private static ReplayScript.Entry sample(int timeMs, int kind, float x, float y) {
    return new ReplayScript.Entry(
        timeMs,
        ReplayScript.Kind.PLAYER_SCREEN,
        new PlayerScreenState(kind, "", new byte[0], x, y, null).encode());
  }

  @Test
  void glidesOverTheLastTickBeforeASample() {
    ScreenMouseTrack t =
        ScreenMouseTrack.of(
            List.of(
                sample(0, PlayerScreenState.INVENTORY, 0, 0),
                sample(50, PlayerScreenState.INVENTORY, 0.5f, 0.2f),
                sample(500, PlayerScreenState.INVENTORY, 1, 0.2f)));
    assertNull(t.at(-1));
    assertEquals(0.25f, t.at(25)[0], 1e-6);
    assertEquals(0.1f, t.at(25)[1], 1e-6);
    // Still from 50 to 450, then one tick's move.
    assertEquals(0.5f, t.at(300)[0], 1e-6);
    assertEquals(0.75f, t.at(475)[0], 1e-6);
    assertEquals(1f, t.at(900)[0], 1e-6);
  }

  @Test
  void aNewScreenStartsWhereItsMouseWas() {
    ScreenMouseTrack t =
        ScreenMouseTrack.of(
            List.of(
                sample(0, PlayerScreenState.INVENTORY, 0, 0),
                sample(50, PlayerScreenState.NONE, 0, 0),
                sample(100, PlayerScreenState.CONTAINER, 0.8f, 0.8f),
                sample(150, PlayerScreenState.INVENTORY, 0.2f, 0.2f)));
    assertEquals(0f, t.at(25)[0], 1e-6);
    assertEquals(0.8f, t.at(125)[0], 1e-6);
  }
}
