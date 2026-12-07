/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.format;

/**
 * Kinds of frames stored in a recording stream.
 *
 * <p>The numeric {@link #id()} is part of the on-disk format. Never renumber or reuse an id; add
 * new constants with new ids and bump {@link StreamFormat#VERSION} if readers must understand them.
 * Readers skip frames with unknown ids, so adding a type is backward compatible for old readers.
 */
public enum FrameType {
  /**
   * A clientbound packet exactly as the client decoded it: payload is {@code [protocol byte][packet
   * id + body]}. See {@link ProtocolPhase}.
   */
  PACKET(1),
  /**
   * The local player's own state for one client tick. The server never echoes this back to the
   * client, so it has to be recorded separately. Payload layout is owned by the game adapter.
   */
  LOCAL_PLAYER(2),
  /** A user marker (bookmark). Payload is a UTF-8 label. */
  MARKER(3),
  /**
   * Marks that frames before this point were synthesized from a cache, not observed live (for
   * example configuration data replayed when a recording starts mid-session). Payload empty.
   */
  LIVE_START(4),
  /**
   * What the local player's HUD showed (hotbar, selected slot, health, food, armor, experience,
   * air), written whenever it changes. Payload: {@link PlayerHudState}.
   */
  PLAYER_HUD(5),
  /**
   * The inventory or container screen the local player has open, with its slots and the mouse,
   * written whenever it changes. Payload: {@link PlayerScreenState}.
   */
  PLAYER_SCREEN(6),
  /**
   * Where the local player looked on one rendered frame, with the field of view and the camera
   * perspective (F5), written whenever it changes (at most every few milliseconds). Ticks are too
   * coarse for the view: mouse turns happen between them. Payload: {@link PlayerViewState}.
   */
  PLAYER_VIEW(7),
  /**
   * Which movement and mouse keys the local player held, and the clicks they made, written on
   * rendered frames where that changed. HUD widgets (keystrokes, clicks per second) show them in
   * replays. Payload: {@link PlayerInputState}.
   */
  PLAYER_INPUT(8),
  /**
   * The local player attacked an entity: which one and from how far, for the reach HUD widget in
   * replays. A server never says who swung at what from where. Payload: {@link PlayerAttackState}.
   */
  PLAYER_ATTACK(9),
  /**
   * The recording computer's state that HUD widgets show: the game's memory use and the battery,
   * written at most once a second when it changed. Payload: {@link SystemState}.
   */
  PLAYER_SYSTEM(10);

  private final int id;

  FrameType(int id) {
    this.id = id;
  }

  public int id() {
    return id;
  }

  /** Returns the type for an id, or {@code null} if this reader does not know it. */
  public static FrameType byId(int id) {
    for (FrameType type : values()) {
      if (type.id == id) {
        return type;
      }
    }
    return null;
  }
}
