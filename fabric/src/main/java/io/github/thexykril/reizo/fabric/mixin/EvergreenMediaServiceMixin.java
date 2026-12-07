/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.HudMedia;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops the "now playing" widget's media service from asking this computer's media player during
 * a replay, so it keeps the editor's music that {@link HudMedia} gives it.
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.utils.media.MediaService", remap = false)
abstract class EvergreenMediaServiceMixin {
  @Inject(method = "refresh", require = 0, at = @At("HEAD"), cancellable = true)
  private void reizo$skipInReplays(CallbackInfo ci) {
    if (HudMedia.active()) {
      ci.cancel();
    }
  }
}
