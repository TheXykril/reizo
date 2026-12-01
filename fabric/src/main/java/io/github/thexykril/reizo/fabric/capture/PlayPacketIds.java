/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.capture;

import net.minecraft.network.protocol.game.GamePacketTypes;
import net.minecraft.network.protocol.game.GameProtocols;

/** Ids of clientbound play packets, read from the encoded bytes without decoding them. */
public final class PlayPacketIds {
  private static final int LOGIN = idOf(GamePacketTypes.CLIENTBOUND_LOGIN);

  private PlayPacketIds() {}

  /** Whether encoded clientbound play packet bytes are the level login packet. */
  public static boolean isLogin(byte[] packetBytes) {
    return LOGIN >= 0 && peekId(packetBytes) == LOGIN;
  }

  private static int idOf(net.minecraft.network.protocol.PacketType<?> wanted) {
    int[] id = {-1};
    GameProtocols.CLIENTBOUND_TEMPLATE
        .details()
        .listPackets(
            (type, networkId) -> {
              if (type == wanted) {
                id[0] = networkId;
              }
            });
    return id[0];
  }

  /** The packet id: the leading VarInt, or -1 when the bytes hold none. */
  public static int peekId(byte[] bytes) {
    int value = 0;
    for (int i = 0, shift = 0; i < bytes.length && shift < 35; i++, shift += 7) {
      value |= (bytes[i] & 0x7F) << shift;
      if ((bytes[i] & 0x80) == 0) {
        return value;
      }
    }
    return -1;
  }
}
