/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.export;

import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Makes the render screen; kept apart so that its Compose classes load only when it is shown. */
final class RenderScreens {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Export");

  private RenderScreens() {}

  /** The render screen returning to {@code back}, or null when OneConfig's UI can't make it. */
  static Screen create(Screen back) {
    try {
      return new io.github.thexykril.reizo.fabric.ui.RenderScreen(back);
    } catch (Throwable t) {
      LOGGER.warn("Could not open the render screen", t);
      return null;
    }
  }
}
