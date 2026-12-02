/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.RenderFade;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Carries how much of the body to draw from the entity to the frame's drawing. */
@Mixin(LivingEntityRenderState.class)
abstract class LivingRenderStateFadeMixin implements RenderFade {
  @Unique private float reizo$fade = 1;

  @Override
  public float reizo$fade() {
    return reizo$fade;
  }

  @Override
  public void reizo$setFade(float fade) {
    reizo$fade = fade;
  }
}
