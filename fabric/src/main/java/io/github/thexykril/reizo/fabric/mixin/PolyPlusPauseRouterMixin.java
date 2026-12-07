/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * OneClient's pause menu (PolyPlus) in Reizo replays. PolyPlus keeps the vanilla pause menu while
 * any replay mod reports a replay, so its Options open a standalone settings panel at a fixed size
 * instead of the pause menu's own (Xykril, 2026-12-01). Reizo's replays need no vanilla menu: its
 * replay buttons are mirrored into OneClient's menu like any mod's, and the Record card still hides
 * because Reizo still reports the replay everywhere else. Skipped when PolyPlus is not installed.
 */
@Pseudo
@Mixin(targets = "org.polyfrost.polyplus.client.gui.pausescreen.PauseRouter", remap = false)
abstract class PolyPlusPauseRouterMixin {
  @ModifyExpressionValue(
      method = "replace",
      at =
          @At(
              value = "INVOKE",
              target = "Lorg/polyfrost/polyplus/compat/replay/ReplayProviders;getInReplay()Z"),
      require = 0)
  private static boolean reizo$oneClientMenuInReizoReplays(boolean inReplay) {
    return inReplay && !ReplayPlayback.isActive();
  }
}
