/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.thexykril.reizo.fabric.playback.HudInputs;
import io.github.thexykril.reizo.fabric.playback.ReplayCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * OneClient's combo widget counts hits the game's player lands, from the server's damage events. In
 * a replay those name the recorded player, not the camera player, so it stayed at zero. Here the
 * recorded player stands in for the game's player in those events, and the combo times out by
 * replay time.
 */
@Pseudo
@Mixin(
    targets = {
      "org.polyfrost.evergreenhud.client.hud.ComboHud",
      "org.polyfrost.evergreenhud.client.hud.ComboHud$setup$$inlined$eventHandler$1",
      "org.polyfrost.evergreenhud.client.hud.ComboHud$setup$$inlined$eventHandler$2"
    },
    remap = false)
abstract class EvergreenComboMixin {
  /** The widget compares the event's attacker and target with the game's player. */
  @WrapOperation(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              target = "Lkotlin/jvm/internal/Intrinsics;areEqual(Ljava/lang/Object;Ljava/lang/Object;)Z"))
  private static boolean reizo$recordedIsPlayer(Object a, Object b, Operation<Boolean> original) {
    return original.call(reizo$asPlayer(a), reizo$asPlayer(b));
  }

  @WrapOperation(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = "Ljava/lang/System;currentTimeMillis()J"))
  private static long reizo$replayClock(Operation<Long> original) {
    return HudInputs.millis(original.call());
  }

  /** The game's player for the recorded player, so the widget sees their hits as its own. */
  private static Object reizo$asPlayer(Object o) {
    Minecraft mc = Minecraft.getInstance();
    return o instanceof Entity e && mc.player != null && ReplayCamera.isRecordedPlayer(mc, e)
        ? mc.player
        : o;
  }
}
