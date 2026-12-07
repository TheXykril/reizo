/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.thexykril.reizo.fabric.playback.WorldChangeCover;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * In a replay, the game's loading screen closes itself once the new world is ready. While the
 * player the camera is on has not arrived yet ({@link WorldChangeCover}), the world-change cover
 * takes its place instead, so the view does not jump when they appear. The cover goes as soon as
 * they are there: the loading screen is never held past the world being ready.
 */
@Mixin(LevelLoadingScreen.class)
abstract class LevelLoadingHoldMixin {
  @WrapOperation(
      method = "tick",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/gui/screens/LevelLoadingScreen;onClose()V"),
      require = 0)
  private void reizo$coverForThePlayer(LevelLoadingScreen screen, Operation<Void> close) {
    if (!WorldChangeCover.takeOverFromLoadingScreen()) {
      close.call(screen);
    }
  }
}
