/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a replay's camera path plays, its field of view replaces the player's. During a replay the
 * project's effects are applied to the world picture before the HUD is drawn, and its keyframed
 * settings are set before each frame.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
  //? if >=26.1 {
  /*// 26.x places the camera in update, before extract: the frame's replay time and the camera's
  // mode must be settled before it, or a cut between shots shows one frame of the old view.
  @Inject(method = "update", at = @At("HEAD"))
  private void reizo$settings(CallbackInfo ci) {
    ReplayEditor.applySettings();
  }
  *///?}

  // Minecraft clears the depth before it draws the hand, so depth of field reads a copy taken
  // just before.
  //? if >=26.3 {
  /*@Inject(method = "render3dHud", at = @At("HEAD"))
  private void reizo$keepDepth(CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.EffectRenderer.keepDepth(
        net.minecraft.client.Minecraft.getInstance());
  }
  *///?} else {
  @Inject(
      method = "renderLevel",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V"))
  private void reizo$keepDepth(CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.EffectRenderer.keepDepth(
        net.minecraft.client.Minecraft.getInstance());
  }
  //?}

  //? if >=26.3 {
  /*@Inject(
      method = "render()V",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/renderer/LevelRenderer;blitEntityOutline()V",
              shift = At.Shift.AFTER))
  private void reizo$effects(CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.EffectRenderer.afterWorld(
        net.minecraft.client.Minecraft.getInstance());
  }
  *///?} else if >=26.1 {
  /*@Inject(
      method = "render(Lnet/minecraft/client/DeltaTracker;Z)V",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V",
              shift = At.Shift.AFTER))
  private void reizo$effects(
      net.minecraft.client.DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.EffectRenderer.afterWorld(
        net.minecraft.client.Minecraft.getInstance());
  }
  *///?}
  //? if <26.1 {
  // A ModifyReturnValue (not a cancelling Inject) so other mods' changes, such as a zoom mod's,
  // still apply: a cancelled return skips the injectors placed after it.
  @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "getFov", at = @At("RETURN"))
  private float reizo$pathFov(
      float original, Camera camera, float partialTick, boolean useFovSetting) {
    if (!useFovSetting) {
      // The hand's field of view: in POV it narrows with the recorded player's zoom.
      float zoom = io.github.thexykril.reizo.fabric.playback.PovView.handZoom();
      return zoom < 1 ? original * zoom : original;
    }
    io.github.thexykril.reizo.fabric.capture.PlayerViewCapture.fovWorkedOut(original);
    float fov = ReplayEditor.fovNow();
    if (Float.isNaN(fov)) {
      fov = io.github.thexykril.reizo.fabric.playback.PovView.fovNow();
    }
    if (Float.isNaN(fov)) {
      fov = original;
    }
    return io.github.thexykril.reizo.fabric.playback.FreezeFx.fov(
        io.github.thexykril.reizo.fabric.playback.CameraBlend.fov(fov));
  }

  @Inject(method = "render", at = @At("HEAD"))
  private void reizo$settings(
      net.minecraft.client.DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
    ReplayEditor.applySettings();
  }

  @Inject(
      method = "render",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V",
              shift = At.Shift.AFTER))
  private void reizo$effects(
      net.minecraft.client.DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.EffectRenderer.afterWorld(
        net.minecraft.client.Minecraft.getInstance());
  }
  //?}

  // The hand is not drawn for a spectator; in POV the spectator camera shows the recorded
  // player's hand (PovHands).
  @org.spongepowered.asm.mixin.injection.Redirect(
      method = "renderItemInHand",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;getPlayerMode()Lnet/minecraft/world/level/GameType;"))
  private net.minecraft.world.level.GameType reizo$povHand(
      net.minecraft.client.multiplayer.MultiPlayerGameMode gameMode) {
    net.minecraft.world.level.GameType type = gameMode.getPlayerMode();
    return type == net.minecraft.world.level.GameType.SPECTATOR
            && io.github.thexykril.reizo.fabric.playback.PovHands.showing()
        ? net.minecraft.world.level.GameType.ADVENTURE
        : type;
  }

  // An export hides the HUD, and with it the hand; a POV export still shows the recorded player's
  // hand, like their HUD.
  //? if >=26.2 {
  /*@org.spongepowered.asm.mixin.injection.Redirect(
      method = "renderItemInHand",
      require = 0,
      at =
          @At(
              value = "FIELD",
              opcode = org.objectweb.asm.Opcodes.GETFIELD,
              target =
                  "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;isHudHidden:Z"))
  private boolean reizo$povHandInExport(
      net.minecraft.client.renderer.state.gui.GuiRenderState state) {
    return state.isHudHidden && !io.github.thexykril.reizo.fabric.playback.PovHands.keepsHand();
  }
  *///?} else if >=26.1 {
  /*@org.spongepowered.asm.mixin.injection.Redirect(
      method = "renderItemInHand",
      require = 0,
      at =
          @At(
              value = "FIELD",
              opcode = org.objectweb.asm.Opcodes.GETFIELD,
              target = "Lnet/minecraft/client/renderer/state/OptionsRenderState;hideGui:Z"))
  private boolean reizo$povHandInExport(
      net.minecraft.client.renderer.state.OptionsRenderState state) {
    return state.hideGui && !io.github.thexykril.reizo.fabric.playback.PovHands.keepsHand();
  }
  *///?} else {
  @org.spongepowered.asm.mixin.injection.Redirect(
      method = "renderItemInHand",
      require = 0,
      at =
          @At(
              value = "FIELD",
              opcode = org.objectweb.asm.Opcodes.GETFIELD,
              target = "Lnet/minecraft/client/Options;hideGui:Z"))
  private boolean reizo$povHandInExport(net.minecraft.client.Options options) {
    return options.hideGui && !io.github.thexykril.reizo.fabric.playback.PovHands.keepsHand();
  }
  //?}

  // In POV the pick (what the crosshair is on) comes from the recorded view (1.21.x picks here).
  @Inject(method = "pick(F)V", at = @At("TAIL"), require = 0)
  private void reizo$povPick(float partialTicks, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.PovView.pick(
        net.minecraft.client.Minecraft.getInstance(), partialTicks);
  }

  // The game shows no block outline for a spectator camera; in POV it shows the viewed player's.
  @Inject(method = "shouldRenderBlockOutline", at = @At("RETURN"), cancellable = true, require = 0)
  private void reizo$povOutline(CallbackInfoReturnable<Boolean> cir) {
    if (!cir.getReturnValue()
        && io.github.thexykril.reizo.fabric.playback.PovView.blockOutline(
            net.minecraft.client.Minecraft.getInstance())) {
      cir.setReturnValue(true);
    }
  }

  // During an export with the render screen up, each frame is captured here: after the world and
  // the HUD, just before the screen is drawn over them (ADR 0027).
  @Inject(method = "processBlurEffect", at = @At("HEAD"), cancellable = true)
  private void reizo$captureBeforeScreen(CallbackInfo ci) {
    if (io.github.thexykril.reizo.fabric.export.ExportSession.beforeScreen(
        net.minecraft.client.Minecraft.getInstance())) {
      ci.cancel();
    }
  }
}
