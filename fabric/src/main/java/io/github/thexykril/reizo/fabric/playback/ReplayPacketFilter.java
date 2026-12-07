/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.game.GameProtocols;

/**
 * Recorded packets a replay must not hand to the client, because they would make it act on the
 * real world instead of showing the recording: leave (a recorded kick or a network's transfer to
 * another server's address), store or send cookies, ask about a server resource pack, open a dialog
 * or the code of conduct screen, show the End's credits, or answer pings the replay server did not
 * send. Networks send
 * several of these when they move a player to another server, which ended replays with an error.
 *
 * <p>Matched by packet name, so the same list works on every Minecraft version (a name a version
 * does not have is skipped).
 */
final class ReplayPacketFilter {
  private static final Set<String> DROPPED =
      Set.of(
          "disconnect",
          "transfer",
          "store_cookie",
          "cookie_request",
          "resource_pack_push",
          "resource_pack_pop",
          "show_dialog",
          "clear_dialog",
          "code_of_conduct",
          "keep_alive",
          "ping");

  /**
   * The game event that ends the game in the End (the credits, then a respawn the client asks for).
   * Its number is part of the protocol and the same in every version.
   */
  private static final int WIN_GAME_EVENT = 4;

  private static final Set<Integer> PLAY = new HashSet<>();
  private static int gameEventId = -1;
  private static final Set<Integer> CONFIGURATION = new HashSet<>();

  static {
    GameProtocols.CLIENTBOUND_TEMPLATE
        .details()
        .listPackets(
            (type, id) -> {
              if (DROPPED.contains(type.id().getPath())) {
                PLAY.add(id);
              }
              if (type.id().getPath().equals("game_event")) {
                gameEventId = id;
              }
            });
    ConfigurationProtocols.CLIENTBOUND_TEMPLATE
        .details()
        .listPackets(
            (type, id) -> {
              if (DROPPED.contains(type.id().getPath())) {
                CONFIGURATION.add(id);
              }
            });
  }

  private ReplayPacketFilter() {}

  /** Whether a recorded play packet (id + body) is left out of the replay. */
  static boolean dropPlay(byte[] packet) {
    int id = id(packet);
    return PLAY.contains(id) || (id == gameEventId && isWinGame(packet));
  }

  /**
   * The recorded player leaving the End: the client would open the credits over the replay (and
   * over the render screen, stopping an export), waiting to be closed. The respawn into the
   * overworld that followed is recorded and plays as usual.
   */
  private static boolean isWinGame(byte[] packet) {
    int at = idLength(packet);
    return at > 0 && at < packet.length && (packet[at] & 0xFF) == WIN_GAME_EVENT;
  }

  private static int idLength(byte[] packet) {
    for (int i = 0; i < Math.min(5, packet.length); i++) {
      if ((packet[i] & 0x80) == 0) {
        return i + 1;
      }
    }
    return -1;
  }

  /** Whether a recorded configuration packet (id + body) is left out of the replay. */
  static boolean dropConfiguration(byte[] packet) {
    return CONFIGURATION.contains(id(packet));
  }

  /** The packet id: the VarInt the packet starts with, or -1 if it is cut short. */
  static int id(byte[] packet) {
    int value = 0;
    for (int i = 0; i < Math.min(5, packet.length); i++) {
      int b = packet[i];
      value |= (b & 0x7F) << (7 * i);
      if ((b & 0x80) == 0) {
        return value;
      }
    }
    return -1;
  }
}
