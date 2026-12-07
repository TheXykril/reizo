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

/**
 * OneClient's digital HUD clock showed the time a replay was watched or exported at (Xykril,
 * 2026-12-06). In a replay it shows the time of day the recording was made at.
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.clock.DigitalClockHud", remap = false)
abstract class EvergreenClockMixin {
  @Redirect(
      method = "getText",
      require = 0,
      at = @At(value = "INVOKE", target = "Ljava/time/LocalTime;now()Ljava/time/LocalTime;"))
  private LocalTime reizo$recordedTime() {
    LocalTime recorded = ReplayPlayback.recordedTimeOfDay(ZoneId.systemDefault());
    return recorded != null ? recorded : LocalTime.now();
  }
}
