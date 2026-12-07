/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.thexykril.reizo.core.format.SystemState;
import io.github.thexykril.reizo.fabric.playback.HudSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * OneClient's memory widget showed the memory of the game playing the replay. In a replay of a
 * recording that has it, it shows the memory the recording player's game used then (the widget
 * reads used memory as total minus free).
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.MemoryHud", remap = false)
abstract class EvergreenMemoryMixin {
  @WrapOperation(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = "Ljava/lang/Runtime;totalMemory()J"))
  private static long reizo$total(Runtime rt, Operation<Long> original) {
    SystemState s = HudSystem.now();
    return s != null ? s.usedMemory() : original.call(rt);
  }

  @WrapOperation(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = "Ljava/lang/Runtime;freeMemory()J"))
  private static long reizo$free(Runtime rt, Operation<Long> original) {
    return HudSystem.now() != null ? 0L : original.call(rt);
  }

  @WrapOperation(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = "Ljava/lang/Runtime;maxMemory()J"))
  private static long reizo$max(Runtime rt, Operation<Long> original) {
    SystemState s = HudSystem.now();
    return s != null ? s.maxMemory() : original.call(rt);
  }
}
