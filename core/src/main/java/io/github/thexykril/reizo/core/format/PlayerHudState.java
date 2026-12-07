/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.format;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Payload of a {@link FrameType#PLAYER_HUD} frame: what the recording player's HUD showed. Playback
 * draws the recorded player's HUD from it in first-person view. Written only when something
 * changes.
 *
 * @param selectedSlot hotbar slot in hand, 0 to 8
 * @param gameMode the game's own game mode id (0 survival, 1 creative, 2 adventure, 3 spectator)
 * @param flags {@link #FLAG_HARDCORE}
 * @param items the hotbar's nine stacks and the offhand stack, encoded by the game adapter
 * @param fps the frame rate the player's game showed (its FPS counter), 0 when unknown (older
 *     files)
 * @param inventory the main inventory's 27 stacks (slots 9 to 35), encoded like {@code items};
 *     empty when unknown (older files). HUD widgets that count or show the inventory read it.
 */
public record PlayerHudState(
    int selectedSlot,
    int gameMode,
    int flags,
    float health,
    float maxHealth,
    float absorption,
    int food,
    float saturation,
    int armor,
    int experienceLevel,
    float experienceProgress,
    int air,
    int maxAir,
    byte[] items,
    int fps,
    byte[] inventory) {

  private static final byte[] NONE = new byte[0];

  public PlayerHudState {
    inventory = inventory == null ? NONE : inventory;
  }

  /** A state without the main inventory. */
  public PlayerHudState(
      int selectedSlot,
      int gameMode,
      int flags,
      float health,
      float maxHealth,
      float absorption,
      int food,
      float saturation,
      int armor,
      int experienceLevel,
      float experienceProgress,
      int air,
      int maxAir,
      byte[] items,
      int fps) {
    this(
        selectedSlot,
        gameMode,
        flags,
        health,
        maxHealth,
        absorption,
        food,
        saturation,
        armor,
        experienceLevel,
        experienceProgress,
        air,
        maxAir,
        items,
        fps,
        NONE);
  }

  /** A state without a known frame rate. */
  public PlayerHudState(
      int selectedSlot,
      int gameMode,
      int flags,
      float health,
      float maxHealth,
      float absorption,
      int food,
      float saturation,
      int armor,
      int experienceLevel,
      float experienceProgress,
      int air,
      int maxAir,
      byte[] items) {
    this(
        selectedSlot,
        gameMode,
        flags,
        health,
        maxHealth,
        absorption,
        food,
        saturation,
        armor,
        experienceLevel,
        experienceProgress,
        air,
        maxAir,
        items,
        0);
  }

  /** Payload layout version, first byte of the payload. */
  public static final int LAYOUT_VERSION = 1;

  public static final int FLAG_HARDCORE = 1;

  public boolean has(int flag) {
    return (flags & flag) != 0;
  }

  public byte[] encode() {
    ByteBuffer buf =
        ByteBuffer.allocate(
            1
                + 3
                + 4 * 3
                + 1
                + 4
                + 1
                + 4
                + 4
                + 2
                + 2
                + 4
                + items.length
                + 2
                + 4
                + inventory.length);
    buf.put((byte) LAYOUT_VERSION)
        .put((byte) selectedSlot)
        .put((byte) gameMode)
        .put((byte) flags)
        .putFloat(health)
        .putFloat(maxHealth)
        .putFloat(absorption)
        .put((byte) Math.max(0, Math.min(255, food)))
        .putFloat(saturation)
        .put((byte) Math.max(0, Math.min(255, armor)))
        .putInt(experienceLevel)
        .putFloat(experienceProgress)
        .putShort((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, air)))
        .putShort((short) Math.max(0, Math.min(Short.MAX_VALUE, maxAir)))
        .putInt(items.length)
        .put(items)
        .putShort((short) Math.max(0, Math.min(0xFFFF, fps)))
        .putInt(inventory.length)
        .put(inventory);
    return buf.array();
  }

  public static PlayerHudState decode(byte[] payload) throws FormatException {
    ByteBuffer buf = ByteBuffer.wrap(payload);
    try {
      int version = buf.get() & 0xFF;
      if (version != LAYOUT_VERSION) {
        throw new FormatException("Unsupported player HUD layout " + version);
      }
      int selected = buf.get() & 0xFF;
      int gameMode = buf.get() & 0xFF;
      int flags = buf.get() & 0xFF;
      float health = buf.getFloat();
      float maxHealth = buf.getFloat();
      float absorption = buf.getFloat();
      int food = buf.get() & 0xFF;
      float saturation = buf.getFloat();
      int armor = buf.get() & 0xFF;
      int level = buf.getInt();
      float progress = buf.getFloat();
      int air = buf.getShort();
      int maxAir = buf.getShort();
      int length = buf.getInt();
      if (length < 0 || length > buf.remaining()) {
        throw new FormatException("Bad player HUD item length " + length);
      }
      byte[] items = new byte[length];
      buf.get(items);
      // Added later: older files end after the items.
      int fps = buf.remaining() >= 2 ? buf.getShort() & 0xFFFF : 0;
      // Added later still: the main inventory.
      byte[] inventory = NONE;
      if (buf.remaining() >= 4) {
        int inventoryLength = buf.getInt();
        if (inventoryLength < 0 || inventoryLength > buf.remaining()) {
          throw new FormatException("Bad player HUD inventory length " + inventoryLength);
        }
        inventory = new byte[inventoryLength];
        buf.get(inventory);
      }
      return new PlayerHudState(
          selected,
          gameMode,
          flags,
          health,
          maxHealth,
          absorption,
          food,
          saturation,
          armor,
          level,
          progress,
          air,
          maxAir,
          items,
          fps,
          inventory);
    } catch (BufferUnderflowException e) {
      throw new FormatException("Truncated player HUD state", e);
    }
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof PlayerHudState s
        && selectedSlot == s.selectedSlot
        && gameMode == s.gameMode
        && flags == s.flags
        && Float.compare(health, s.health) == 0
        && Float.compare(maxHealth, s.maxHealth) == 0
        && Float.compare(absorption, s.absorption) == 0
        && food == s.food
        && Float.compare(saturation, s.saturation) == 0
        && armor == s.armor
        && experienceLevel == s.experienceLevel
        && Float.compare(experienceProgress, s.experienceProgress) == 0
        && air == s.air
        && maxAir == s.maxAir
        && fps == s.fps
        && Arrays.equals(items, s.items)
        && Arrays.equals(inventory, s.inventory);
  }

  @Override
  public int hashCode() {
    return 31 * java.util.Objects.hash(selectedSlot, health, food, experienceLevel, air)
        + Arrays.hashCode(items);
  }

  @Override
  public String toString() {
    return "PlayerHudState[slot="
        + selectedSlot
        + ", health="
        + health
        + ", food="
        + food
        + ", level="
        + experienceLevel
        + ", items="
        + items.length
        + " bytes]";
  }
}
