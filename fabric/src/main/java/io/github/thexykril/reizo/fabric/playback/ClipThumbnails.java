/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import io.github.thexykril.reizo.fabric.ui.EditorView;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * Small pictures of the replay for the timeline's clips (filmstrips). While the editor is open, the
 * world is pictured once per {@link #STEP_MS} of replay time it shows, right after it is drawn and
 * before the editor frames it. Pictures are also kept on disk per recording
 * (reizo/cache/thumbnails/&lt;recording id&gt;), so a replay opened again has its filmstrips at once.
 */
public final class ClipThumbnails {
  /** Replay time covered by one picture. */
  public static final long STEP_MS = 1000;

  /** Picture width in pixels. */
  static final int WIDTH = 160;

  /** Pictures by replay time step, PNG-encoded. */
  private static final Map<Long, byte[]> pictures = new ConcurrentHashMap<>();

  /** Bumped when a picture is added, so the timeline can redraw. */
  private static final AtomicInteger version = new AtomicInteger();

  private static long lastCaptureNanos;
  private static long pendingStep = -1;
  private static String replay;

  private ClipThumbnails() {}

  /** Called every frame right after the world is drawn. */
  public static void afterWorld(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null) {
      return;
    }
    String id = String.valueOf(ReplayPlayback.metadata() == null ? null : ReplayPlayback.metadata().id);
    if (!id.equals(replay)) {
      pictures.clear();
      replay = id;
      version.incrementAndGet();
      loadCached(mc, id);
    }
    if (!(mc.screen instanceof EditorView)
        || ExportSession.isExporting()
        || mc.level == null
        || server.isReconfiguring()
        || pendingStep >= 0) {
      return;
    }
    long now = System.nanoTime();
    // At most a few pictures a second, so that playback stays smooth.
    if (now - lastCaptureNanos < 250_000_000L) {
      return;
    }
    long step = server.replayTimeMs() / STEP_MS;
    if (pictures.containsKey(step)) {
      return;
    }
    lastCaptureNanos = now;
    pendingStep = step;
    RenderTarget target = mc.getMainRenderTarget();
    Screenshot.takeScreenshot(target, image -> store(step, image));
  }

  /** Forgets every picture; for tests. */
  public static void forget() {
    pictures.clear();
    version.incrementAndGet();
  }

  /** Whether a picture of this step exists. */
  public static boolean has(long step) {
    return pictures.containsKey(step);
  }

  /** Takes the picture of a step now, from the frame just drawn; for the background fill. */
  static boolean captureNow(Minecraft mc, long step) {
    if (pendingStep >= 0) {
      return false;
    }
    pendingStep = step;
    lastCaptureNanos = System.nanoTime();
    Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> store(step, image));
    return true;
  }

  /** True while a picture is being encoded. */
  static boolean busy() {
    return pendingStep >= 0;
  }

  private static void store(long step, NativeImage image) {
    int w;
    int h;
    int[] abgr;
    try (image) {
      w = image.getWidth();
      h = image.getHeight();
      abgr = image.getPixelsABGR();
    }
    String forReplay = replay;
    CompletableFuture.runAsync(
        () -> {
          try {
            byte[] png = encode(abgr, w, h);
            if (forReplay != null && forReplay.equals(replay)) {
              pictures.put(step, png);
              version.incrementAndGet();
              saveCached(forReplay, step, png);
            }
          } catch (IOException | RuntimeException ignored) {
            // A missing picture only leaves a gap in the filmstrip.
          } finally {
            pendingStep = -1;
          }
        });
  }

  private static volatile java.nio.file.Path cacheRoot;

  /** The folder holding a recording's pictures, or null for a recording without an id. */
  private static java.nio.file.Path cacheDir(String id) {
    java.nio.file.Path root = cacheRoot;
    if (root == null || id == null || id.equals("null") || !id.matches("[A-Za-z0-9-]{1,64}")) {
      return null;
    }
    return root.resolve(id);
  }

  /** Loads the pictures kept from an earlier session of this recording, in the background. */
  private static void loadCached(Minecraft mc, String id) {
    cacheRoot = mc.gameDirectory.toPath().resolve("reizo").resolve("cache").resolve("thumbnails");
    java.nio.file.Path dir = cacheDir(id);
    java.nio.file.Path recording = ReplayPlayback.archive();
    CompletableFuture.runAsync(
        () -> {
          // Pictures taken while recording come first; the editor's own fill only adds the rest.
          if (recording != null) {
            var recorded =
                io.github.thexykril.reizo.core.storage.RecordingArchive.readFilmstrip(recording);
            if (id.equals(replay) && !recorded.isEmpty()) {
              recorded.forEach(pictures::putIfAbsent);
              version.incrementAndGet();
            }
          }
          if (dir == null) {
            return;
          }
          try (var files = java.nio.file.Files.list(dir)) {
            for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) files::iterator) {
              String name = f.getFileName().toString();
              if (!name.endsWith(".png") || !id.equals(replay)) {
                continue;
              }
              try {
                long step = Long.parseLong(name.substring(0, name.length() - 4));
                pictures.putIfAbsent(step, java.nio.file.Files.readAllBytes(f));
              } catch (NumberFormatException | IOException ignored) {
                // A broken file only leaves a gap; the picture is made again.
              }
            }
            version.incrementAndGet();
          } catch (java.nio.file.NoSuchFileException ignored) {
            // First time this recording is opened.
          } catch (IOException | RuntimeException ignored) {
            // No cache: pictures are made as usual.
          }
        });
  }

  private static void saveCached(String id, long step, byte[] png) {
    java.nio.file.Path dir = cacheDir(id);
    if (dir == null) {
      return;
    }
    try {
      java.nio.file.Files.createDirectories(dir);
      java.nio.file.Files.write(dir.resolve(step + ".png"), png);
    } catch (IOException ignored) {
      // Not kept: made again next time.
    }
  }

  /** How many of this session's pictures are kept on disk; for tests. */
  public static int cachedCount() {
    java.nio.file.Path dir = cacheDir(replay);
    if (dir == null) {
      return 0;
    }
    int n = 0;
    for (long step : pictures.keySet()) {
      if (java.nio.file.Files.isRegularFile(dir.resolve(step + ".png"))) {
        n++;
      }
    }
    return n;
  }

  /** The picture nearest to a replay time within a few steps, or null. */
  public static byte[] near(long replayMs) {
    long step = Math.max(0, replayMs / STEP_MS);
    for (int d = 0; d <= 3; d++) {
      byte[] p = pictures.get(step + d);
      if (p != null) {
        return p;
      }
      if (d > 0 && step - d >= 0 && (p = pictures.get(step - d)) != null) {
        return p;
      }
    }
    return null;
  }

  /** The picture of exactly this step, or null. */
  public static byte[] at(long step) {
    return pictures.get(step);
  }

  /** Changes whenever a picture is added or the replay changes. */
  public static int version() {
    return version.get();
  }

  /** How many pictures there are; for tests. */
  public static int count() {
    return pictures.size();
  }

  /** Point-samples the picture down to {@link #WIDTH} wide and encodes it as PNG. */
  public static byte[] encode(int[] abgr, int w, int h) throws IOException {
    return encode(abgr, w, h, WIDTH);
  }

  /** Point-samples the picture down to at most {@code maxWidth} wide and encodes it as PNG. */
  static byte[] encode(int[] abgr, int w, int h, int maxWidth) throws IOException {
    int tw = Math.min(maxWidth, w);
    int th = Math.max(1, Math.round(h * (tw / (float) w)));
    BufferedImage out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
    for (int ty = 0; ty < th; ty++) {
      int y0 = ty * h / th;
      int y1 = Math.max(y0 + 1, (ty + 1) * h / th);
      for (int tx = 0; tx < tw; tx++) {
        int x0 = tx * w / tw;
        int x1 = Math.max(x0 + 1, (tx + 1) * w / tw);
        long r = 0;
        long g = 0;
        long b = 0;
        int n = 0;
        // A 2x2 sample of the cell is smooth enough at this size and cheap.
        for (int y = y0; y < y1; y += Math.max(1, (y1 - y0) / 2)) {
          for (int x = x0; x < x1; x += Math.max(1, (x1 - x0) / 2)) {
            int p = abgr[y * w + x];
            r += p & 0xFF;
            g += (p >>> 8) & 0xFF;
            b += (p >>> 16) & 0xFF;
            n++;
          }
        }
        out.setRGB(tx, ty, (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n));
      }
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageIO.write(out, "png", bytes);
    return bytes.toByteArray();
  }
}
