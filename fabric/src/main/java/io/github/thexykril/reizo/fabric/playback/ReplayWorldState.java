/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/**
 * What the replay has put into the client's world so far: entities, loaded chunks, scoreboard
 * objectives and teams, boss bars and tab list entries. With it a backwards seek can take the world
 * back in place (ADR 0021): clear these, play the recording again from its start up to the target in
 * one go, then unload the chunks the target time did not have. The client keeps its level, its chunk
 * meshes and every open screen, so the editor stays open and nothing reloads.
 *
 * <p>Reads only the few fields it needs straight from the packet bytes (all of them come first in
 * their packet), so nothing big is decoded. Used by the replay thread only.
 */
final class ReplayWorldState {
  private final Function<Packet<? super ClientGamePacketListener>, byte[]> encoder;
  private final Map<String, Integer> ids = new HashMap<>();

  private final Set<Integer> entities = new LinkedHashSet<>();
  private final Set<Long> chunks = new HashSet<>();
  private final Set<String> objectives = new LinkedHashSet<>();
  private final Set<String> teams = new LinkedHashSet<>();
  private final Set<UUID> bossBars = new LinkedHashSet<>();
  private final Set<UUID> tabEntries = new LinkedHashSet<>();

  /** Chunks loaded before a rewind, to unload those the target time does not have. */
  private Set<Long> chunksBeforeRewind;

  ReplayWorldState(Function<Packet<? super ClientGamePacketListener>, byte[]> encoder) {
    this.encoder = encoder;
    GameProtocols.CLIENTBOUND_TEMPLATE
        .details()
        .listPackets((type, id) -> ids.put(type.id().getPath(), id));
  }

  private boolean is(int id, String name) {
    Integer known = ids.get(name);
    return known != null && known == id;
  }

  /** Notes one packet the client is about to receive. */
  void track(byte[] packet) {
    Reader r = new Reader(packet);
    int id = r.varInt();
    if (id < 0) {
      return;
    }
    try {
      if (is(id, "add_entity")) {
        entities.add(r.varInt());
      } else if (is(id, "remove_entities")) {
        int n = r.varInt();
        for (int i = 0; i < n; i++) {
          entities.remove(r.varInt());
        }
      } else if (is(id, "level_chunk_with_light")) {
        chunks.add(pack(r.int32(), r.int32()));
      } else if (is(id, "forget_level_chunk")) {
        chunks.remove(r.int64());
      } else if (is(id, "set_objective")) {
        String name = r.utf();
        int method = r.u8();
        if (method == ClientboundSetObjectivePacket.METHOD_ADD) {
          objectives.add(name);
        } else if (method == ClientboundSetObjectivePacket.METHOD_REMOVE) {
          objectives.remove(name);
        }
      } else if (is(id, "set_player_team")) {
        String name = r.utf();
        int method = r.u8();
        if (method == 0) {
          teams.add(name);
        } else if (method == 1) {
          teams.remove(name);
        }
      } else if (is(id, "boss_event")) {
        UUID bar = new UUID(r.int64(), r.int64());
        int op = r.varInt();
        if (op == 0) {
          bossBars.add(bar);
        } else if (op == 1) {
          bossBars.remove(bar);
        }
      } else if (is(id, "player_info_remove")) {
        int n = r.varInt();
        for (int i = 0; i < n; i++) {
          tabEntries.remove(new UUID(r.int64(), r.int64()));
        }
      } else if (is(id, "respawn") || is(id, "login")) {
        // A new level: the client starts it without entities or chunks.
        entities.clear();
        chunks.clear();
      }
    } catch (IndexOutOfBoundsException e) {
      // A packet shorter than expected: nothing to note.
    }
  }

  /** A tab list entry the client got (read from the decoded packet by the transformer). */
  void tabEntryAdded(UUID player) {
    tabEntries.add(player);
  }

  /**
   * Packets that empty what the replay put into the world so far, before it is played again from
   * the start. {@code keepTab} is the camera's own tab entry.
   */
  List<byte[]> beginRewind(UUID keepTab) {
    List<byte[]> out = new ArrayList<>();
    if (!entities.isEmpty()) {
      out.add(
          encoder.apply(
              new ClientboundRemoveEntitiesPacket(
                  entities.stream().mapToInt(Integer::intValue).toArray())));
    }
    Scoreboard scratch = new Scoreboard();
    for (String name : objectives) {
      Objective o =
          new Objective(
              scratch,
              name,
              ObjectiveCriteria.DUMMY,
              Component.empty(),
              ObjectiveCriteria.RenderType.INTEGER,
              false,
              null);
      out.add(encoder.apply(new ClientboundSetObjectivePacket(o, ClientboundSetObjectivePacket.METHOD_REMOVE)));
    }
    for (String name : teams) {
      out.add(
          encoder.apply(ClientboundSetPlayerTeamPacket.createRemovePacket(new PlayerTeam(scratch, name))));
    }
    for (UUID bar : bossBars) {
      out.add(encoder.apply(ClientboundBossEventPacket.createRemovePacket(bar)));
    }
    List<UUID> tab = new ArrayList<>(tabEntries);
    tab.remove(keepTab);
    if (!tab.isEmpty()) {
      out.add(encoder.apply(new ClientboundPlayerInfoRemovePacket(tab)));
    }
    // Weather is only announced when it changes; the start may have been clear.
    out.add(encoder.apply(new ClientboundGameEventPacket(ClientboundGameEventPacket.STOP_RAINING, 0)));
    out.add(encoder.apply(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 0)));
    out.add(
        encoder.apply(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, 0)));
    out.add(encoder.apply(new ClientboundClearTitlesPacket(true)));
    chunksBeforeRewind = new HashSet<>(chunks);
    entities.clear();
    chunks.clear();
    objectives.clear();
    teams.clear();
    bossBars.clear();
    tabEntries.clear();
    if (keepTab != null) {
      tabEntries.add(keepTab);
    }
    return out;
  }

  /**
   * After the rewind's packets: unloads the chunks the client still shows from later on that the
   * target time does not have.
   */
  List<byte[]> finishRewind() {
    Set<Long> before = chunksBeforeRewind;
    chunksBeforeRewind = null;
    if (before == null) {
      return List.of();
    }
    List<byte[]> out = new ArrayList<>();
    for (long c : before) {
      if (!chunks.contains(c)) {
        out.add(
            encoder.apply(
                new ClientboundForgetLevelChunkPacket(new ChunkPos((int) c, (int) (c >>> 32)))));
      }
    }
    return out;
  }

  /** A chunk position as the game writes it: x in the low half, z in the high half. */
  private static long pack(int x, int z) {
    return (x & 0xFFFFFFFFL) | ((z & 0xFFFFFFFFL) << 32);
  }

  /** Reads the leading fields of a packet. */
  private static final class Reader {
    private final byte[] b;
    private int i;

    Reader(byte[] b) {
      this.b = b;
    }

    int u8() {
      return b[i++] & 0xFF;
    }

    int varInt() {
      int value = 0;
      for (int shift = 0; shift < 35; shift += 7) {
        int x = u8();
        value |= (x & 0x7F) << shift;
        if ((x & 0x80) == 0) {
          return value;
        }
      }
      return -1;
    }

    int int32() {
      return (u8() << 24) | (u8() << 16) | (u8() << 8) | u8();
    }

    long int64() {
      return ((long) int32() << 32) | (int32() & 0xFFFFFFFFL);
    }

    String utf() {
      int n = varInt();
      String s = new String(b, i, n, java.nio.charset.StandardCharsets.UTF_8);
      i += n;
      return s;
    }
  }
}
