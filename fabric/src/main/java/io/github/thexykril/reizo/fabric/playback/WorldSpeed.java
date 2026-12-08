/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import net.minecraft.client.Minecraft;
import net.minecraft.world.TickRateManager;

/**
 * How fast the client ticks in a replay (ADR 0042). The replay server sets the client's tick rate
 * to the replay's speed; vanilla follows a slower rate but never ticks faster than 20 times a
 * second, so a time-lapse ran its packets fast while entities, animations, particles and the sky
 * kept normal speed and lagged behind. In a replay the client follows the rate both ways.
 */
public final class WorldSpeed {
  /** Most ticks one frame may run in a replay: a 50x time-lapse exported at 30 fps needs 34. */
  private static final int MAX_TICKS_PER_FRAME = 60;

  private WorldSpeed() {}

  /**
   * The milliseconds between client ticks in a replay, or -1 to leave it to vanilla (no replay, or
   * the world is frozen and the client ticks at its normal pace for the camera).
   */
  public static float tickTargetMillis(Minecraft mc) {
    if (mc.level == null || !ReplayPlayback.isActive()) {
      return -1;
    }
    TickRateManager rate = mc.level.tickRateManager();
    return rate.runsNormally() ? rate.millisecondsPerTick() : -1;
  }

  /** How many ticks one frame may run: more in a replay, so a time-lapse keeps up. */
  public static int maxTicksPerFrame(int vanilla) {
    return ReplayPlayback.isActive() ? Math.max(vanilla, MAX_TICKS_PER_FRAME) : vanilla;
  }
}
