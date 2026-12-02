/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a replay's camera path plays, the camera is placed from the path every frame (at the exact
 * replay time, so motion is smooth at any frame rate) and rolled by the path's roll.
 */
@Mixin(Camera.class)
abstract class CameraMixin {
  @Shadow
  protected abstract void setPosition(double x, double y, double z);

  @Shadow
  protected abstract void setRotation(float yRot, float xRot);

  //? if >=26.1 {
  /*@Shadow
  private Entity entity;

  @Inject(method = "alignWithEntity", at = @At("HEAD"))
  private void reizo$exactPov(float partialTick, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.PovView.beforeCamera(entity);
  }

  @Inject(method = "update", at = @At("TAIL"))
  private void reizo$recordFov(net.minecraft.client.DeltaTracker deltaTracker, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.capture.PlayerViewCapture.fovWorkedOut(
        ((Camera) (Object) this).getFov());
  }

  @Inject(method = "alignWithEntity", at = @At("TAIL"))
  private void reizo$applyCameraPath(float partialTick, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.capture.PlayerViewCapture.cameraPlaced(entity, partialTick);
  *///?} else {
  @Inject(method = "setup", at = @At("HEAD"))
  private void reizo$exactPov(
      //? if >=1.21.11 {
      Level level,
      //?} else {
      /*net.minecraft.world.level.BlockGetter level,
      *///?}
      Entity entity,
      boolean detached,
      boolean mirrored,
      float partialTick,
      CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.PovView.beforeCamera(entity);
  }

  @Inject(method = "setup", at = @At("TAIL"))
  private void reizo$applyCameraPath(
      //? if >=1.21.11 {
      Level level,
      //?} else {
      /*net.minecraft.world.level.BlockGetter level,
      *///?}
      Entity entity,
      boolean detached,
      boolean mirrored,
      float partialTick,
      CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.capture.PlayerViewCapture.cameraPlaced(entity, partialTick);
    //?}
    CameraKeyframe k = ReplayEditor.cameraNow();
    if (k != null) {
      setRotation(k.yaw(), k.pitch());
      setPosition(k.x(), k.y(), k.z());
    } else if (io.github.thexykril.reizo.fabric.playback.ReplayCamera.mode()
        == io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.FOLLOW) {
      double[] f =
          io.github.thexykril.reizo.fabric.playback.FollowCamera.poseNow(
              net.minecraft.client.Minecraft.getInstance().getCameraEntity(), partialTick);
      if (f != null) {
        setRotation((float) f[3], (float) f[4]);
        setPosition(f[0], f[1], f[2]);
      }
    } else {
      double[] p = io.github.thexykril.reizo.fabric.playback.PovView.cameraPose(entity);
      if (p == null
          && entity != null
          && io.github.thexykril.reizo.fabric.playback.CameraBlend.glidingOutOfPov()) {
        // Gliding out of a player's eyes, seen from outside: the glide leaves from their eyes, not
        // from where the third-person camera would be.
        p = io.github.thexykril.reizo.fabric.playback.CameraBlend.eyes(entity, partialTick);
      }
      if (p != null) {
        setRotation((float) p[3], (float) p[4]);
        setPosition(p[0], p[1], p[2]);
      }
    }
    // A shot with a smooth-out glides into the view after it (ADR 0026).
    double[] b =
        io.github.thexykril.reizo.fabric.playback.CameraBlend.afterCamera(
            net.minecraft.client.Minecraft.getInstance(), partialTick);
    if (b != null) {
      setRotation((float) b[3], (float) b[4]);
      setPosition(b[0], b[1], b[2]);
    }
    io.github.thexykril.reizo.fabric.playback.CameraBlend.framePlaced(
        net.minecraft.client.Minecraft.getInstance());
  }

  //? if >=26.1 {
  /*// 26.x computes the field of view in the camera (1.21.x does it in GameRendererMixin).
  @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
  private void reizo$pathFov(
      float partialTicks,
      org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Float> cir) {
    float fov = ReplayEditor.fovNow();
    if (Float.isNaN(fov)) {
      fov = io.github.thexykril.reizo.fabric.playback.PovView.fovNow();
    }
    if (Float.isNaN(fov)) {
      fov = cir.getReturnValue();
    }
    cir.setReturnValue(io.github.thexykril.reizo.fabric.playback.CameraBlend.fov(fov));
  }

  // The hand's field of view: in POV it narrows with the recorded player's zoom.
  @Inject(method = "calculateHudFov", at = @At("RETURN"), cancellable = true, require = 0)
  private void reizo$povHandZoom(
      float partialTicks,
      org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Float> cir) {
    float zoom = io.github.thexykril.reizo.fabric.playback.PovView.handZoom();
    if (zoom < 1) {
      cir.setReturnValue(cir.getReturnValue() * zoom);
    }
  }
  *///?}

  @ModifyArg(
      method = "setRotation",
      at =
          @At(
              value = "INVOKE",
              target = "Lorg/joml/Quaternionf;rotationYXZ(FFF)Lorg/joml/Quaternionf;"),
      index = 2)
  private float reizo$roll(float roll) {
    float r = ReplayEditor.rollNow();
    return Float.isNaN(r) ? roll : (float) Math.toRadians(-r);
  }
}
