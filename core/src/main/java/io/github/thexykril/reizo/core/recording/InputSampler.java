/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.recording;

import io.github.thexykril.reizo.core.format.PlayerInputState;

/**
 * Decides which rendered frames' inputs to record: those where the held keys changed. A key going
 * down on attack or use counts as a click. Every frame is offered.
 */
public final class InputSampler {
  private static final int BUTTONS = PlayerInputState.ATTACK | PlayerInputState.USE;

  private int last = -1;

  /**
   * Returns the state to record for a frame on which {@code held} keys were down, or null when
   * nothing changed.
   */
  public PlayerInputState sample(int held) {
    held &= PlayerInputState.ALL;
    if (held == last) {
      return null;
    }
    // Keys already down when a recording or segment starts were not clicked in it.
    int clicks = last < 0 ? 0 : held & ~last & BUTTONS;
    last = held;
    return new PlayerInputState(held, clicks);
  }

  /** Writes the next frame whatever it holds (a new recording or segment starts). */
  public void reset() {
    last = -1;
  }
}
