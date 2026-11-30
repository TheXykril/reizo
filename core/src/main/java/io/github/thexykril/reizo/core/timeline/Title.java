/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import java.util.Objects;

/**
 * A text title over the video (ADR 0022): shown from {@code startMs} for {@code lengthMs} of video
 * time, at a point of the picture given as fractions of its width and height.
 *
 * @param words the text; lines split at {@code \n}
 * @param startMs video time it appears
 * @param lengthMs how long it stays
 * @param x horizontal anchor, 0 (left edge) to 1 (right edge)
 * @param y vertical anchor, 0 (top) to 1 (bottom)
 * @param size text height as a fraction of the picture height
 * @param color text colour, 0xAARRGGBB
 * @param style how the text is set off from the picture
 * @param align which side of the anchor the text sits on
 * @param animation how it comes in and goes out
 * @param fadeMs length of the in and out animations
 */
public record Title(
    String words,
    long startMs,
    long lengthMs,
    float x,
    float y,
    float size,
    int color,
    Style style,
    Align align,
    Animation animation,
    long fadeMs) {

  public static final long MIN_MS = 200;
  public static final float MIN_SIZE = 0.02f;
  public static final float MAX_SIZE = 0.3f;

  /** How the text is set off from the picture. */
  public enum Style {
    /** Just the text. */
    PLAIN,
    /** Text with a soft drop shadow. */
    SHADOW,
    /** Text on a rounded dark box. */
    BOX
  }

  /** Where the text sits relative to its anchor. */
  public enum Align {
    LEFT,
    CENTER,
    RIGHT
  }

  /** How a title appears and disappears. */
  public enum Animation {
    /** Opacity only. */
    FADE,
    /** Fades while rising into place. */
    RISE,
    /** Letters appear one by one, then it fades out. */
    TYPE,
    /** Grows from slightly smaller while fading in. */
    POP
  }

  /** Ready-made looks for new titles. */
  public enum Preset {
    /** Big and centred. */
    TITLE(0.5f, 0.45f, 0.11f, Style.SHADOW, Align.CENTER, Animation.POP),
    /** A name strip near the bottom left. */
    LOWER_THIRD(0.06f, 0.8f, 0.055f, Style.BOX, Align.LEFT, Animation.RISE),
    /** A line of speech at the bottom. */
    SUBTITLE(0.5f, 0.9f, 0.045f, Style.BOX, Align.CENTER, Animation.FADE),
    /** A small note at the top left. */
    CAPTION(0.04f, 0.07f, 0.04f, Style.SHADOW, Align.LEFT, Animation.TYPE);

    private final float x;
    private final float y;
    private final float size;
    private final Style style;
    private final Align align;
    private final Animation animation;

    Preset(float x, float y, float size, Style style, Align align, Animation animation) {
      this.x = x;
      this.y = y;
      this.size = size;
      this.style = style;
      this.align = align;
      this.animation = animation;
    }

    /** A new title of this look. */
    public Title make(String words, long startMs, long lengthMs) {
      return new Title(
          words, startMs, lengthMs, x, y, size, 0xFFFFFFFF, style, align, animation, 400);
    }
  }

  public Title {
    words = Objects.requireNonNullElse(words, "");
    startMs = Math.max(0, startMs);
    lengthMs = Math.max(MIN_MS, lengthMs);
    x = clamp(x, 0, 1);
    y = clamp(y, 0, 1);
    size = clamp(size, MIN_SIZE, MAX_SIZE);
    style = Objects.requireNonNullElse(style, Style.SHADOW);
    align = Objects.requireNonNullElse(align, Align.CENTER);
    animation = Objects.requireNonNullElse(animation, Animation.FADE);
    fadeMs = Math.max(0, Math.min(fadeMs, lengthMs / 2));
  }

  public long endMs() {
    return startMs + lengthMs;
  }

  /** Whether it shows at a video time. */
  public boolean showsAt(long videoMs) {
    return videoMs >= startMs && videoMs < endMs();
  }

  /** How far in it is at a video time: 0 before it starts animating in, 1 when fully shown. */
  public float inAt(long videoMs) {
    if (!showsAt(videoMs)) {
      return 0;
    }
    if (fadeMs <= 0) {
      return 1;
    }
    double in = Math.min(1, (videoMs - startMs) / (double) fadeMs);
    double out = Math.min(1, (endMs() - videoMs) / (double) fadeMs);
    return (float) smooth(Math.min(in, out));
  }

  /** How much of the text shows at a video time; below 1 only while a TYPE title types. */
  public float typedAt(long videoMs) {
    if (animation != Animation.TYPE || !showsAt(videoMs)) {
      return 1;
    }
    // Typing takes up to a third of the title, at most 40 ms a letter.
    long typing = Math.min(lengthMs / 3, Math.max(fadeMs, 40L * words.length()));
    return typing <= 0 ? 1 : (float) Math.min(1, (videoMs - startMs) / (double) typing);
  }

  public Title withWords(String t) {
    return new Title(t, startMs, lengthMs, x, y, size, color, style, align, animation, fadeMs);
  }

  public Title withTiming(long start, long length) {
    return new Title(words, start, length, x, y, size, color, style, align, animation, fadeMs);
  }

  public Title withPlace(float nx, float ny) {
    return new Title(
        words, startMs, lengthMs, nx, ny, size, color, style, align, animation, fadeMs);
  }

  public Title withSize(float s) {
    return new Title(words, startMs, lengthMs, x, y, s, color, style, align, animation, fadeMs);
  }

  public Title withColor(int c) {
    return new Title(words, startMs, lengthMs, x, y, size, c, style, align, animation, fadeMs);
  }

  public Title withStyle(Style s) {
    return new Title(words, startMs, lengthMs, x, y, size, color, s, align, animation, fadeMs);
  }

  public Title withAlign(Align a) {
    return new Title(words, startMs, lengthMs, x, y, size, color, style, a, animation, fadeMs);
  }

  public Title withAnimation(Animation a) {
    return new Title(words, startMs, lengthMs, x, y, size, color, style, align, a, fadeMs);
  }

  public Title withFade(long ms) {
    return new Title(words, startMs, lengthMs, x, y, size, color, style, align, animation, ms);
  }

  private static double smooth(double t) {
    return t * t * (3 - 2 * t);
  }

  private static float clamp(float v, float lo, float hi) {
    return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
  }
}
