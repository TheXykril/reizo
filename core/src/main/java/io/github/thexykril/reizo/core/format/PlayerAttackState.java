/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.format;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;

/**
 * Payload of a {@link FrameType#PLAYER_ATTACK} frame: the recording player attacked an entity.
 *
 * @param targetId the attacked entity's id in the recording
 * @param reach the distance from the player's eyes to where the attack hit, in blocks; 0 when the
 *     hit point was not known
 */
public record PlayerAttackState(int targetId, float reach) {
  /** Payload layout version, first byte of the payload. */
  public static final int LAYOUT_VERSION = 1;

  private static final int SIZE = 1 + 4 + 4;

  public byte[] encode() {
    return ByteBuffer.allocate(SIZE)
        .put((byte) LAYOUT_VERSION)
        .putInt(targetId)
        .putFloat(reach)
        .array();
  }

  public static PlayerAttackState decode(byte[] payload) throws FormatException {
    ByteBuffer buf = ByteBuffer.wrap(payload);
    try {
      int version = buf.get() & 0xFF;
      if (version != LAYOUT_VERSION) {
        throw new FormatException("Unsupported player attack layout " + version);
      }
      int target = buf.getInt();
      float reach = buf.getFloat();
      if (!Float.isFinite(reach) || reach < 0 || reach > 1024) {
        throw new FormatException("Bad attack reach " + reach);
      }
      return new PlayerAttackState(target, reach);
    } catch (BufferUnderflowException e) {
      throw new FormatException("Truncated player attack state", e);
    }
  }
}
