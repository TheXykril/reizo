/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.RecorderClient;
import io.github.thexykril.reizo.fabric.playback.PovView;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The crosshair in the recorded player's view (POV). The replay camera is a spectator, and the game
 * shows a spectator's crosshair only over an entity or a container, so it came and went; in POV it
 * shows all the time, as it did for the player, or not at all when its setting is off.
 */
//? if >=26.2 {
/*@Mixin(net.minecraft.client.gui.Hud.class)
*///?} else {
@Mixin(net.minecraft.client.gui.Gui.class)
//?}
abstract class CrosshairMixin {
  @Inject(method = "canRenderCrosshairForSpectator", at = @At("HEAD"), cancellable = true)
  private void reizo$povCrosshair(HitResult hit, CallbackInfoReturnable<Boolean> cir) {
    if (PovView.active()) {
      cir.setReturnValue(true);
    }
  }

  //? if >=26.1 {
  /*@Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
  *///?} else {
  @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
  //?}
  private void reizo$hidePovCrosshair(CallbackInfo ci) {
    if (PovView.active() && !RecorderClient.get().config().povCrosshair) {
      ci.cancel();
    }
  }
}
