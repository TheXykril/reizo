/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.format;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;

/**
 * Payload of a {@link FrameType#PLAYER_VIEW} frame: what the recording player's camera showed on
 * one rendered frame.
 *
 * @param yRot yaw in degrees, as the player's view had it (not wrapped)
 * @param xRot pitch in degrees
 * @param fov the field of view the frame was drawn with, in degrees, after sprinting, zoom and
 *     other effects
 * @param perspective {@link #FIRST_PERSON}, {@link #THIRD_PERSON_BACK} or {@link
 *     #THIRD_PERSON_FRONT}
 */
public record PlayerViewState(float yRot, float xRot, float fov, int perspective) {
  /** Payload layout version, first byte of the payload. */
  public static final int LAYOUT_VERSION = 1;

  public static final int FIRST_PERSON = 0;
  public static final int THIRD_PERSON_BACK = 1;
  public static final int THIRD_PERSON_FRONT = 2;

  private static final int SIZE = 1 + 4 + 4 + 4 + 1;

  public byte[] encode() {
    return ByteBuffer.allocate(SIZE)
        .put((byte) LAYOUT_VERSION)
        .putFloat(yRot)
        .putFloat(xRot)
        .putFloat(fov)
        .put((byte) perspective)
        .array();
  }

  public static PlayerViewState decode(byte[] payload) throws FormatException {
    ByteBuffer buf = ByteBuffer.wrap(payload);
    try {
      int version = buf.get() & 0xFF;
      if (version != LAYOUT_VERSION) {
        throw new FormatException("Unsupported player view layout " + version);
      }
      float yRot = buf.getFloat();
      float xRot = buf.getFloat();
      float fov = buf.getFloat();
      int perspective = buf.get() & 0xFF;
      if (perspective > THIRD_PERSON_FRONT) {
        throw new FormatException("Bad perspective " + perspective);
      }
      return new PlayerViewState(yRot, xRot, fov, perspective);
    } catch (BufferUnderflowException e) {
      throw new FormatException("Truncated player view state", e);
    }
  }
}
