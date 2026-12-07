/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Draws the recorded player's open inventory where the game draws an open screen: after the HUD,
 * so the screen's background (the game's, or a menu blur mod's) covers the HUD as for a real screen.
 * Drawn inside the HUD, it was blurred and shaded again by such mods, which flickered.
 */
@Mixin(Gui.class)
abstract class GuiScreenSlotMixin {
  //? if >=26.3 {
  /*@org.spongepowered.asm.mixin.Shadow
  private net.minecraft.client.gui.screens.Overlay overlay;

  @org.spongepowered.asm.mixin.Shadow
  private net.minecraft.client.gui.screens.Screen screen;

  @org.spongepowered.asm.mixin.injection.Inject(
      method = "extractRenderState",
      at =
          @org.spongepowered.asm.mixin.injection.At(
              value = "FIELD",
              target =
                  "Lnet/minecraft/client/gui/Gui;overlay:Lnet/minecraft/client/gui/screens/Overlay;",
              opcode = org.objectweb.asm.Opcodes.GETFIELD,
              ordinal = 0))
  private void reizo$recordedScreen(
      net.minecraft.client.DeltaTracker deltaTracker,
      boolean shouldRenderLevel,
      boolean resourcesLoaded,
      org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci,
      @com.llamalad7.mixinextras.sugar.Local net.minecraft.client.gui.GuiGraphics graphics) {
    if (shouldRenderLevel
        && overlay == null
        && (screen == null
            || io.github.thexykril.reizo.fabric.export.ExportSession.isRenderScreen(screen))) {
      io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.renderInScreenSlot(
          graphics, deltaTracker.getGameTimeDeltaPartialTick(false));
    }
  }
  *///?}
}
