/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.format;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;

/**
 * Payload of a {@link FrameType#PLAYER_INPUT} frame: the keys the recording player held on one
 * rendered frame and the clicks they made since the previous one.
 *
 * @param held a bit per key ({@link #FORWARD} to {@link #USE}) held down
 * @param clicks a bit per button ({@link #ATTACK}, {@link #USE}) pressed since the last frame
 */
public record PlayerInputState(int held, int clicks) {
  /** Payload layout version, first byte of the payload. */
  public static final int LAYOUT_VERSION = 1;

  public static final int FORWARD = 1;
  public static final int LEFT = 1 << 1;
  public static final int BACK = 1 << 2;
  public static final int RIGHT = 1 << 3;
  public static final int JUMP = 1 << 4;
  public static final int SPRINT = 1 << 5;
  public static final int SNEAK = 1 << 6;
  public static final int ATTACK = 1 << 7;
  public static final int USE = 1 << 8;

  /** Every key this layout knows. */
  public static final int ALL = (1 << 9) - 1;

  private static final int SIZE = 1 + 2 + 2;

  public PlayerInputState {
    held &= ALL;
    clicks &= ATTACK | USE;
  }

  /** Whether a key ({@link #FORWARD} ...) was held. */
  public boolean holds(int key) {
    return (held & key) != 0;
  }

  public byte[] encode() {
    return ByteBuffer.allocate(SIZE)
        .put((byte) LAYOUT_VERSION)
        .putShort((short) held)
        .putShort((short) clicks)
        .array();
  }

  public static PlayerInputState decode(byte[] payload) throws FormatException {
    ByteBuffer buf = ByteBuffer.wrap(payload);
    try {
      int version = buf.get() & 0xFF;
      if (version != LAYOUT_VERSION) {
        throw new FormatException("Unsupported player input layout " + version);
      }
      return new PlayerInputState(buf.getShort() & 0xFFFF, buf.getShort() & 0xFFFF);
    } catch (BufferUnderflowException e) {
      throw new FormatException("Truncated player input state", e);
    }
  }
}
