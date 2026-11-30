/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The item use state the first-person hand reads, copied onto the camera player in POV. */
@Mixin(LivingEntity.class)
public interface PovHandAccessors {
  @Accessor("useItem")
  void reizo$setUseItem(ItemStack stack);

  @Accessor("useItemRemaining")
  void reizo$setUseItemRemaining(int ticks);
}
