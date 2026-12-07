/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.thexykril.reizo.fabric.playback.HudInputs;
import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * OneClient's reach widget measures the game's player's own attacks, which a replay never makes. In
 * a replay of a recording with inputs it shows the reach of the recorded player's last hit
 * (recorded as they attacked), timed by replay time like the live widget times real hits.
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.ReachHud", remap = false)
abstract class EvergreenReachMixin {
  @Shadow private long lastTime;

  private static Method reizo$show;
  private static boolean reizo$failed;

  @WrapOperation(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = "Ljava/lang/System;currentTimeMillis()J"))
  private static long reizo$replayClock(Operation<Long> original) {
    return HudInputs.millis(original.call());
  }

  @Inject(method = "update", require = 0, at = @At("HEAD"))
  private void reizo$recordedHit(CallbackInfoReturnable<Boolean> cir) {
    if (!HudInputs.active() || reizo$failed) {
      return;
    }
    long hit = HudInputs.lastReach(this::reizo$show);
    // No hit yet: as long ago as can be, so the widget shows its "no hit" text.
    lastTime = hit == Long.MIN_VALUE ? 0L : hit;
    if (hit == Long.MIN_VALUE) {
      reizo$show(0f);
    }
  }

  /** The widget's own way to show a number (protected, in its superclass). */
  private void reizo$show(Float value) {
    try {
      if (reizo$show == null) {
        Method m =
            ((Object) this).getClass().getSuperclass().getDeclaredMethod("updateWithNumber", float.class);
        m.setAccessible(true);
        reizo$show = m;
      }
      reizo$show.invoke(this, value);
    } catch (ReflectiveOperationException | RuntimeException e) {
      reizo$failed = true;
    }
  }
}
