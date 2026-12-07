/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import java.time.LocalTime;
import java.time.ZoneId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** OneClient's analogue HUD clock: in a replay, the time of day the recording was made at. */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.clock.ClockHudKt", remap = false)
abstract class EvergreenAnalogueClockMixin {
  @Redirect(
      method = "millisOfDay",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              target = "Ljava/time/LocalTime;now(Ljava/time/ZoneId;)Ljava/time/LocalTime;"))
  private static LocalTime reizo$recordedTime(ZoneId zone) {
    LocalTime recorded = ReplayPlayback.recordedTimeOfDay(zone);
    return recorded != null ? recorded : LocalTime.now(zone);
  }
}
