/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** {@code LocalPlayer.isUsingItem} reads this flag instead of the entity data. */
@Mixin(LocalPlayer.class)
public interface LocalPlayerUseAccessor {
  @Accessor("startedUsingItem")
  void reizo$setStartedUsingItem(boolean using);
}
