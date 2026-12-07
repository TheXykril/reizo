/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.export.ExportSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * On 26.3's OpenGL backend the window shows the game's picture 1:1 from its top-left corner. An
 * export renders at its own size, so a picture smaller than the window sat in a corner and one
 * larger was cut off, render screen included (Xykril, 2026-12-06: "the render ui is not
 * centered"). While an export renders at its own size, the picture is scaled to fit the window,
 * centred, with black bars. The video itself is read from the render target and is not affected.
 */
@Pseudo
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder", remap = false)
abstract class ExportPresentMixin {
  private static final String BLIT =
      "Lcom/mojang/renderpearl/backend/opengl/DirectStateAccess;blitFrameBuffers(IIIIIIIIIIII)V";

  @Inject(
      method = "presentTexture",
      require = 0,
      at = @At(value = "INVOKE", target = BLIT, remap = false))
  private void reizo$clearBars(CallbackInfo ci) {
    if (ExportSession.renderOverride() == null) {
      return;
    }
    // The window's own framebuffer, cleared so the bars take the render screen's colour.
    org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, 0);
    int c = ExportSession.windowBarColor();
    org.lwjgl.opengl.GL30.glClearBufferfv(
        org.lwjgl.opengl.GL11.GL_COLOR,
        0,
        new float[] {((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f, 1f});
  }

  @ModifyArgs(
      method = "presentTexture",
      require = 0,
      at = @At(value = "INVOKE", target = BLIT, remap = false))
  private void reizo$fitExport(Args args) {
    if (ExportSession.renderOverride() == null) {
      return;
    }
    int width = ExportSession.renderOverride().width();
    int height = ExportSession.renderOverride().height();
    int[] window = ExportSession.windowSize();
    if (window == null || width <= 0 || height <= 0) {
      return;
    }
    float scale = Math.min(window[0] / (float) width, window[1] / (float) height);
    int w = Math.max(1, Math.round(width * scale));
    int h = Math.max(1, Math.round(height * scale));
    int x = (window[0] - w) / 2;
    int y = (window[1] - h) / 2;
    // (read fbo, draw fbo, source rectangle, destination rectangle, mask, filter)
    args.set(2, 0);
    args.set(3, 0);
    args.set(4, width);
    args.set(5, height);
    args.set(6, x);
    args.set(7, y);
    args.set(8, x + w);
    args.set(9, y + h);
    args.set(11, 0x2601); // GL_LINEAR
  }
}
