/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.core.format.PlayerInputState;
import io.github.thexykril.reizo.fabric.playback.HudInputs;
import java.util.ArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * OneClient's clicks-per-second widget counted the viewer's clicks in a replay (Xykril,
 * 2026-12-06). With a recording that has inputs, its click lists hold the recorded player's clicks
 * of the last second before it counts them, so it shows how fast they clicked then.
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.CpsHud", remap = false)
abstract class EvergreenCpsMixin {
  @Shadow private ArrayList<Long> left;
  @Shadow private ArrayList<Long> right;
  @Shadow private long lastClick;

  @Inject(method = {"getText", "shouldShow"}, require = 0, at = @At("HEAD"))
  private void reizo$recordedClicks(CallbackInfoReturnable<?> cir) {
    if (!HudInputs.active()) {
      return;
    }
    long now = System.nanoTime();
    HudInputs.fillClicks(left, PlayerInputState.ATTACK, now);
    HudInputs.fillClicks(right, PlayerInputState.USE, now);
    lastClick = HudInputs.lastClickNanos(now, 0L);
  }
}
