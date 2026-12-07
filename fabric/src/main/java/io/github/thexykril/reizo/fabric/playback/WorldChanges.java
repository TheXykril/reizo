/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.playback.ReplayScript;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.protocol.game.GameProtocols;

/**
 * Where a recording moves to another world: a server switch, a second login, or a respawn into
 * another dimension (a respawn into the same one keeps the level, as playback does). Each world
 * change starts a "world": the stretch of the recording until the next change. Camera paths keep to
 * the world their keyframes were set in, and a backwards seek inside one world is played in place
 * from that world's start, without the loading screen.
 *
 * <p>Read from the packet bytes alone (packet ids, the login's and respawns' dimension names), so
 * it needs no registries.
 */
final class WorldChanges {
  /** Play packets that outlive a level: the tab list, scoreboard, boss bars and the like. */
  private static final Set<String> ACROSS_LEVELS =
      Set.of(
          "player_info_update",
          "player_info_remove",
          "set_player_team",
          "set_objective",
          "set_score",
          "reset_score",
          "set_display_objective",
          "boss_event",
          "tab_list",
          "commands",
          "update_tags",
          "update_advancements",
          "update_recipes",
          "recipe_book_add",
          "recipe_book_remove",
          "recipe_book_settings",
          "server_data");

  private static Map<Integer, String> names;

  private final List<ReplayScript.Entry> changes;
  private final long[] times;
  private final Set<ReplayScript.Entry> changeSet =
      java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

  private WorldChanges(List<ReplayScript.Entry> changes) {
    this.changes = changes;
    times = new long[changes.size()];
    for (int i = 0; i < times.length; i++) {
      times[i] = changes.get(i).timeMs();
    }
    changeSet.addAll(changes);
  }

  /** Whether this timeline entry moves the client to another world. */
  boolean isChange(ReplayScript.Entry e) {
    return changeSet.contains(e);
  }

  private static synchronized String nameOf(int id) {
    if (names == null) {
      Map<Integer, String> m = new HashMap<>();
      GameProtocols.CLIENTBOUND_TEMPLATE
          .details()
          .listPackets((type, packetId) -> m.put(packetId, type.id().getPath()));
      names = m;
    }
    return names.get(id);
  }

  /** The world changes of a recording, in order. */
  static WorldChanges of(ReplayScript script) {
    List<ReplayScript.Entry> out = new ArrayList<>();
    boolean loggedIn = false;
    String dimension = null;
    for (ReplayScript.Entry e : script.timeline()) {
      if (e.kind() == ReplayScript.Kind.RECONFIGURE) {
        out.add(e);
        loggedIn = false; // the next world's login follows
        dimension = null;
        continue;
      }
      if (e.kind() != ReplayScript.Kind.PLAY_PACKET) {
        continue;
      }
      Reader r = new Reader(e.bytes());
      try {
        String name = nameOf(r.varInt());
        if ("login".equals(name)) {
          if (loggedIn) {
            out.add(e);
          }
          loggedIn = true;
          dimension = loginDimension(r);
        } else if ("respawn".equals(name)) {
          r.varInt(); // dimension type
          String to = r.utf();
          if (!loggedIn) {
            loggedIn = true; // a recording without a login starts with this respawn
          } else if (dimension != null && !dimension.equals(to)) {
            out.add(e);
          }
          dimension = to;
        }
      } catch (RuntimeException ignored) {
        // An unreadable packet: no change.
      }
    }
    return new WorldChanges(out);
  }

  private static String loginDimension(Reader r) {
    r.int32(); // player id
    r.u8(); // hardcore
    int levels = r.varInt();
    for (int i = 0; i < levels; i++) {
      r.utf();
    }
    r.varInt(); // max players
    r.varInt(); // chunk radius
    r.varInt(); // simulation distance
    r.u8(); // reduced debug info
    r.u8(); // show death screen
    r.u8(); // limited crafting
    r.varInt(); // dimension type
    return r.utf();
  }

  /** Number of world changes. */
  int size() {
    return times.length;
  }

  /** The last world change at or before a time, or null in the recording's first world. */
  ReplayScript.Entry changeAtOrBefore(long timeMs) {
    int i = indexAtOrBefore(timeMs);
    return i < 0 ? null : changes.get(i);
  }

  /** The last server switch at or before a time, or null. */
  ReplayScript.Entry switchAtOrBefore(long timeMs) {
    for (int i = indexAtOrBefore(timeMs); i >= 0; i--) {
      if (changes.get(i).kind() == ReplayScript.Kind.RECONFIGURE) {
        return changes.get(i);
      }
    }
    return null;
  }

  /** Whether the world changes after {@code fromMs} up to and including {@code toMs}. */
  boolean changesBetween(long fromMs, long toMs) {
    return indexAtOrBefore(toMs) != indexAtOrBefore(fromMs);
  }

  /** Start (inclusive) and end (exclusive) of the world a time is in. */
  long[] worldAround(long timeMs) {
    int i = indexAtOrBefore(timeMs);
    long start = i < 0 ? Long.MIN_VALUE : times[i];
    long end = i + 1 < times.length ? times[i + 1] : Long.MAX_VALUE;
    return new long[] {start, end};
  }

  private int indexAtOrBefore(long timeMs) {
    int lo = 0;
    int hi = times.length - 1;
    int found = -1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      if (times[mid] <= timeMs) {
        found = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return found;
  }

  /** Whether a play packet keeps its meaning in another level of the same server. */
  static boolean keepsAcrossLevels(byte[] packet) {
    try {
      return ACROSS_LEVELS.contains(nameOf(new Reader(packet).varInt()));
    } catch (RuntimeException e) {
      return false;
    }
  }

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
      throw new IllegalStateException("varint too long");
    }

    int int32() {
      return (u8() << 24) | (u8() << 16) | (u8() << 8) | u8();
    }

    String utf() {
      int n = varInt();
      if (n < 0 || i + n > b.length) {
        throw new IllegalStateException("bad string");
      }
      String s = new String(b, i, n, java.nio.charset.StandardCharsets.UTF_8);
      i += n;
      return s;
    }
  }
}
