/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.thexykril.reizo.core.timeline.Sequence;
import io.github.thexykril.reizo.core.timeline.Transition;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import io.github.thexykril.reizo.fabric.ui.EditorView;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * The outgoing picture of a blend transition for the editor's preview (ADR 0022). The editor plays
 * one world, so it can't show both clips at once: just before playback crosses a cut with a blend,
 * the last picture of the outgoing clip is kept, and the editor mixes it over the incoming clip
 * while the blend lasts. The export blends the real moving pictures with FFmpeg.
 */
public final class BlendPreview {
  /** Width of the kept picture: enough for the editor's viewer. */
  static final int WIDTH = 960;

  /** How long before a cut the outgoing picture is taken, in video time. */
  static final long LEAD_MS = 150;

  private static volatile byte[] held;
  private static volatile int heldCut = -1;
  private static final AtomicInteger version = new AtomicInteger();
  private static volatile boolean pending;
  private static int wantedCut = -1;

  private BlendPreview() {}

  /** Called every frame right after the world is drawn. */
  public static void afterWorld(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null
        || !(mc.screen instanceof EditorView)
        || ExportSession.isExporting()
        || mc.level == null
        || server.isReconfiguring()
        || pending) {
      return;
    }
    Sequence seq = ReplayEditor.sequence();
    long video = ReplayEditor.videoNow();
    if (seq.size() < 2 || video < 0) {
      return;
    }
    for (int i = 1; i < seq.size(); i++) {
      Transition t = seq.transitionInto(i);
      long cut = seq.startOf(i);
      if (!t.kind().isBlend() || video < cut - LEAD_MS || video >= cut) {
        continue;
      }
      if (heldCut == i && wantedCut == i) {
        return;
      }
      int cutIndex = i;
      wantedCut = i;
      pending = true;
      Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> store(cutIndex, image));
      return;
    }
    // Away from every cut: the next crossing takes a fresh picture.
    if (wantedCut >= 0 && !nearAnyBlend(seq, video)) {
      wantedCut = -1;
    }
  }

  private static boolean nearAnyBlend(Sequence seq, long video) {
    for (int i = 1; i < seq.size(); i++) {
      Transition t = seq.transitionInto(i);
      long cut = seq.startOf(i);
      if (t.kind().isBlend() && video >= cut - LEAD_MS && video < cut + t.durationMs()) {
        return true;
      }
    }
    return false;
  }

  private static void store(int cut, NativeImage image) {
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
            held = ClipThumbnails.encode(abgr, w, h, WIDTH);
            heldCut = cut;
            version.incrementAndGet();
          } catch (IOException | RuntimeException ignored) {
            // Without the picture the editor falls back to the clip's filmstrip picture.
          } finally {
            pending = false;
          }
        });
  }

  /** The kept outgoing picture (PNG) for the cut into clip {@code index}, or null. */
  public static byte[] heldFor(int index) {
    return heldCut == index ? held : null;
  }

  /** Changes whenever a new picture is kept. */
  public static int version() {
    return version.get();
  }

  /** Forgets the kept picture, when the clips change. */
  public static void clear() {
    held = null;
    heldCut = -1;
    wantedCut = -1;
    version.incrementAndGet();
  }
}
