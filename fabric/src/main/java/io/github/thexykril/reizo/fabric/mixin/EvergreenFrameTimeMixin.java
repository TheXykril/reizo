/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.export.ExportSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * OneClient's FPS counter times frames with the real clock, so a replay or video showed how fast it
 * was drawn. In a replay each frame it counts lasts one frame of the frame rate the player had while
 * recording.
 */
@Pseudo
@Mixin(
    targets = {
      "org.polyfrost.evergreenhud.client.utils.FrameTimeHelper",
      "org.polyfrost.evergreenhud.client.utils.FrameTimeHelper$initialize$$inlined$eventHandler$1"
    },
    remap = false)
abstract class EvergreenFrameTimeMixin {
  @Redirect(
      method = "handle",
      require = 0,
      at = @At(value = "INVOKE", target = "Ljava/lang/System;nanoTime()J"))
  private long reizo$videoTime() {
    return ExportSession.frameCounterNanos(System.nanoTime());
  }
}
