/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.CameraPlayerTicks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In a slowed or sped-up replay the camera player keeps its own pace, 20 ticks a second (ADR 0042):
 * see {@link CameraPlayerTicks}.
 */
@Mixin(ClientLevel.class)
abstract class CameraPlayerTickMixin {
  @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
  private void reizo$cameraPace(Entity entity, CallbackInfo ci) {
    if (!CameraPlayerTicks.beforeTick(entity)) {
      ci.cancel();
    }
  }

  @Inject(method = "tickNonPassenger", at = @At("TAIL"))
  private void reizo$cameraCatchUp(Entity entity, CallbackInfo ci) {
    CameraPlayerTicks.afterTick(entity);
  }
}
