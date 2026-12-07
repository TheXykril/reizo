/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.export.ExportSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Shader packs animate leaves, grass and water with Iris's frame timer, which counts real time. An
 * export renders slower than the video plays, so that motion came out several times too fast
 * (Xykril, 2026-12-06: "shader leaves were swaying way to fast"). During an export the timer is
 * given the video's time instead.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.SystemTimeUniforms$Timer", remap = false)
abstract class IrisTimerMixin {
  @ModifyVariable(method = "beginFrame", require = 0, at = @At("HEAD"), argsOnly = true)
  private long reizo$videoTime(long frameStartNanos) {
    return ExportSession.frameNanos(frameStartNanos);
  }
}
