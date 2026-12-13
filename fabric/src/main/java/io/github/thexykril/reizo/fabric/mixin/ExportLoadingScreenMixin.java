/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;

/**
 * During an export the game's loading screen (a world or server switch) took the render screen's
 * place in the window. On 26.3 the render screen is drawn over it instead: the window keeps the
 * progress, and the video is taken where the render screen starts, with the loading screen in it.
 * The loading screen's own blur is left out, so that point is the render screen's; a dark ground
 * takes its place.
 */
@Mixin(Screen.class)
abstract class ExportLoadingScreenMixin {
  //? if >=26.4 {
  /*// 26.4's screens take the pointer and frame timing from the graphics.
  @org.spongepowered.asm.mixin.injection.Inject(
      method = "extractRenderStateWithTooltipAndSubtitles",
      at = @org.spongepowered.asm.mixin.injection.At("TAIL"))
  private void reizo$renderScreenOver(
      net.minecraft.client.gui.GuiGraphicsExtractor graphics,
      org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
    Screen self = (Screen) (Object) this;
    if (io.github.thexykril.reizo.fabric.playback.WorldChangeCover.gameLoading(self)) {
      io.github.thexykril.reizo.fabric.export.ExportSession.drawOverLoadingScreen(
          net.minecraft.client.Minecraft.getInstance(),
          screen -> screen.extractRenderStateWithTooltipAndSubtitles(graphics));
    }
  }
  *///?} else if >=26.3 {
  /*@org.spongepowered.asm.mixin.injection.Inject(
      method = "extractRenderStateWithTooltipAndSubtitles",
      at = @org.spongepowered.asm.mixin.injection.At("TAIL"))
  private void reizo$renderScreenOver(
      net.minecraft.client.gui.GuiGraphicsExtractor graphics,
      int mouseX,
      int mouseY,
      float partialTick,
      org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
    Screen self = (Screen) (Object) this;
    if (io.github.thexykril.reizo.fabric.playback.WorldChangeCover.gameLoading(self)) {
      io.github.thexykril.reizo.fabric.export.ExportSession.drawOverLoadingScreen(
          net.minecraft.client.Minecraft.getInstance(),
          screen ->
              screen.extractRenderStateWithTooltipAndSubtitles(
                  graphics, mouseX, mouseY, partialTick));
    }
  }
  *///?}
  //? if >=26.3 {
  /*

  @org.spongepowered.asm.mixin.injection.Inject(
      method = "extractBlurredBackground",
      at = @org.spongepowered.asm.mixin.injection.At("HEAD"),
      cancellable = true)
  private void reizo$noLoadingBlur(
      net.minecraft.client.gui.GuiGraphicsExtractor graphics,
      org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
    if (io.github.thexykril.reizo.fabric.export.ExportSession.isExporting()
        && io.github.thexykril.reizo.fabric.playback.WorldChangeCover.gameLoading(
            (Screen) (Object) this)) {
      // The blur would show the new world half-built behind it: a plain dark ground instead, under
      // the menu background the loading screen draws next.
      graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0xFF000000);
      ci.cancel();
    }
  }
  *///?}
}
