/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.thexykril.reizo.fabric.playback.CameraBlend;
import io.github.thexykril.reizo.fabric.playback.RenderFade;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the camera glides into or out of a player's eyes (ADR 0026), that player's body fades as
 * the camera nears their head instead of the camera passing through it. The body is drawn the way
 * the game draws see-through players, with the fade as its opacity; what they wear and hold goes
 * once the body is mostly faded. Optional: where the game's code differs, the body just shows.
 */
@Mixin(LivingEntityRenderer.class)
abstract class PovFadeMixin {
  @Unique private static float reizo$drawing = 1;

  @Inject(
      method =
          "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
      at = @At("TAIL"),
      require = 0)
  private void reizo$fadeState(
      LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
    ((RenderFade) state).reizo$setFade(CameraBlend.fade(entity));
  }

  @Inject(method = "submit", at = @At("HEAD"), require = 0)
  private void reizo$beginFade(
      CallbackInfo ci, @Local(argsOnly = true) LivingEntityRenderState state) {
    reizo$drawing = ((RenderFade) state).reizo$fade();
  }

  // The second boolean: whether to draw the body see-through.
  @ModifyVariable(method = "submit", at = @At("STORE"), ordinal = 1, require = 0)
  private boolean reizo$seeThrough(boolean seeThrough) {
    return seeThrough || reizo$drawing < 1;
  }

  @ModifyConstant(method = "submit", constant = @Constant(intValue = 654311423), require = 0)
  private int reizo$opacity(int color) {
    if (reizo$drawing >= 1) {
      return color;
    }
    return Math.round(reizo$drawing * 255) << 24 | 0xFFFFFF;
  }

  @ModifyExpressionValue(
      method = "submit",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;shouldRenderLayers(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z"),
      require = 0)
  private boolean reizo$layers(boolean draw) {
    return draw && reizo$drawing >= 0.5f;
  }
}
