/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Blur+ draws its blur and shade over the whole GUI when no screen is open but one was shown this
 * frame (a fade after closing). The recorded inventory in player view is such a screen: it already
 * draws Blur+'s background itself, so the second one, drawn over it, is left out.
 */
@Pseudo
@Mixin(targets = "eu.midnightdust.blur.Blur", remap = false)
abstract class BlurPlusMixin {
  @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true, require = 0)
  private static void reizo$notOverRecordedScreen(CallbackInfo ci) {
    if (io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.drawnAsScreen()) {
      ci.cancel();
    }
  }
}
