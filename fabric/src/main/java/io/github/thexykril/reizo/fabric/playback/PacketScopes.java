/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.playback.Supersession;
import io.github.thexykril.reizo.core.playback.Supersession.Scope;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.protocol.game.GameProtocols;

/**
 * Tells {@link Supersession} which play packets are about one chunk or one entity. Only the leading
 * fields are read, straight from the bytes, so a long recording is classified in moments: a chunk
 * packet starts with its x and z, a block change with its position, an entity packet with the
 * entity's id.
 */
final class PacketScopes implements Supersession.Classifier {
  /** Packets that start with an entity id (VarInt) and only affect that entity. */
  private static final Set<String> ENTITY_PACKETS =
      Set.of(
          "add_entity",
          "set_entity_data",
          "move_entity_pos",
          "move_entity_pos_rot",
          "move_entity_rot",
          "entity_position_sync",
          "rotate_head",
          "set_entity_motion",
          "set_equipment",
          "update_attributes",
          "update_mob_effect",
          "remove_mob_effect",
          "teleport_entity");

  private static final int CHUNK_LOAD = 1;
  private static final int CHUNK_FORGET = 2;
  private static final int BLOCK_POS = 3;
  private static final int SECTION_POS = 4;
  private static final int CHUNK_VARINTS = 5;
  private static final int ENTITY = 6;
  private static final int REMOVE = 7;

  private final Map<Integer, Integer> kinds = new HashMap<>();

  PacketScopes() {
    GameProtocols.CLIENTBOUND_TEMPLATE
        .details()
        .listPackets(
            (type, id) -> {
              String name = type.id().getPath();
              int kind =
                  switch (name) {
                    case "level_chunk_with_light" -> CHUNK_LOAD;
                    case "forget_level_chunk" -> CHUNK_FORGET;
                    case "block_update", "block_entity_data" -> BLOCK_POS;
                    case "section_blocks_update" -> SECTION_POS;
                    case "light_update" -> CHUNK_VARINTS;
                    case "remove_entities" -> REMOVE;
                    default -> ENTITY_PACKETS.contains(name) ? ENTITY : 0;
                  };
              if (kind != 0) {
                kinds.put(id, kind);
              }
            });
  }

  private int kind(byte[] p) {
    Integer k = kinds.get(new Reader(p).varInt());
    return k == null ? 0 : k;
  }

  @Override
  public Scope scope(byte[] packet) {
    return switch (kind(packet)) {
      case CHUNK_LOAD -> Scope.CHUNK_LOAD;
      case CHUNK_FORGET -> Scope.CHUNK_FORGET;
      case BLOCK_POS, SECTION_POS, CHUNK_VARINTS -> Scope.CHUNK_CHANGE;
      case ENTITY -> Scope.ENTITY;
      case REMOVE -> Scope.ENTITY_REMOVE;
      default -> Scope.OTHER;
    };
  }

  @Override
  public long key(byte[] packet, Scope scope) {
    Reader r = new Reader(packet);
    int kind = kinds.get(r.varInt());
    return switch (kind) {
      case CHUNK_LOAD -> chunk(r.int32(), r.int32());
      // ChunkPos.toLong: x in the low, z in the high 32 bits, as chunk() packs it.
      case CHUNK_FORGET -> r.int64();
      case BLOCK_POS -> {
        long pos = r.int64();
        yield chunk((int) (pos >> 38) >> 4, (int) ((pos << 26) >> 38) >> 4);
      }
      case SECTION_POS -> {
        long pos = r.int64();
        yield chunk((int) (pos >> 42), (int) ((pos << 22) >> 42));
      }
      case CHUNK_VARINTS -> chunk(r.varInt(), r.varInt());
      case ENTITY -> r.varInt();
      default -> throw new IllegalArgumentException("no key");
    };
  }

  @Override
  public int[] removed(byte[] packet) {
    Reader r = new Reader(packet);
    r.varInt();
    int count = r.varInt();
    if (count < 0 || count > packet.length) {
      return new int[0];
    }
    int[] ids = new int[count];
    for (int i = 0; i < count; i++) {
      ids[i] = r.varInt();
    }
    return ids;
  }

  private static long chunk(int x, int z) {
    return (x & 0xFFFFFFFFL) | ((long) z << 32);
  }

  private static final class Reader {
    private final byte[] b;
    private int pos;

    Reader(byte[] b) {
      this.b = b;
    }

    int varInt() {
      int value = 0;
      for (int shift = 0; shift < 35; shift += 7) {
        byte x = b[pos++];
        value |= (x & 0x7F) << shift;
        if ((x & 0x80) == 0) {
          return value;
        }
      }
      throw new IllegalArgumentException("VarInt too long");
    }

    int int32() {
      int v = (b[pos] & 0xFF) << 24 | (b[pos + 1] & 0xFF) << 16 | (b[pos + 2] & 0xFF) << 8 | (b[pos + 3] & 0xFF);
      pos += 4;
      return v;
    }

    long int64() {
      long v = 0;
      for (int i = 0; i < 8; i++) {
        v = v << 8 | (b[pos++] & 0xFF);
      }
      return v;
    }
  }
}
