/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.thexykril.reizo.fabric.playback.HudInputs;
import io.github.thexykril.reizo.fabric.playback.HudMedia;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * OneClient's "now playing" widget showed the song this computer plays. In a replay it shows the
 * music added in the editor at the current point of the timeline ({@link HudMedia}), and moves its
 * progress bar on the replay's clock.
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.media.MediaHud", remap = false)
abstract class EvergreenMediaMixin {
  @Inject(method = "read", require = 0, at = @At("HEAD"))
  private void reizo$feed(CallbackInfoReturnable<?> ci) {
    HudMedia.apply();
  }

  @WrapOperation(
      method = "smoothPosition",
      require = 0,
      at = @At(value = "INVOKE", target = "Ljava/lang/System;currentTimeMillis()J"))
  private long reizo$clock(Operation<Long> original) {
    return HudInputs.millis(original.call());
  }
}
