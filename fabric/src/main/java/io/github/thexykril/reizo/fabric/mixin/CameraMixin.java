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

  @Shadow private float xRot;

  @Shadow private float yRot;

  @Shadow private net.minecraft.world.phys.Vec3 position;

  //? if >=26.1 {
  /*@Shadow
  private Entity entity;

  @Inject(method = "alignWithEntity", at = @At("HEAD"))
  private void reizo$exactPov(float partialTick, CallbackInfo ci) {
    io.github.thexykril.reizo.fabric.playback.PovView.beforeCamera(entity);
    // This frame's shake roll, before anything rotates the camera.
    io.github.thexykril.reizo.fabric.playback.ShakeFx.now();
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
    // This frame's shake roll, before anything rotates the camera.
    io.github.thexykril.reizo.fabric.playback.ShakeFx.now();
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
    // A freeze frame turns toward its subject as it zooms in (ADR 0039).
    float[] aim =
        io.github.thexykril.reizo.fabric.playback.FreezeFx.aim(
            yRot, xRot, position.x, position.y, position.z);
    if (aim != null) {
      setRotation(aim[0], aim[1]);
    }
    // Camera shakes (ADR 0038) on top of whatever placed the camera.
    double[] s = io.github.thexykril.reizo.fabric.playback.ShakeFx.now();
    if (s != null) {
      float yaw = yRot + (float) s[0];
      float pitch = Math.max(-90, Math.min(90, xRot + (float) s[1]));
      double ry = Math.toRadians(yaw);
      double rp = Math.toRadians(pitch);
      // Camera space: right, up, forward (Minecraft's yaw 0 looks to +Z).
      double fx = -Math.sin(ry) * Math.cos(rp);
      double fy = -Math.sin(rp);
      double fz = Math.cos(ry) * Math.cos(rp);
      double rx = -Math.cos(ry);
      double rz = -Math.sin(ry);
      double dx = s[3] * rx + s[5] * fx;
      double dy = s[4] + s[5] * fy;
      double dz = s[3] * rz + s[5] * fz;
      setRotation(yaw, pitch);
      setPosition(position.x + dx, position.y + dy, position.z + dz);
    }
    io.github.thexykril.reizo.fabric.playback.ShakeFx.cameraAt(position.x, position.y, position.z);
  }

  // The free camera keeps its own pace in a time-lapse (ADR 0042, CameraPlayerTicks): placed with
  // its own partial tick.
  //? if >=26.1 {
  /*@org.spongepowered.asm.mixin.injection.ModifyVariable(
      method = "alignWithEntity",
      at = @At("HEAD"),
      argsOnly = true)
  private float reizo$cameraPlayerPartial(float partialTick) {
    return io.github.thexykril.reizo.fabric.playback.CameraPlayerTicks.partialTick(
        entity, partialTick);
  }
  *///?} else {
  @org.spongepowered.asm.mixin.injection.ModifyVariable(
      method = "setup",
      at = @At("HEAD"),
      argsOnly = true)
  private float reizo$cameraPlayerPartial(float partialTick) {
    return io.github.thexykril.reizo.fabric.playback.CameraPlayerTicks.partialTick(
        net.minecraft.client.Minecraft.getInstance().getCameraEntity(), partialTick);
  }
  //?}

  //? if >=26.1 {
  /*// 26.x computes the field of view in the camera (1.21.x does it in GameRendererMixin).
  // A ModifyReturnValue (not a cancelling Inject) so other mods' changes, such as a zoom mod's,
  // still apply: a cancelled return skips the injectors placed after it.
  @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
  private float reizo$pathFov(float original) {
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

  // The hand's field of view: in POV it narrows with the recorded player's zoom.
  @com.llamalad7.mixinextras.injector.ModifyReturnValue(
      method = "calculateHudFov",
      at = @At("RETURN"),
      require = 0)
  private float reizo$povHandZoom(float original) {
    float zoom = io.github.thexykril.reizo.fabric.playback.PovView.handZoom();
    return zoom < 1 ? original * zoom : original;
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
    float shake = io.github.thexykril.reizo.fabric.playback.ShakeFx.roll();
    if (Float.isNaN(r)) {
      return shake == 0 ? roll : roll + (float) Math.toRadians(-shake);
    }
    return (float) Math.toRadians(-(r + shake));
  }
}
