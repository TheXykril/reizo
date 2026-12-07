/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.HudInputs;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * OneClient's keystrokes widget showed the viewer's keys in a replay, so moving the free camera lit
 * up WASD (Xykril, 2026-12-06). With a recording that has inputs it shows the keys the recorded
 * player held and their clicks per second. It also keeps showing them while the editor or the
 * render screen is open, where it would otherwise show every key released.
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.keystrokes.KeystrokesHud", remap = false)
abstract class EvergreenKeystrokesMixin {
  @Redirect(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target = "Lnet/minecraft/client/KeyMapping;isDown()Z"))
  private static boolean reizo$recordedKey(KeyMapping key) {
    return HudInputs.isDown(key, key.isDown());
  }

  @WrapOperation(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target =
                  "Lorg/polyfrost/evergreenhud/client/utils/UtilsKt;isHeld(Lnet/minecraft/client/KeyMapping;)Z"))
  private static boolean reizo$recordedHeld(KeyMapping key, Operation<Boolean> original) {
    return HudInputs.isDown(key, original.call(key));
  }

  @Inject(method = "screenOpen", require = 0, at = @At("HEAD"), cancellable = true)
  private void reizo$noScreenInReplay(CallbackInfoReturnable<Boolean> cir) {
    if (HudInputs.active()) {
      cir.setReturnValue(false);
    }
  }

  @Inject(method = "update", require = 0, at = @At("HEAD"))
  private void reizo$recordedClicks(CallbackInfoReturnable<Boolean> cir) {
    if (HudInputs.active()) {
      HudInputs.fillKeystrokes(this, System.nanoTime());
    }
  }
}
