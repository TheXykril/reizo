/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The pointer's window position. 26.4 removed the public getters, but the fields have the same
 * name in every supported version. Read it through {@code Compat.mouseX/mouseY}.
 */
@Mixin(MouseHandler.class)
public interface MouseHandlerPosAccessor {
  @Accessor("xpos")
  double reizo$xpos();

  @Accessor("ypos")
  double reizo$ypos();
}
