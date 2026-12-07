/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which skin layers (sleeves, jacket, hat...) a player shows, for the POV hand. */
@Mixin(Avatar.class)
public interface AvatarDataAccessors {
  @Accessor("DATA_PLAYER_MODE_CUSTOMISATION")
  static EntityDataAccessor<Byte> reizo$skinLayers() {
    throw new AssertionError();
  }
}
