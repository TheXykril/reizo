/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.thexykril.reizo.fabric.playback.HudSubject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * OneClient's mouse strokes widget, in its raw input mode, adds up the viewer's own mouse turns, so
 * a replay showed the free camera's turning. In a replay it follows how the recorded player turned:
 * their look, in the units the game turns the player by (0.15 degrees per unit).
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.mouse.MouseStrokesHud", remap = false)
abstract class EvergreenMouseTurnMixin {
  private static final double DEGREES_PER_UNIT = 0.15;

  @WrapOperation(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              target = "Lorg/polyfrost/evergreenhud/client/hud/mouse/MouseTurnTracker;getYaw()D"))
  private static double reizo$yaw(Operation<Double> original) {
    float[] look = HudSubject.look();
    return look != null ? look[0] / DEGREES_PER_UNIT : original.call();
  }

  @WrapOperation(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              target = "Lorg/polyfrost/evergreenhud/client/hud/mouse/MouseTurnTracker;getPitch()D"))
  private static double reizo$pitch(Operation<Double> original) {
    float[] look = HudSubject.look();
    return look != null ? look[1] / DEGREES_PER_UNIT : original.call();
  }

}
