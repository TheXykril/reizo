/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.capture;

import io.github.thexykril.reizo.core.format.PlayerInputState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

/**
 * Reads which movement and mouse keys the local player holds, for {@link
 * io.github.thexykril.reizo.core.format.FrameType#PLAYER_INPUT} frames, and maps a key binding to
 * its {@link PlayerInputState} bit for playback. Client thread only.
 */
public final class InputCapture {
  private InputCapture() {}

  /** The keys held now, as {@link PlayerInputState} bits. */
  public static int held(Minecraft mc) {
    Options o = mc.options;
    if (o == null) {
      return 0;
    }
    int held = 0;
    held |= o.keyUp.isDown() ? PlayerInputState.FORWARD : 0;
    held |= o.keyLeft.isDown() ? PlayerInputState.LEFT : 0;
    held |= o.keyDown.isDown() ? PlayerInputState.BACK : 0;
    held |= o.keyRight.isDown() ? PlayerInputState.RIGHT : 0;
    held |= o.keyJump.isDown() ? PlayerInputState.JUMP : 0;
    held |= o.keySprint.isDown() ? PlayerInputState.SPRINT : 0;
    held |= o.keyShift.isDown() ? PlayerInputState.SNEAK : 0;
    held |= o.keyAttack.isDown() ? PlayerInputState.ATTACK : 0;
    held |= o.keyUse.isDown() ? PlayerInputState.USE : 0;
    return held;
  }

  /** The {@link PlayerInputState} bit of a key binding, or 0 for one that is not recorded. */
  public static int bit(Minecraft mc, KeyMapping key) {
    Options o = mc.options;
    if (o == null || key == null) {
      return 0;
    }
    if (key == o.keyUp) {
      return PlayerInputState.FORWARD;
    } else if (key == o.keyLeft) {
      return PlayerInputState.LEFT;
    } else if (key == o.keyDown) {
      return PlayerInputState.BACK;
    } else if (key == o.keyRight) {
      return PlayerInputState.RIGHT;
    } else if (key == o.keyJump) {
      return PlayerInputState.JUMP;
    } else if (key == o.keySprint) {
      return PlayerInputState.SPRINT;
    } else if (key == o.keyShift) {
      return PlayerInputState.SNEAK;
    } else if (key == o.keyAttack) {
      return PlayerInputState.ATTACK;
    } else if (key == o.keyUse) {
      return PlayerInputState.USE;
    }
    return 0;
  }
}
