/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import io.github.thexykril.reizo.core.export.ExportFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The choices the export screen offers (sizes, frame rates, quality steps, motion blur, the formats
 * the installed FFmpeg can encode) and the way to open it.
 */
public final class ExportOptions {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Export");

  private ExportOptions() {}

  /** Opens the export settings, returning to {@code parent}. */
  public static Screen create(Screen parent) {
    return ComposeScreens.export(parent);
  }

  /** Output sizes; 0x0 keeps the window size. */
  record Resolution(int width, int height) {
    Component label() {
      return width == 0
          ? Component.translatable("reizo.export.resolution.window")
          : Component.literal(width + "×" + height + (height > width ? " (vertical)" : ""));
    }
  }

  static final List<Resolution> RESOLUTIONS =
      List.of(
          new Resolution(0, 0),
          new Resolution(1280, 720),
          new Resolution(1920, 1080),
          new Resolution(2560, 1440),
          new Resolution(3840, 2160),
          new Resolution(1080, 1920));

  static final List<Integer> FRAME_RATES = List.of(24, 30, 60, 120);

  /** Renders averaged per frame for motion blur; 1 is off. */
  static final List<Integer> MOTION_BLUR = List.of(1, 4, 8, 16);

  /** Quality steps as CRF-like values (lower is better). */
  static final List<Integer> QUALITIES = List.of(14, 18, 23, 28);

  /** `ffmpeg -encoders` output per FFmpeg path, read once per game. */
  private static final Map<String, List<ExportFormat>> FORMATS = new HashMap<>();

  /** The formats the FFmpeg at {@code path} lists, cached. */
  static List<ExportFormat> formatsOf(String path) {
    synchronized (FORMATS) {
      return FORMATS.computeIfAbsent(path, ExportOptions::probe);
    }
  }

  private static List<ExportFormat> probe(String path) {
    try {
      Process p =
          new ProcessBuilder(path, "-hide_banner", "-encoders").redirectErrorStream(true).start();
      p.getOutputStream().close();
      String out;
      try (InputStream in = p.getInputStream()) {
        out = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      }
      if (!p.waitFor(5, TimeUnit.SECONDS)) {
        p.destroyForcibly();
      }
      return ExportFormat.available(out);
    } catch (IOException e) {
      LOGGER.warn("Could not list FFmpeg encoders", e);
      return List.of();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return List.of();
    }
  }

  static Resolution closest(int w, int h) {
    for (Resolution r : RESOLUTIONS) {
      if (r.width() == Math.max(0, w) && r.height() == Math.max(0, h)) {
        return r;
      }
    }
    return RESOLUTIONS.get(0);
  }

  static int closestQuality(int crf) {
    int best = QUALITIES.get(1);
    for (int q : QUALITIES) {
      if (Math.abs(q - crf) < Math.abs(best - crf)) {
        best = q;
      }
    }
    return best;
  }

  static Component qualityLabel(int crf) {
    return Component.translatable("reizo.export.quality." + QUALITIES.indexOf(crf));
  }
}
