/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import io.github.thexykril.reizo.fabric.playback.ReplayCamera;
import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Opens the replay editor, and the editor's view mode (free, POV, follow, path). */
public final class Editor {
  private Editor() {}

  /** The replay editor. */
  public static Screen create() {
    return ComposeScreens.timeline(null);
  }

  public static String currentView() {
    if (ReplayEditor.isPathPlaying()) {
      return "path";
    }
    return ReplayCamera.wanted().name().toLowerCase(Locale.ROOT);
  }

  public static void setView(String mode) {
    Minecraft mc = Minecraft.getInstance();
    if (mode.equals("path")) {
      ReplayCamera.set(mc, ReplayCamera.Mode.FREE);
      ReplayEditor.setPathPlaying(true);
      return;
    }
    ReplayEditor.setPathPlaying(false);
    ReplayCamera.set(mc, ReplayCamera.Mode.valueOf(mode.toUpperCase(Locale.ROOT)));
  }
}
