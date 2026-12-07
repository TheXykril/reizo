/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.format;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PlayerHudStateTest {
  private static PlayerHudState sample(byte[] items) {
    return new PlayerHudState(
        4,
        0,
        PlayerHudState.FLAG_HARDCORE,
        17.5f,
        20f,
        4f,
        13,
        2.5f,
        15,
        30,
        0.25f,
        120,
        300,
        items);
  }

  @Test
  void roundTrip() throws FormatException {
    PlayerHudState state = sample(new byte[] {1, 2, 3, 4});
    PlayerHudState back = PlayerHudState.decode(state.encode());
    assertEquals(state, back);
    assertEquals(4, back.selectedSlot());
    assertEquals(17.5f, back.health());
    assertTrue(back.has(PlayerHudState.FLAG_HARDCORE));
    assertEquals(120, back.air());
  }

  @Test
  void negativeAirSurvives() throws FormatException {
    PlayerHudState drowning =
        new PlayerHudState(0, 0, 0, 1, 20, 0, 20, 0, 0, 0, 0, -10, 300, new byte[0]);
    assertEquals(-10, PlayerHudState.decode(drowning.encode()).air());
  }

  @Test
  void fpsRoundTripsAndOlderFilesHaveNone() throws FormatException {
    PlayerHudState withFps =
        new PlayerHudState(0, 0, 0, 20, 20, 0, 20, 0, 0, 0, 0, 300, 300, new byte[] {7}, 144);
    assertEquals(144, PlayerHudState.decode(withFps.encode()).fps());
    // Files written before the frame rate was recorded end after the items.
    byte[] bytes = withFps.encode();
    // (2 bytes of frame rate, then 4 of an empty inventory's length.)
    PlayerHudState old = PlayerHudState.decode(Arrays.copyOf(bytes, bytes.length - 6));
    assertEquals(0, old.fps());
    assertEquals(7, old.items()[0]);
    assertNotEquals(withFps, old);
  }

  @Test
  void inventoryRoundTripsAndOlderFilesHaveNone() throws FormatException {
    PlayerHudState full =
        new PlayerHudState(
            0, 0, 0, 20, 20, 0, 20, 0, 0, 0, 0, 300, 300, new byte[] {7}, 60, new byte[] {4, 5});
    PlayerHudState back = PlayerHudState.decode(full.encode());
    assertEquals(full, back);
    assertArrayEquals(new byte[] {4, 5}, back.inventory());
    // Files written before the inventory was recorded end after the frame rate.
    byte[] bytes = full.encode();
    PlayerHudState old = PlayerHudState.decode(Arrays.copyOf(bytes, bytes.length - 6));
    assertEquals(60, old.fps());
    assertEquals(0, old.inventory().length);
    assertNotEquals(full, old);
  }

  @Test
  void rejectsBadInventoryLength() {
    byte[] bytes =
        new PlayerHudState(
                0, 0, 0, 20, 20, 0, 20, 0, 0, 0, 0, 300, 300, new byte[] {7}, 60, new byte[] {4})
            .encode();
    bytes[bytes.length - 2] = 9; // the length's low byte: 9 bytes promised, 1 there
    assertThrows(FormatException.class, () -> PlayerHudState.decode(bytes));
  }

  @Test
  void itemsTakePartInEquality() {
    assertNotEquals(sample(new byte[] {1}), sample(new byte[] {2}));
    assertEquals(sample(new byte[] {1}), sample(new byte[] {1}));
  }

  @Test
  void rejectsTruncatedOrUnknownPayloads() {
    byte[] bytes = sample(new byte[] {1, 2, 3}).encode();
    assertThrows(
        FormatException.class, () -> PlayerHudState.decode(Arrays.copyOf(bytes, bytes.length - 9)));
    bytes[0] = 99;
    assertThrows(FormatException.class, () -> PlayerHudState.decode(bytes));
  }
}
