/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.ui.EditorFly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passes mouse motion to the editor's fly camera ({@link EditorFly}); changes nothing else. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
  @Shadow @Final private Minecraft minecraft;

  //? if >=26.3 {
  /*@Inject(method = "onMove", at = @At("HEAD"))
  private void reizo$fly(long window, double x, double y, double dx, double dy, CallbackInfo ci) {
    if (window == minecraft.getWindow().handle()) {
      EditorFly.mouseMoved(minecraft, x, y, dx, dy);
    }
  }
  *///?} else {
  @Inject(method = "onMove", at = @At("HEAD"))
  private void reizo$fly(long window, double x, double y, CallbackInfo ci) {
    if (window == minecraft.getWindow().handle()) {
      EditorFly.mouseMoved(minecraft, x, y, Double.NaN, Double.NaN);
    }
  }
  //?}
}
