/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import io.github.thexykril.reizo.core.timeline.Sequence;
import io.github.thexykril.reizo.core.timeline.Title;
import io.github.thexykril.reizo.core.timeline.Transition;
import io.github.thexykril.reizo.fabric.RecorderClient;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import io.github.thexykril.reizo.fabric.playback.EditorViewport;
import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Draws what the editor adds over the picture (ADR 0022): text titles and dip transitions, at the
 * video time on screen. It is a HUD layer after the sleep overlay, which the game draws even with
 * the HUD hidden, so exports include it. While the editor frames the world in a box, it draws into
 * that box.
 */
public final class VideoOverlay {
  /** Titles are set in Inter, rasterised large so that big titles stay sharp. */
  private static final Style TITLE =
      Style.EMPTY.withFont(
          new FontDescription.Resource(Identifier.fromNamespaceAndPath("reizo", "title")));

  /** The title font's line height, in GUI pixels before scaling. */
  private static final float LINE = 9f;

  private VideoOverlay() {}

  public static void register() {
    HudElementRegistry.attachElementAfter(
        VanillaHudElements.SLEEP,
        Identifier.fromNamespaceAndPath(RecorderClient.MOD_ID, "video_overlay"),
        (graphics, tickCounter) -> render(graphics));
  }

  private static void render(GuiGraphics g) {
    Minecraft mc = Minecraft.getInstance();
    if (!ReplayPlayback.isActive()) {
      return;
    }
    // In the editor the world sits in a box; elsewhere (and in exports) it fills the window.
    float[] box =
        mc.screen instanceof EditorView && !ExportSession.isExporting()
            ? EditorViewport.rect()
            : null;
    if (box == null && mc.screen instanceof EditorView && !ExportSession.isExporting()) {
      // A small editor without a world view: nothing to draw on.
      return;
    }
    long now = ReplayEditor.videoNow();
    if (now < 0) {
      return;
    }
    float gw = g.guiWidth();
    float gh = g.guiHeight();
    float x0 = box == null ? 0 : box[0] * gw;
    float y0 = box == null ? 0 : box[1] * gh;
    float w = box == null ? gw : box[2] * gw;
    float h = box == null ? gh : box[3] * gh;
    List<Title> titles = ReplayEditor.titles();
    for (Title t : titles) {
      if (t.showsAt(now)) {
        title(g, mc.font, t, now, x0, y0, w, h);
      }
    }
    Sequence seq = ReplayEditor.sequence();
    Sequence.Dip dip = seq.isEmpty() ? null : seq.dipAt(now);
    if (dip != null) {
      int rgb = dip.kind() == Transition.Kind.DIP_WHITE ? 0xFFFFFF : 0x000000;
      int a = Math.round(Math.max(0, Math.min(1, dip.amount())) * 255);
      g.fill(
          (int) Math.floor(x0),
          (int) Math.floor(y0),
          (int) Math.ceil(x0 + w),
          (int) Math.ceil(y0 + h),
          (a << 24) | rgb);
    }
  }

  /** One title, scaled to the picture: its size is a fraction of the picture height. */
  static void title(
      GuiGraphics g, Font font, Title t, long now, float x0, float y0, float w, float h) {
    float in = t.inAt(now);
    if (in <= 0.001f) {
      return;
    }
    String text = t.words();
    float typed = t.typedAt(now);
    if (typed < 1) {
      text = text.substring(0, Math.round(text.length() * typed));
    }
    String[] lines = text.split("\n", -1);
    float scale = t.size() * h / LINE;
    float alpha = t.animation() == Title.Animation.TYPE ? (typed < 1 ? 1 : in) : in;
    float rise = 0;
    float grow = 1;
    switch (t.animation()) {
      case RISE -> rise = (1 - in) * 0.6f * LINE;
      case POP -> grow = 0.85f + 0.15f * in;
      default -> {}
    }
    float lineGap = LINE * 1.15f;
    int widest = 0;
    for (String line : lines) {
      widest = Math.max(widest, font.width(styled(line)));
    }
    float blockH = lineGap * lines.length - (lineGap - LINE);
    // The anchor is a point in the picture; the block hangs from it by its alignment and centre.
    float ax = x0 + t.x() * w;
    float ay = y0 + t.y() * h;
    g.pose().pushMatrix();
    g.pose().translate(ax, ay);
    g.pose().scale(scale * grow, scale * grow);
    g.pose().translate(0, rise);
    float left =
        switch (t.align()) {
          case LEFT -> 0;
          case CENTER -> -widest / 2f;
          case RIGHT -> -widest;
        };
    float top = -blockH / 2f;
    int a = Math.round(alpha * ((t.color() >>> 24) & 0xFF));
    if (t.style() == Title.Style.BOX && !text.isBlank()) {
      int boxA = Math.round(alpha * 0.62f * 255);
      float pad = 3.5f;
      // Rounded look from three rectangles, at the scaled resolution.
      int bx0 = Math.round(left - pad);
      int by0 = Math.round(top - pad + 0.5f);
      int bx1 = Math.round(left + widest + pad);
      int by1 = Math.round(top + blockH + pad - 0.5f);
      int c = (boxA << 24) | 0x0B0F14;
      g.fill(bx0 + 1, by0, bx1 - 1, by1, c);
      g.fill(bx0, by0 + 1, bx0 + 1, by1 - 1, c);
      g.fill(bx1 - 1, by0 + 1, bx1, by1 - 1, c);
    }
    for (int i = 0; i < lines.length; i++) {
      MutableComponent line = styled(lines[i]);
      int lw = font.width(line);
      float lx =
          switch (t.align()) {
            case LEFT -> left;
            case CENTER -> -lw / 2f;
            case RIGHT -> -lw;
          };
      float ly = top + i * lineGap;
      g.pose().pushMatrix();
      g.pose().translate(lx, ly);
      if (t.style() == Title.Style.SHADOW) {
        // A soft shadow: a few faint offset copies instead of the game's hard one.
        int sa = Math.round(a * 0.22f) << 24;
        for (float[] o : SHADOW) {
          g.pose().pushMatrix();
          g.pose().translate(o[0], o[1]);
          g.drawString(font, line, 0, 0, sa, false);
          g.pose().popMatrix();
        }
      }
      g.drawString(font, line, 0, 0, (a << 24) | (t.color() & 0xFFFFFF), false);
      g.pose().popMatrix();
    }
    g.pose().popMatrix();
  }

  private static final float[][] SHADOW = {
    {0.35f, 0.45f}, {0.6f, 0.75f}, {0.15f, 0.9f}, {0.8f, 0.3f}
  };

  private static MutableComponent styled(String s) {
    return Component.literal(s).withStyle(TITLE);
  }
}
