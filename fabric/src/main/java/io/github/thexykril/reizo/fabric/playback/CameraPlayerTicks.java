/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import net.minecraft.client.Minecraft;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;

/**
 * Keeps the replay's camera player at 20 ticks a second of real time while the world runs slower or
 * faster (ADR 0042). The client's tick rate follows the replay's speed, and the camera player is
 * ticked with the world, so in slow motion the free camera crawled and in a time-lapse it shot off.
 *
 * <p>Each world tick owes the camera player {@code msPerTick / 50} ticks: in slow motion it runs
 * several at once (its old position stays where the first started, so the picture glides across
 * them), in a time-lapse it skips world ticks until a whole one is owed. Counting world ticks, not
 * the wall clock, keeps exports and tests exact.
 */
public final class CameraPlayerTicks {
  /** Most camera ticks one world tick may run (a 0.05x replay owes 20). */
  private static final int MAX_AT_ONCE = 20;

  /** Camera ticks owed and not yet run, 0 to 1 after each world tick. */
  private static double owed;

  /** Camera ticks one world tick owes now. */
  private static double perWorldTick = 1;

  /** Extra ticks to run after the vanilla one, this world tick. */
  private static int extra;

  private CameraPlayerTicks() {}

  private static boolean applies(Minecraft mc, Entity entity) {
    return entity == mc.player && mc.level != null && ReplayPlayback.isActive();
  }

  /**
   * Called before the world ticks the camera player: false to skip this tick (a time-lapse owes it
   * none yet). Afterwards {@link #afterTick} runs the extra ticks slow motion owes.
   */
  public static boolean beforeTick(Entity entity) {
    Minecraft mc = Minecraft.getInstance();
    extra = 0;
    if (entity != mc.player) {
      return true; // every other entity ticks with the world
    }
    if (!applies(mc, entity)) {
      owed = 0;
      perWorldTick = 1;
      return true;
    }
    TickRateManager rate = mc.level.tickRateManager();
    // A frozen (paused) world ticks the client at the normal pace: one camera tick each.
    perWorldTick = rate.runsNormally() ? rate.millisecondsPerTick() / 50.0 : 1;
    owed += perWorldTick;
    int due = (int) Math.floor(owed + 1e-9);
    owed = Math.max(0, owed - due);
    if (due > MAX_AT_ONCE) {
      due = MAX_AT_ONCE;
    }
    if (due <= 0) {
      return false;
    }
    extra = due - 1;
    return true;
  }

  /** Runs the extra camera ticks this world tick owes, after the normal one. */
  public static void afterTick(Entity entity) {
    int n = extra;
    extra = 0;
    for (int i = 0; i < n && !entity.isRemoved(); i++) {
      // The old position stays where this world tick began, so rendering glides over all of them.
      entity.tickCount++;
      entity.tick();
    }
  }

  /**
   * The fraction of the way from the camera player's old position to its new one at this frame,
   * given the world's partial tick.
   */
  public static float partialTick(Entity entity, float worldPartial) {
    Minecraft mc = Minecraft.getInstance();
    if (!applies(mc, entity) || perWorldTick >= 1) {
      // Normal speed or slow motion: the camera's ticks line up with the world's.
      return worldPartial;
    }
    // Time-lapse: one camera tick spans several world ticks.
    return (float) Math.min(1, owed + worldPartial * perWorldTick);
  }
}
