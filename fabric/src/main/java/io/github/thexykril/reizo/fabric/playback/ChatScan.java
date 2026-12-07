/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.ProtocolPhase;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The chat of the open recording (ADR 0040), for captions: its chat packets are kept when the
 * replay opens and read when captions are asked for, with the registries of the world shown.
 */
public final class ChatScan {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Captions");

  /** A chat message at a replay time; {@code player} is false for server messages. */
  public record Line(long replayMs, String sender, String message, boolean player) {}

  private static List<Frame> chat = List.of();

  private ChatScan() {}

  /** Packet ids of the chat packets in the play protocol, with whether they are player chat. */
  private static Map<Integer, Boolean> chatIds() {
    Map<Integer, Boolean> ids = new HashMap<>();
    GameProtocols.CLIENTBOUND_TEMPLATE
        .details()
        .listPackets(
            (type, id) -> {
              String name = type.id().getPath();
              if (name.equals("system_chat")) {
                ids.put(id, false);
              } else if (name.equals("player_chat") || name.equals("disguised_chat")) {
                ids.put(id, true);
              }
            });
    return ids;
  }

  /** Keeps the chat packets of a recording that opened. */
  static void collect(List<Frame> frames) {
    Map<Integer, Boolean> ids = chatIds();
    List<Frame> found = new ArrayList<>();
    for (Frame f : frames) {
      if (f.typeId() != FrameType.PACKET.id()
          || f.payload().length < 2
          || f.packetPhase() != ProtocolPhase.PLAY) {
        continue;
      }
      if (ids.containsKey(varInt(f.payload(), 1))) {
        found.add(f);
      }
    }
    chat = List.copyOf(found);
  }

  /** Forgets the chat of a recording that closed. */
  static void clear() {
    chat = List.of();
  }

  /**
   * The chat messages of the open recording in time order; with {@code all} false only what
   * players said. Empty when no world is shown (the registries are needed to read them).
   */
  public static List<Line> lines(boolean all) {
    Minecraft mc = Minecraft.getInstance();
    if (mc.getConnection() == null || chat.isEmpty()) {
      return List.of();
    }
    RegistryAccess access = mc.getConnection().registryAccess();
    var play = GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(access));
    List<Line> out = new ArrayList<>();
    int failed = 0;
    for (Frame f : chat) {
      ByteBuf buf = Unpooled.wrappedBuffer(f.payload(), 1, f.payload().length - 1);
      try {
        Packet<?> p = play.codec().decode(buf);
        Line line = line(f.timeMs(), p);
        if (line != null && (all || line.player()) && !line.message().isBlank()) {
          out.add(line);
        }
      } catch (RuntimeException e) {
        failed++;
      } finally {
        buf.release();
      }
    }
    if (failed > 0) {
      LOGGER.info("Could not read {} of {} chat messages for captions", failed, chat.size());
    }
    return out;
  }

  private static Line line(long timeMs, Packet<?> p) {
    if (p instanceof ClientboundSystemChatPacket s) {
      // The action bar comes as system chat too; it is not chat.
      return s.overlay() ? null : new Line(timeMs, "", s.content().getString(), false);
    }
    if (p instanceof ClientboundPlayerChatPacket c) {
      Object unsigned = c.unsignedContent();
      if (unsigned instanceof java.util.Optional<?> o) {
        unsigned = o.orElse(null);
      }
      String text =
          unsigned instanceof Component u ? u.getString() : c.body().content();
      return new Line(timeMs, c.chatType().name().getString(), text, true);
    }
    if (p instanceof ClientboundDisguisedChatPacket d) {
      return new Line(timeMs, d.chatType().name().getString(), d.message().getString(), true);
    }
    return null;
  }

  private static int varInt(byte[] bytes, int from) {
    int value = 0;
    for (int i = from, shift = 0; i < bytes.length && shift < 35; i++, shift += 7) {
      value |= (bytes[i] & 0x7F) << shift;
      if ((bytes[i] & 0x80) == 0) {
        return value;
      }
    }
    return -1;
  }
}
