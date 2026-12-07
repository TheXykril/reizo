/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import io.github.thexykril.reizo.fabric.ui.ExportSettingsView;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * The live picture in the export settings' format box (ADR 0041): while they are open, the world
 * is pictured a few times a second, right after it is drawn (so without the HUD or the settings
 * over it), at a small size.
 */
public final class ExportPreview {
  /** Picture width in pixels. */
  static final int WIDTH = 480;

  private static final AtomicInteger version = new AtomicInteger();
  private static volatile byte[] picture;
  private static volatile boolean busy;
  private static long lastNanos;

  private ExportPreview() {}

  /** Called every frame right after the world is drawn. */
  public static void afterWorld(Minecraft mc) {
    if (!(mc.screen instanceof ExportSettingsView)
        || ExportSession.isExporting()
        || mc.level == null
        || ReplayPlayback.current() == null
        || busy) {
      return;
    }
    long now = System.nanoTime();
    if (now - lastNanos < 150_000_000L) {
      return;
    }
    lastNanos = now;
    busy = true;
    Screenshot.takeScreenshot(mc.getMainRenderTarget(), ExportPreview::store);
  }

  /** The latest picture as PNG, or null before the first. */
  public static byte[] picture() {
    return picture;
  }

  /** Bumped when a new picture is there. */
  public static int version() {
    return version.get();
  }

  private static void store(NativeImage image) {
    int w;
    int h;
    int[] abgr;
    try (image) {
      w = image.getWidth();
      h = image.getHeight();
      abgr = image.getPixelsABGR();
    }
    CompletableFuture.runAsync(
        () -> {
          try {
            picture = encode(abgr, w, h);
            version.incrementAndGet();
          } catch (IOException | RuntimeException ignored) {
            // The box keeps the last picture.
          } finally {
            busy = false;
          }
        });
  }

  /** Scales the picture down to {@link #WIDTH} (averaging a few pixels) and encodes it as PNG. */
  private static byte[] encode(int[] abgr, int w, int h) throws IOException {
    int tw = Math.min(WIDTH, w);
    int th = Math.max(1, Math.round(h * (tw / (float) w)));
    BufferedImage out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < th; y++) {
      int y0 = y * h / th;
      int y1 = Math.max(y0 + 1, (y + 1) * h / th);
      int ys = Math.max(1, (y1 - y0) / 2);
      for (int x = 0; x < tw; x++) {
        int x0 = x * w / tw;
        int x1 = Math.max(x0 + 1, (x + 1) * w / tw);
        int xs = Math.max(1, (x1 - x0) / 2);
        long r = 0;
        long g = 0;
        long b = 0;
        int n = 0;
        for (int sy = y0; sy < y1; sy += ys) {
          for (int sx = x0; sx < x1; sx += xs) {
            int p = abgr[sy * w + sx];
            r += p & 0xFF;
            g += p >> 8 & 0xFF;
            b += p >> 16 & 0xFF;
            n++;
          }
        }
        out.setRGB(x, y, (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n));
      }
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageIO.write(out, "png", bytes);
    return bytes.toByteArray();
  }
}
