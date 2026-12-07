/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.export;

/**
 * How the game's GUI fits a portrait (vertical) video (ADR 0036). A wide window's GUI scale would
 * make the hotbar and text tiny in a tall, narrow picture, and phone apps cover the bottom of it
 * with captions and buttons. So a portrait export gets a GUI about {@link #GUI_WIDTH} units wide,
 * and the HUD can stay above a band at the bottom.
 */
public final class VerticalLayout {
  /** GUI width aimed for in a portrait video: the hotbar takes about half of it. */
  public static final int GUI_WIDTH = 360;

  /** Share of a portrait picture's height kept clear of the HUD at the bottom. */
  public static final double SAFE_BOTTOM = 0.14;

  private VerticalLayout() {}

  /** Whether a size is portrait (taller than wide). */
  public static boolean portrait(int width, int height) {
    return height > width;
  }

  /**
   * The GUI scale for an export: in portrait, the one closest to a {@link #GUI_WIDTH} wide GUI;
   * otherwise the window's scale times the export's size over the window's, so the GUI keeps its
   * share of the picture.
   */
  public static int guiScale(
      int width, int height, int windowWidth, int windowHeight, int windowScale) {
    if (portrait(width, height)) {
      return Math.max(1, (int) Math.round(width / (double) GUI_WIDTH));
    }
    double ratio = Math.min(width / (double) windowWidth, height / (double) windowHeight);
    return Math.max(1, (int) Math.round(windowScale * ratio));
  }

  /** How far the bottom HUD moves up to clear the bottom band, in GUI units. */
  public static int lift(int guiHeight) {
    return (int) Math.round(guiHeight * SAFE_BOTTOM);
  }
}
