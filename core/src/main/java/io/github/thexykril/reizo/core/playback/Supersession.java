/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.playback;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the play packets a later packet makes pointless, so a seek can leave them out: a chunk's
 * data once the chunk is unloaded or sent whole again, and an entity's updates once it is removed.
 * A backwards seek plays the recording again from its start, and in a long recording most of what
 * it would send is such data (ADR 0024).
 */
public final class Supersession {
  /** What a packet does, as far as this is concerned. */
  public enum Scope {
    /** Anything else: always played. */
    OTHER,
    /** A whole chunk: replaces everything sent for it before. */
    CHUNK_LOAD,
    /** Unloads a chunk. */
    CHUNK_FORGET,
    /** Changes part of a loaded chunk (blocks, block entities, light). */
    CHUNK_CHANGE,
    /** Adds or updates one entity. */
    ENTITY,
    /** Removes entities. */
    ENTITY_REMOVE
  }

  /** Reads the scope and key of encoded play packets; version-specific, so supplied by the mod. */
  public interface Classifier {
    Scope scope(byte[] packet);

    /** The chunk (x in the low, z in the high 32 bits) or entity id the packet is about. */
    long key(byte[] packet, Scope scope);

    /** The entity ids an {@link Scope#ENTITY_REMOVE} packet removes. */
    int[] removed(byte[] packet);
  }

  /** Not superseded. */
  public static final int NEVER = Integer.MAX_VALUE;

  private Supersession() {}

  /**
   * For each timeline entry, the time from which it no longer matters, or {@link #NEVER}. An entry
   * is superseded at the time of the packet that makes it pointless, so whenever the client is
   * shown a time at or after that, the entry can be left out.
   */
  public static int[] deadAt(List<ReplayScript.Entry> timeline, Classifier classifier) {
    int[] dead = new int[timeline.size()];
    Arrays.fill(dead, NEVER);
    Map<Long, IntList> chunks = new HashMap<>();
    Map<Long, IntList> entities = new HashMap<>();
    for (int i = 0; i < timeline.size(); i++) {
      ReplayScript.Entry e = timeline.get(i);
      if (e.kind() == ReplayScript.Kind.RECONFIGURE) {
        // A server switch empties the world; nothing before it is carried over.
        chunks.clear();
        entities.clear();
        continue;
      }
      if (e.kind() != ReplayScript.Kind.PLAY_PACKET) {
        continue;
      }
      Scope scope;
      try {
        scope = classifier.scope(e.bytes());
      } catch (RuntimeException ex) {
        continue;
      }
      switch (scope) {
        case CHUNK_LOAD, CHUNK_FORGET -> {
          long key = classifier.key(e.bytes(), scope);
          IntList before = chunks.remove(key);
          if (before != null) {
            before.markDead(dead, e.timeMs());
          }
          if (scope == Scope.CHUNK_LOAD) {
            chunks.computeIfAbsent(key, k -> new IntList()).add(i);
          }
        }
        case CHUNK_CHANGE -> {
          IntList list = chunks.get(classifier.key(e.bytes(), scope));
          // A change to a chunk that is not loaded is kept: the client may still have it.
          if (list != null) {
            list.add(i);
          }
        }
        case ENTITY ->
            entities.computeIfAbsent(classifier.key(e.bytes(), scope), k -> new IntList()).add(i);
        case ENTITY_REMOVE -> {
          for (int id : classifier.removed(e.bytes())) {
            IntList before = entities.remove((long) id);
            if (before != null) {
              before.markDead(dead, e.timeMs());
            }
          }
        }
        default -> {}
      }
    }
    return dead;
  }

  private static final class IntList {
    private int[] items = new int[4];
    private int size;

    void add(int v) {
      if (size == items.length) {
        items = Arrays.copyOf(items, size * 2);
      }
      items[size++] = v;
    }

    void markDead(int[] dead, int timeMs) {
      for (int i = 0; i < size; i++) {
        dead[items[i]] = timeMs;
      }
    }
  }
}
