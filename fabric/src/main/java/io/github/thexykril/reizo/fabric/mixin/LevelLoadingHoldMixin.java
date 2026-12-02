/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.WorldChangeCover;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In a replay, the game's loading screen stays up after a world change until the player the camera
 * is on has arrived too ({@link WorldChangeCover}), so the view does not jump when they appear. The
 * loading screen closes itself from its tick; the tick waits meanwhile. ReceivingLevelScreen is the
 * network loading screen of older versions.
 */
@Pseudo
@Mixin(
    targets = {
      "net.minecraft.client.gui.screens.LevelLoadingScreen",
      "net.minecraft.client.gui.screens.ReceivingLevelScreen"
    })
abstract class LevelLoadingHoldMixin {
  @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 0)
  private void reizo$holdForThePlayer(CallbackInfo ci) {
    if (WorldChangeCover.holdsLoadingScreen()) {
      ci.cancel();
    }
  }
}
