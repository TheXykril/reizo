/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.PovHands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The first-person arm in the recorded player's view (POV) wears the recorded player's skin and arm
 * model (wide or slim). The game draws the arm from the local player, which in a replay is the
 * camera with a skin of its own.
 */
@Mixin(AbstractClientPlayer.class)
abstract class PovSkinMixin {
  @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
  private void reizo$recordedSkin(CallbackInfoReturnable<PlayerSkin> cir) {
    Minecraft mc = Minecraft.getInstance();
    if ((Object) this == mc.player
        && PovHands.showing()
        && mc.getCameraEntity() instanceof AbstractClientPlayer target
        && target != (Object) this) {
      cir.setReturnValue(target.getSkin());
    }
  }
}
