/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.PlayerAttackState;
import io.github.thexykril.reizo.core.format.PlayerInputState;
import io.github.thexykril.reizo.core.recording.InputSampler;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class InputTrackTest {
  private static final int W = PlayerInputState.FORWARD;
  private static final int LMB = PlayerInputState.ATTACK;
  private static final int RMB = PlayerInputState.USE;

  /** Frames as the recorder writes them: one per change of the held keys. */
  private static List<Frame> record(int[][] timeAndHeld) {
    InputSampler sampler = new InputSampler();
    List<Frame> frames = new ArrayList<>();
    for (int[] th : timeAndHeld) {
      PlayerInputState s = sampler.sample(th[1]);
      if (s != null) {
        frames.add(new Frame(th[0], FrameType.PLAYER_INPUT.id(), s.encode()));
      }
    }
    return frames;
  }

  @Test
  void stateRoundTripsAndRejectsUnknownLayouts() throws FormatException {
    PlayerInputState s = new PlayerInputState(W | PlayerInputState.JUMP | LMB, LMB);
    assertEquals(s, PlayerInputState.decode(s.encode()));
    byte[] bytes = s.encode();
    bytes[0] = 9;
    assertThrows(FormatException.class, () -> PlayerInputState.decode(bytes));
    assertThrows(FormatException.class, () -> PlayerInputState.decode(new byte[] {1, 0}));
  }

  @Test
  void samplerWritesChangesAndCountsPresses() {
    InputSampler sampler = new InputSampler();
    // Held when the recording starts: recorded as held, not as a click.
    assertEquals(new PlayerInputState(LMB, 0), sampler.sample(LMB));
    assertNull(sampler.sample(LMB));
    assertEquals(new PlayerInputState(0, 0), sampler.sample(0));
    assertEquals(new PlayerInputState(LMB | RMB, LMB | RMB), sampler.sample(LMB | RMB));
    assertEquals(new PlayerInputState(RMB, 0), sampler.sample(RMB));
    sampler.reset();
    assertEquals(new PlayerInputState(RMB, 0), sampler.sample(RMB));
  }

  @Test
  void heldKeysHoldUntilTheNextSample() {
    InputTrack t = InputTrack.of(record(new int[][] {{100, W}, {300, W | LMB}, {400, 0}}));
    assertEquals(0, t.held(50));
    assertEquals(W, t.held(100));
    assertEquals(W, t.held(299));
    assertEquals(W | LMB, t.held(350));
    assertEquals(0, t.held(10_000));
  }

  @Test
  void clicksAreCountedOverTheLastSecond() {
    // Clicks at 0, 100, 200 and 1500.
    InputTrack t =
        InputTrack.of(
            record(
                new int[][] {
                  {0, 0},
                  {1, LMB},
                  {50, 0},
                  {100, LMB},
                  {150, 0},
                  {200, LMB},
                  {250, 0},
                  {1500, LMB},
                  {1550, 0},
                  {1600, RMB}
                }));
    assertArrayEquals(new int[] {1, 100, 200}, t.clicks(LMB, 1000, InputTrack.CPS_WINDOW_MS));
    assertArrayEquals(new int[] {100, 200}, t.clicks(LMB, 1001, InputTrack.CPS_WINDOW_MS));
    assertArrayEquals(new int[] {1500}, t.clicks(LMB, 2000, InputTrack.CPS_WINDOW_MS));
    assertEquals(0, t.clicks(LMB, 0, InputTrack.CPS_WINDOW_MS).length);
    assertArrayEquals(new int[] {1600}, t.clicks(RMB, 1700, InputTrack.CPS_WINDOW_MS));
  }

  @Test
  void olderRecordingsHaveNone() {
    assertTrue(InputTrack.of(List.of()).isEmpty());
    assertTrue(InputTrack.empty().isEmpty());
  }

  private static Frame attack(int timeMs, float reach) {
    return new Frame(
        timeMs, FrameType.PLAYER_ATTACK.id(), new PlayerAttackState(42, reach).encode());
  }

  @Test
  void attackStateRoundTripsAndRejectsBadReach() throws FormatException {
    PlayerAttackState s = new PlayerAttackState(7, 2.87f);
    assertEquals(s, PlayerAttackState.decode(s.encode()));
    assertThrows(
        FormatException.class,
        () -> PlayerAttackState.decode(new PlayerAttackState(7, Float.NaN).encode()));
    assertThrows(
        FormatException.class,
        () -> PlayerAttackState.decode(new PlayerAttackState(7, -1).encode()));
  }

  @Test
  void lastReachSkipsAttacksWithoutAHitPoint() {
    InputTrack t = InputTrack.of(List.of(attack(100, 2.5f), attack(300, 0), attack(500, 3.1f)));
    assertTrue(t.hasAttacks());
    assertEquals(-1, t.lastReach(99));
    int i = t.lastReach(400);
    assertEquals(100, t.attackTimeMs(i));
    assertEquals(2.5f, t.attackReach(i));
    assertEquals(3.1f, t.attackReach(t.lastReach(500)));
    assertFalse(InputTrack.empty().hasAttacks());
  }
}
