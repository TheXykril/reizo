/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.mojang.blaze3d.platform.Window;
import io.github.thexykril.reizo.core.export.RenderSize;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * During an export at a set output size, the framebuffer size the game sees is the output size, so
 * the main render target, the projection and every post-processing target are made at that size.
 * The real window keeps its size; only {@code Minecraft.resizeDisplay} and the renderer read these
 * getters. The GUI's scaled size follows, so screens, the HUD and titles cover the whole frame.
 */
@Mixin(Window.class)
abstract class WindowMixin {
  @Inject(method = "getWidth", at = @At("HEAD"), cancellable = true)
  private void reizo$exportWidth(CallbackInfoReturnable<Integer> cir) {
    RenderSize size = ExportSession.renderOverride();
    if (size != null) {
      cir.setReturnValue(size.width());
    }
  }

  @Inject(method = "getHeight", at = @At("HEAD"), cancellable = true)
  private void reizo$exportHeight(CallbackInfoReturnable<Integer> cir) {
    RenderSize size = ExportSession.renderOverride();
    if (size != null) {
      cir.setReturnValue(size.height());
    }
  }

  @Shadow
  public abstract int getGuiScale();

  // The GUI keeps the share of the picture it has in the window, so a different output
  // resolution doesn't make the hotbar, screens or text bigger or smaller.
  @Inject(method = "getGuiScale", at = @At("HEAD"), cancellable = true)
  private void reizo$exportGuiScale(CallbackInfoReturnable<Integer> cir) {
    int scale = ExportSession.exportGuiScale();
    if (scale > 0) {
      cir.setReturnValue(scale);
    }
  }

  // The GUI covers the whole export too: the game keeps its scaled size from the window, and the
  // GUI renderer leaves out whatever lies outside it (the lower part of a screen, HUD or title).
  @Inject(method = "getGuiScaledWidth", at = @At("HEAD"), cancellable = true)
  private void reizo$exportGuiWidth(CallbackInfoReturnable<Integer> cir) {
    RenderSize size = ExportSession.renderOverride();
    if (size != null) {
      cir.setReturnValue((int) Math.ceil(size.width() / (double) Math.max(1, getGuiScale())));
    }
  }

  @Inject(method = "getGuiScaledHeight", at = @At("HEAD"), cancellable = true)
  private void reizo$exportGuiHeight(CallbackInfoReturnable<Integer> cir) {
    RenderSize size = ExportSession.renderOverride();
    if (size != null) {
      cir.setReturnValue((int) Math.ceil(size.height() / (double) Math.max(1, getGuiScale())));
    }
  }
}
