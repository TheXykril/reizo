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
    Title.Animation anim = t.animation();
    // Animations that build the text word by word keep it fully opaque while they do.
    float alpha =
        switch (anim) {
          case TYPE -> typed < 1 ? 1 : in;
          case WORDS, KARAOKE, BOUNCE, SLAM -> fadeOut(t, now);
          default -> in;
        };
    float rise = 0;
    float slide = 0;
    float grow = t.scaleAt(now);
    switch (anim) {
      case RISE -> rise = (1 - in) * 0.6f * LINE;
      case SLIDE -> slide = (1 - in) * -1.2f * LINE * (t.align() == Title.Align.RIGHT ? -1 : 1);
      default -> {}
    }
    if (grow <= 0.01f) {
      return;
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
    if (t.pinned()) {
      // A name tag: just over its player's head, wherever they are in the picture (ADR 0032).
      float[] at = pinPoint(t.pin(), w / Math.max(1f, h));
      if (at == null) {
        return;
      }
      ax = x0 + at[0] * w;
      ay = y0 + at[1] * h - blockH * scale * grow / 2f - 2;
    }
    if (t.style() == Title.Style.CARD) {
      card(g, font, lines, t, alpha, ax, ay, scale * grow, rise + slide);
      return;
    }
    g.pose().pushMatrix();
    g.pose().translate(ax, ay);
    if (anim == Title.Animation.SLAM && now - t.startMs() < 320) {
      // The jolt as it lands.
      double j = (now - t.startMs()) / 320.0;
      float amount = (float) ((1 - j) * 0.08 * LINE * scale);
      g.pose().translate(amount * (float) Math.sin(now * 0.11), amount * (float) Math.cos(now * 0.13));
    }
    g.pose().scale(scale * grow, scale * grow);
    g.pose().translate(slide, rise);
    float left =
        switch (t.align()) {
          case LEFT -> 0;
          case CENTER -> -widest / 2f;
          case RIGHT -> -widest;
        };
    float top = -blockH / 2f;
    int a = Math.round(alpha * ((t.color() >>> 24) & 0xFF));
    if ((t.style() == Title.Style.BOX || t.style() == Title.Style.PILL) && !text.isBlank()) {
      boolean pill = t.style() == Title.Style.PILL;
      int boxA = Math.round(alpha * (pill ? 0.92f : 0.62f) * 255);
      float pad = pill ? 4.5f : 3.5f;
      int bx0 = Math.round(left - pad);
      int by0 = Math.round(top - pad + 0.5f);
      int bx1 = Math.round(left + widest + pad);
      int by1 = Math.round(top + blockH + pad - 0.5f);
      int c = (boxA << 24) | (pill ? t.color() & 0xFFFFFF : 0x0B0F14);
      // Rounded look from stacked rectangles, at the scaled resolution; a pill rounds more.
      int r = pill ? 3 : 1;
      for (int i = 0; i < r; i++) {
        int inset = r - i;
        g.fill(bx0 + inset, by0 + i, bx1 - inset, by0 + i + 1, c);
        g.fill(bx0 + inset, by1 - i - 1, bx1 - inset, by1 - i, c);
      }
      g.fill(bx0, by0 + r, bx1, by1 - r, c);
    }
    int textRgb = t.color() & 0xFFFFFF;
    if (t.style() == Title.Style.PILL) {
      // On a pill in the title's colour, the words are white or black, whichever reads better.
      textRgb = luma(t.color()) > 0.6 ? 0x111111 : 0xFFFFFF;
    } else if (t.style() == Title.Style.GLOW) {
      textRgb = 0xFFFFFF;
    }
    // Karaoke: the word being said lights up in the accent; the others stay white.
    int accent = (t.color() & 0xFFFFFF) == 0xFFFFFF ? 0xFFD84D : t.color() & 0xFFFFFF;
    int count = 0;
    for (String line : lines) {
      count += words(line).length;
    }
    int spoken = t.spokenWord(count, now);
    int wordIndex = 0;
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
      boolean perWord =
          anim == Title.Animation.WORDS
              || anim == Title.Animation.KARAOKE
              || anim == Title.Animation.WAVE;
      if (!perWord) {
        decorated(g, font, line, lx, ly, a, textRgb, t);
        continue;
      }
      float space = font.width(styled(" "));
      float cx = lx;
      int charIndex = 0;
      for (String word : words(lines[i])) {
        MutableComponent wc = styled(word);
        float ww = font.width(wc);
        float wordIn = t.wordIn(wordIndex, count, now);
        if (wordIn > 0.001f) {
          int wa = Math.round(a * Math.min(1, wordIn * 1.5f));
          int rgb = wordIndex == spoken ? accent : textRgb;
          float s = wordIndex == spoken ? 1.08f : 0.55f + 0.45f * wordIn + overshoot(wordIn);
          g.pose().pushMatrix();
          g.pose().translate(cx + ww / 2f, ly + LINE / 2f);
          g.pose().scale(s, s);
          if (anim == Title.Animation.WAVE) {
            // Each letter on its own, riding a wave along the line.
            float ox = -ww / 2f;
            for (int k = 0; k < word.length(); k++) {
              String ch = word.substring(k, k + 1);
              MutableComponent cc = styled(ch);
              float dy = (float) Math.sin(now / 1000.0 * 6 - (charIndex + k) * 0.55) * 1.3f;
              decorated(g, font, cc, ox, -LINE / 2f + dy, wa, rgb, t);
              ox += font.width(cc);
            }
          } else {
            decorated(g, font, wc, -ww / 2f, -LINE / 2f, wa, rgb, t);
          }
          g.pose().popMatrix();
        }
        cx += ww + space;
        charIndex += word.length() + 1;
        wordIndex++;
      }
    }
    g.pose().popMatrix();
  }

  /** How faded out a title that builds word by word is: 1 until its fade-out starts. */
  private static float fadeOut(Title t, long now) {
    if (!t.showsAt(now)) {
      return 0;
    }
    long left = t.endMs() - now;
    return t.fadeMs() <= 0 ? 1 : Math.min(1, left / (float) t.fadeMs());
  }

  /** A little extra size halfway through a word's pop, so it lands with a bounce. */
  private static float overshoot(float in) {
    return in >= 1 ? 0 : (float) Math.sin(in * Math.PI) * 0.12f;
  }

  /** The words of a line (runs of spaces count as one). */
  private static String[] words(String line) {
    String trimmed = line.strip();
    return trimmed.isEmpty() ? new String[0] : trimmed.split(" +");
  }

  private static double luma(int argb) {
    return (0.2126 * (argb >> 16 & 0xFF) + 0.7152 * (argb >> 8 & 0xFF) + 0.0722 * (argb & 0xFF))
        / 255.0;
  }

  /** Text with the title style's decoration (soft shadow, outline or glow) under it. */
  private static void decorated(
      GuiGraphics g, Font font, MutableComponent text, float x, float y, int a, int rgb, Title t) {
    g.pose().pushMatrix();
    g.pose().translate(x, y);
    switch (t.style()) {
      case SHADOW -> {
        // A soft shadow: a few faint offset copies instead of the game's hard one.
        int sa = Math.round(a * 0.22f) << 24;
        for (float[] o : SHADOW) {
          offset(g, font, text, o[0], o[1], sa);
        }
      }
      case OUTLINE -> {
        // A thick dark edge all round, as short-video captions have.
        int oa = Math.round(a * 0.95f) << 24 | 0x0A0A0A;
        for (float[] o : OUTLINE) {
          offset(g, font, text, o[0], o[1], oa);
        }
      }
      case GLOW -> {
        int ga = Math.round(a * 0.16f) << 24 | (t.color() & 0xFFFFFF);
        for (float[] o : GLOW) {
          offset(g, font, text, o[0], o[1], ga);
        }
      }
      default -> {}
    }
    g.drawString(font, text, 0, 0, (a << 24) | rgb, false);
    g.pose().popMatrix();
  }

  private static void offset(
      GuiGraphics g, Font font, MutableComponent text, float dx, float dy, int argb) {
    g.pose().pushMatrix();
    g.pose().translate(dx, dy);
    g.drawString(font, text, 0, 0, argb, false);
    g.pose().popMatrix();
  }

  private static final float[][] OUTLINE = {
    {-0.9f, 0}, {0.9f, 0}, {0, -0.9f}, {0, 0.9f},
    {-0.65f, -0.65f}, {0.65f, -0.65f}, {-0.65f, 0.65f}, {0.65f, 0.65f},
    {0.5f, 1.2f}, {1.1f, 1.1f}
  };

  private static final float[][] GLOW = {
    {-1.4f, 0}, {1.4f, 0}, {0, -1.4f}, {0, 1.4f},
    {-1, -1}, {1, -1}, {-1, 1}, {1, 1},
    {-0.6f, 0}, {0.6f, 0}, {0, -0.6f}, {0, 0.6f}
  };

  /**
   * A lower-third card: a dark box with an accent stripe in the title's colour; the first line is
   * the name in white, the others smaller and dimmer. The anchor is the card's left (or right)
   * edge at its vertical centre.
   */
  private static void card(
      GuiGraphics g,
      Font font,
      String[] lines,
      Title t,
      float alpha,
      float ax,
      float ay,
      float scale,
      float rise) {
    if (lines.length == 0 || String.join("", lines).isBlank()) {
      return;
    }
    float small = 0.72f;
    float gap = 2.5f;
    float width = font.width(styled(lines[0]));
    float height = LINE;
    for (int i = 1; i < lines.length; i++) {
      width = Math.max(width, font.width(styled(lines[i])) * small);
      height += gap + LINE * small;
    }
    float stripe = 1.6f;
    float pad = 4f;
    float cardW = stripe + pad * 2 + width;
    float cardH = height + pad * 2;
    float left =
        switch (t.align()) {
          case LEFT -> 0;
          case CENTER -> -cardW / 2f;
          case RIGHT -> -cardW;
        };
    float top = -cardH / 2f;
    // The card slides in from its stripe side as it fades in.
    float slide = rise * 2.5f * (t.align() == Title.Align.RIGHT ? 1 : -1);
    g.pose().pushMatrix();
    g.pose().translate(ax, ay);
    g.pose().scale(scale, scale);
    g.pose().translate(slide, 0);
    int boxA = Math.round(alpha * 0.72f * 255);
    g.fill(
        Math.round(left),
        Math.round(top),
        Math.round(left + cardW),
        Math.round(top + cardH),
        (boxA << 24) | 0x0B0F14);
    int accentA = Math.round(alpha * ((t.color() >>> 24) & 0xFF));
    g.fill(
        Math.round(left),
        Math.round(top),
        Math.round(left + stripe),
        Math.round(top + cardH),
        (accentA << 24) | (t.color() & 0xFFFFFF));
    int a = Math.round(alpha * 255);
    float y = top + pad;
    for (int i = 0; i < lines.length; i++) {
      float s = i == 0 ? 1 : small;
      g.pose().pushMatrix();
      g.pose().translate(left + stripe + pad, y);
      g.pose().scale(s, s);
      g.drawString(font, styled(lines[i]), 0, 0, (a << 24) | (i == 0 ? 0xFFFFFF : 0xC4CAD3), false);
      g.pose().popMatrix();
      y += LINE * s + gap;
    }
    g.pose().popMatrix();
  }

  /**
   * Where the point just over a pinned player's head shows in the picture, as fractions of its
   * width and height; null while the player is not there, behind the camera or off the picture.
   */
  public static float[] pinPoint(String pin, float aspect) {
    Minecraft mc = Minecraft.getInstance();
    net.minecraft.world.entity.Entity e =
        io.github.thexykril.reizo.fabric.playback.PathAim.target(pin);
    double[] pose = io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc);
    if (e == null || pose == null || e == mc.getCameraEntity()) {
      return null;
    }
    float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
    net.minecraft.world.phys.Vec3 head = e.getPosition(partial).add(0, e.getBbHeight() + 0.35, 0);
    float fov = ReplayEditor.fovNow();
    if (Float.isNaN(fov)) {
      fov = mc.options.fov().get().floatValue();
    }
    double[] p =
        io.github.thexykril.reizo.core.camera.ScreenPoint.of(
            pose[0],
            pose[1],
            pose[2],
            pose[3],
            pose[4],
            ReplayEditor.rollNow(),
            fov,
            aspect,
            head.x,
            head.y,
            head.z);
    if (p == null || p[0] < -0.05 || p[0] > 1.05 || p[1] < -0.05 || p[1] > 1.05) {
      return null;
    }
    return new float[] {(float) p[0], (float) p[1]};
  }

  private static final float[][] SHADOW = {
    {0.35f, 0.45f}, {0.6f, 0.75f}, {0.15f, 0.9f}, {0.8f, 0.3f}
  };

  private static MutableComponent styled(String s) {
    return Component.literal(s).withStyle(TITLE);
  }
}
