/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.PovView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Custom Block Highlight draws its outline only where the local player could act: for a spectator
 * on chests, furnaces and the like, and on no entity. In a replay the local player is the spectator
 * camera, so in POV it asks for the viewed player's game mode instead, and the outline shows on
 * every block and entity they looked at, as it did for them.
 */
@Pseudo
@Mixin(targets = "tektonikal.customblockhighlight.Renderer", remap = false)
abstract class BlockHighlightMixin {
  @Redirect(
      method = "mayHighlight",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target =
                  "Lnet/minecraft/client/player/LocalPlayer;gameMode()Lnet/minecraft/world/level/GameType;"))
  private static net.minecraft.world.level.GameType reizo$povGameMode(
      net.minecraft.client.player.LocalPlayer player) {
    net.minecraft.world.level.GameType viewed = PovView.viewedGameMode();
    return viewed != null ? viewed : player.gameMode();
  }
}
