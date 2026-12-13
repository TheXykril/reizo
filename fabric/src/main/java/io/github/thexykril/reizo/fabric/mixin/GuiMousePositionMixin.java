/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;

/**
 * From 26.4 a screen reads the pointer from the graphics it draws into, not from arguments. While
 * a recorded player's screen is drawn ({@code PlayerScreenOverlay}), it reads the recorded pointer.
 */
@Mixin(GuiGraphics.class)
abstract class GuiMousePositionMixin {
  //? if >=26.4 {
  /*@org.spongepowered.asm.mixin.injection.Inject(
      method = "mouseX",
      at = @org.spongepowered.asm.mixin.injection.At("HEAD"),
      cancellable = true)
  private void reizo$recordedMouseX(
      org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
    if (io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.drawingRecorded) {
      cir.setReturnValue(io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.recordedMouseX);
    }
  }

  @org.spongepowered.asm.mixin.injection.Inject(
      method = "mouseY",
      at = @org.spongepowered.asm.mixin.injection.At("HEAD"),
      cancellable = true)
  private void reizo$recordedMouseY(
      org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
    if (io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.drawingRecorded) {
      cir.setReturnValue(io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.recordedMouseY);
    }
  }
  *///?}
}
