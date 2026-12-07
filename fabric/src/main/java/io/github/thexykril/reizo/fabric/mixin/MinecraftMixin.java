/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.export.ExportSession;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * During a video export, Minecraft's timer runs on the export's virtual clock (one frame duration
 * per captured frame) and every rendered frame is offered to the export.
 */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
  // An FPS counter in a replay or its video shows the frame rate the player had while recording
  // (Xykril, 2026-12-06), not how fast the replay or the export is drawn.
  @Inject(method = "getFps", at = @At("HEAD"), cancellable = true)
  private void reizo$recordedFps(
      org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
    int fps = ExportSession.shownFps();
    if (fps > 0) {
      cir.setReturnValue(fps);
    }
  }

  //? if >=26.1 {
  /*@ModifyArg(
      method = "runTick",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceGameTime(J)I"),
      index = 0)
  private long reizo$exportClock(long realMillis) {
    return ExportSession.timerMillis(realMillis);
  }

  // 26.x advances the real-time clock separately, in renderFrame; it follows the same clock.
  @ModifyArg(
      method = "renderFrame",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceRealTime(J)V"),
      index = 0)
  private long reizo$exportRealClock(long realMillis) {
    return ExportSession.lastTimerMillis(realMillis);
  }
  *///?} else {
  @ModifyArg(
      method = "runTick",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceTime(JZ)I"),
      index = 0)
  private long reizo$exportClock(long realMillis) {
    return ExportSession.timerMillis(realMillis);
  }
  //?}

  // Mining effects the client shows for itself only are recorded while this runs (LocalEffects).
  @Inject(method = "continueAttack", at = @At("HEAD"))
  private void reizo$miningStart(boolean leftClick, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.capture.LocalEffects.setMining(true);
  }

  @Inject(method = "continueAttack", at = @At("RETURN"))
  private void reizo$miningEnd(boolean leftClick, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.capture.LocalEffects.setMining(false);
  }

  @Inject(method = "runTick", at = @At("TAIL"))
  private void reizo$afterFrame(boolean advanceGameTime, CallbackInfo ci) {
    ExportSession.afterFrame((Minecraft) (Object) this);
  }

  // In POV the pick (what the crosshair is on) comes from the recorded view (26.x picks here).
  @Inject(method = "pick(F)V", at = @At("TAIL"), require = 0)
  private void reizo$povPick(float partialTicks, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.PovView.pick((Minecraft) (Object) this, partialTicks);
  }
}
