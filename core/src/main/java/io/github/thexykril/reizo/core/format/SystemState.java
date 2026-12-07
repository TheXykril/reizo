/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.format;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;

/**
 * Payload of a {@link FrameType#PLAYER_SYSTEM} frame: what the memory and battery HUD widgets
 * showed while recording.
 *
 * @param usedMemory bytes of the game's heap in use
 * @param maxMemory the most heap the game may use, in bytes
 * @param batteryPercent the battery's charge, 0 to 100, or {@link #NO_BATTERY}
 * @param batteryFlags {@link #CHARGING}, {@link #SAVER}
 * @param batteryRemaining the battery's time left as the battery widget reads it (its own unit), or
 *     -1
 */
public record SystemState(
    long usedMemory, long maxMemory, int batteryPercent, int batteryFlags, int batteryRemaining) {
  /** Payload layout version, first byte of the payload. */
  public static final int LAYOUT_VERSION = 1;

  public static final int NO_BATTERY = -1;
  public static final int CHARGING = 1;
  public static final int SAVER = 2;

  private static final int SIZE = 1 + 8 + 8 + 1 + 1 + 4;

  public boolean hasBattery() {
    return batteryPercent != NO_BATTERY;
  }

  public byte[] encode() {
    return ByteBuffer.allocate(SIZE)
        .put((byte) LAYOUT_VERSION)
        .putLong(usedMemory)
        .putLong(maxMemory)
        .put((byte) Math.max(-1, Math.min(100, batteryPercent)))
        .put((byte) batteryFlags)
        .putInt(batteryRemaining)
        .array();
  }

  public static SystemState decode(byte[] payload) throws FormatException {
    ByteBuffer buf = ByteBuffer.wrap(payload);
    try {
      int version = buf.get() & 0xFF;
      if (version != LAYOUT_VERSION) {
        throw new FormatException("Unsupported system state layout " + version);
      }
      long used = buf.getLong();
      long max = buf.getLong();
      int percent = buf.get();
      int flags = buf.get() & 0xFF;
      int remaining = buf.getInt();
      if (used < 0 || max < 0 || percent < NO_BATTERY || percent > 100) {
        throw new FormatException("Bad system state");
      }
      return new SystemState(used, max, percent, flags, remaining);
    } catch (BufferUnderflowException e) {
      throw new FormatException("Truncated system state", e);
    }
  }
}
