/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.RecorderClient;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Records the local player's attacks, for the reach HUD widget in replays. */
@Mixin(MultiPlayerGameMode.class)
abstract class AttackCaptureMixin {
  @Inject(method = "attack", at = @At("HEAD"))
  private void reizo$attack(Player player, Entity target, CallbackInfo ci) {
    RecorderClient.get().onAttack(player, target);
  }
}
