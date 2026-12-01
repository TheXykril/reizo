/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.PovHands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * With a shader pack on, Iris draws the hand itself and skips it for a spectator, the way vanilla
 * does ({@code GameRendererMixin}). In POV the spectator camera shows the recorded player's hand
 * ({@link PovHands}), so it must count as a player here too.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pathways.HandRenderer", remap = false)
abstract class IrisHandRendererMixin {
  @Redirect(
      method = "canRender",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target =
                  "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;getPlayerMode()Lnet/minecraft/world/level/GameType;"))
  private net.minecraft.world.level.GameType reizo$povHand(
      net.minecraft.client.multiplayer.MultiPlayerGameMode gameMode) {
    net.minecraft.world.level.GameType type = gameMode.getPlayerMode();
    return type == net.minecraft.world.level.GameType.SPECTATOR && PovHands.showing()
        ? net.minecraft.world.level.GameType.ADVENTURE
        : type;
  }

  //? if >=26.2 {
  /*@Redirect(
      method = "canRender",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/gui/Hud;isHidden()Z"))
  private boolean reizo$povHandInEditor(net.minecraft.client.gui.Hud hud) {
    return hud.isHidden() && !PovHands.keepsHand();
  }
  *///?}
}
