/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;

/**
 * Small differences between Minecraft versions that are not plain renames (those are Stonecutter
 * replacements in fabric/build.gradle.kts). Each method holds one version switch, so the callers
 * stay free of version blocks.
 */
public final class Compat {
  private Compat() {}

  /** A cycle button builder starting at {@code initial}. */
  public static <T> net.minecraft.client.gui.components.CycleButton.Builder<T> cycle(
      java.util.function.Function<T, net.minecraft.network.chat.Component> label, T initial) {
    //? if >=1.21.11 {
    return net.minecraft.client.gui.components.CycleButton.builder(label, initial);
    //?} else {
    /*return net.minecraft.client.gui.components.CycleButton.<T>builder(label)
        .withInitialValue(initial);
    *///?}
  }

  /** The pointer's x position in window pixels. */
  public static double mouseX(Minecraft mc) {
    return ((io.github.thexykril.reizo.fabric.mixin.MouseHandlerPosAccessor) mc.mouseHandler)
        .reizo$xpos();
  }

  /** The pointer's y position in window pixels. */
  public static double mouseY(Minecraft mc) {
    return ((io.github.thexykril.reizo.fabric.mixin.MouseHandlerPosAccessor) mc.mouseHandler)
        .reizo$ypos();
  }

  /** Whether the HUD is hidden (F1). */
  public static boolean hudHidden(Minecraft mc) {
    //? if >=26.2 {
    /*return mc.gui.hud.isHidden();
    *///?} else {
    return mc.options.hideGui;
    //?}
  }

  public static void setHudHidden(Minecraft mc, boolean hidden) {
    //? if >=26.2 {
    /*if (mc.gui.hud.isHidden() != hidden) {
      mc.gui.hud.toggle();
    }
    *///?} else {
    mc.options.hideGui = hidden;
    //?}
  }

  /**
   * Makes the main render target follow the window size again, after the size the window reports
   * changed (an export renders at its own size).
   */
  public static void resizeRenderTargets(Minecraft mc) {
    //? if >=26.1 {
    /*mc.gameRenderer.resize(mc.getWindow().getWidth(), mc.getWindow().getHeight());
    mc.resizeGui();
    *///?} else {
    mc.resizeDisplay();
    //?}
  }

  /**
   * Whether the window shows a render target larger than itself cropped to its bottom-left part
   * (the Vulkan backend copies it 1:1) rather than scaled to fit (OpenGL).
   */
  public static boolean presentCrops() {
    //? if >=26.2 {
    /*String backend = RenderSystem.getDevice().getDeviceInfo().backendName();
    return backend != null && backend.toLowerCase(java.util.Locale.ROOT).contains("vulkan");
    *///?} else {
    return false;
    //?}
  }

  /** The largest texture side the GPU accepts. */
  public static int maxTextureSize() {
    //? if >=26.3 {
    /*return RenderSystem.getDevice()
        .getDeviceInfo()
        .limits()
        .maxTextureSizeForFormat(com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM);
    *///?} else if >=26.2 {
    /*return RenderSystem.getDevice().getDeviceInfo().limits().maxTextureSize();
    *///?} else {
    return RenderSystem.getDevice().getMaxTextureSize();
    //?}
  }

  /** The camera's yaw in degrees. */
  public static float cameraYaw(net.minecraft.client.Camera camera) {
    //? if >=1.21.11 {
    return camera.yRot();
    //?} else {
    /*return camera.getYRot();
    *///?}
  }

  /** Whether Control (Command on macOS) is held for a key event. */
  public static boolean controlDown(net.minecraft.client.input.KeyEvent event) {
    //? if >=1.21.11 {
    return event.hasControlDownWithQuirk();
    //?} else {
    /*return event.hasControlDown();
    *///?}
  }

  /**
   * Hides the cursor and captures the mouse for looking around (true), or frees it (false), without
   * closing the open screen the way {@code MouseHandler.grabMouse} does. The cursor comes back at
   * x, y (window coordinates).
   */
  public static void captureCursor(Minecraft mc, boolean capture, double x, double y) {
    var window = mc.getWindow();
    //? if >=26.3 {
    /*if (capture) {
      com.mojang.blaze3d.platform.InputConstants.grabMouse(window, x, y);
    } else {
      com.mojang.blaze3d.platform.InputConstants.releaseMouse(window, x, y);
    }
    *///?} else {
    com.mojang.blaze3d.platform.InputConstants.grabOrReleaseMouse(
        window,
        capture
            ? com.mojang.blaze3d.platform.InputConstants.CURSOR_DISABLED
            : com.mojang.blaze3d.platform.InputConstants.CURSOR_NORMAL,
        x,
        y);
    //?}
  }

  /** Where the view is looking from: x, y, z of the eye, yaw, pitch; null without a world. */
  public static double[] cameraPose(Minecraft mc) {
    if (mc.level == null) {
      return null;
    }
    var camera = mc.gameRenderer.getMainCamera();
    var p = camera.position();
    //? if >=1.21.11 {
    return new double[] {p.x, p.y, p.z, camera.yRot(), camera.xRot()};
    //?} else {
    /*return new double[] {p.x, p.y, p.z, camera.getYRot(), camera.getXRot()};
    *///?}
  }

  /** Empties the chat (its history stays). */
  public static void clearChat(Minecraft mc) {
    //? if >=26.2 {
    /*mc.gui.hud.getChat().clearMessages(false);
    *///?} else {
    mc.gui.getChat().clearMessages(false);
    //?}
  }
}
