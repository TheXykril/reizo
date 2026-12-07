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
 * @param pin the player a name tag follows (a UUID, or {@link #PIN_RECORDED}); empty for a title
 *     placed in the picture (ADR 0032)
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
    long fadeMs,
    String pin) {

  /** A name tag that follows the recording player. */
  public static final String PIN_RECORDED = "recorded";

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
    BOX,
    /**
     * A lower-third card: a dark box with an accent stripe in the title's colour at its side; the
     * first line is the name in white, further lines smaller and dimmer.
     */
    CARD,
    /** Text with a thick dark outline: the short-video caption look (ADR 0040). */
    OUTLINE,
    /** Text with a soft glow in the title's colour. */
    GLOW,
    /** Text on a rounded pill in the title's colour. */
    PILL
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
    POP,
    /** Words pop in one after another (ADR 0040). */
    WORDS,
    /** All words show; the one being said lights up, as in karaoke. */
    KARAOKE,
    /** Springs in from nothing, overshooting a little. */
    BOUNCE,
    /** Slides in from the side. */
    SLIDE,
    /** The letters keep waving up and down. */
    WAVE,
    /** Slams in from big, with a jolt. */
    SLAM
  }

  /** How long one word takes to pop in, ms. */
  public static final long WORD_POP_MS = 140;

  /** Ready-made looks for new titles. */
  public enum Preset {
    /** Big and centred. */
    TITLE(0.5f, 0.45f, 0.11f, Style.SHADOW, Align.CENTER, Animation.POP),
    /** A name strip near the bottom left. */
    LOWER_THIRD(0.06f, 0.8f, 0.055f, Style.CARD, Align.LEFT, Animation.RISE),
    /** A line of speech at the bottom. */
    SUBTITLE(0.5f, 0.9f, 0.045f, Style.BOX, Align.CENTER, Animation.FADE),
    /** A small note at the top left. */
    CAPTION(0.04f, 0.07f, 0.04f, Style.SHADOW, Align.LEFT, Animation.TYPE),
    /** A small name over a player's head that follows them (pin it with {@link #withPin}). */
    NAME_TAG(0.5f, 0.5f, 0.035f, Style.BOX, Align.CENTER, Animation.FADE),
    /**
     * A short-video caption (ADR 0040): big outlined words popping in, a little below the middle,
     * clear of what phone apps cover.
     */
    CAPTION_SHORT(0.5f, 0.66f, 0.058f, Style.OUTLINE, Align.CENTER, Animation.WORDS);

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
      int color = this == LOWER_THIRD ? 0xFF3B82F6 : 0xFFFFFFFF;
      return new Title(
          words, startMs, lengthMs, x, y, size, color, style, align, animation, 400, "");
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
    pin = Objects.requireNonNullElse(pin, "");
  }

  /** A title placed in the picture (not pinned to a player). */
  public Title(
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
    this(words, startMs, lengthMs, x, y, size, color, style, align, animation, fadeMs, "");
  }

  /** Whether it follows a player. */
  public boolean pinned() {
    return !pin.isEmpty();
  }

  public Title withPin(String p) {
    return new Title(
        words, startMs, lengthMs, x, y, size, color, style, align, animation, fadeMs, p);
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

  /**
   * How far word {@code index} of {@code count} has popped in at a video time (0 to 1), for {@link
   * Animation#WORDS}; 1 for other animations. Words come in spread over the first half of the
   * title, at most 320 ms apart.
   */
  public float wordIn(int index, int count, long videoMs) {
    if (animation != Animation.WORDS || count <= 0) {
      return 1;
    }
    if (!showsAt(videoMs)) {
      return 0;
    }
    long per = Math.max(60, Math.min(320, lengthMs / 2 / count));
    long appear = startMs + per * index;
    return (float) smooth(Math.max(0, Math.min(1, (videoMs - appear) / (double) WORD_POP_MS)));
  }

  /**
   * The word being said at a video time, for {@link Animation#KARAOKE}: the words are spread evenly
   * over the title; -1 for other animations.
   */
  public int spokenWord(int count, long videoMs) {
    if (animation != Animation.KARAOKE || count <= 0 || !showsAt(videoMs)) {
      return -1;
    }
    long span = Math.max(1, lengthMs - fadeMs);
    return (int) Math.max(0, Math.min(count - 1, (videoMs - startMs) * count / span));
  }

  /**
   * The scale the whole title is drawn at for its animation (1 when it rests): springs in for
   * {@link Animation#BOUNCE}, comes down from big for {@link Animation#SLAM}, grows a little for
   * {@link Animation#POP}.
   */
  public float scaleAt(long videoMs) {
    if (!showsAt(videoMs)) {
      return 1;
    }
    double t = (videoMs - startMs) / 1000.0;
    double out = fadeMs <= 0 ? 1 : Math.min(1, (endMs() - videoMs) / (double) fadeMs);
    return switch (animation) {
      case POP -> 0.85f + 0.15f * inAt(videoMs);
      case BOUNCE -> {
        // A damped spring from 0 to 1, then it shrinks away at the end.
        double spring = 1 - Math.exp(-6 * t) * Math.cos(11 * t);
        yield (float) Math.max(0, spring * (0.6 + 0.4 * smooth(out)));
      }
      case SLAM -> {
        double in = Math.min(1, t / 0.18);
        yield (float) (1 + 1.6 * (1 - in) * (1 - in));
      }
      default -> 1;
    };
  }

  public Title withWords(String t) {
    return new Title(t, startMs, lengthMs, x, y, size, color, style, align, animation, fadeMs, pin);
  }

  public Title withTiming(long start, long length) {
    return new Title(words, start, length, x, y, size, color, style, align, animation, fadeMs, pin);
  }

  public Title withPlace(float nx, float ny) {
    return new Title(
        words, startMs, lengthMs, nx, ny, size, color, style, align, animation, fadeMs, pin);
  }

  public Title withSize(float s) {
    return new Title(
        words, startMs, lengthMs, x, y, s, color, style, align, animation, fadeMs, pin);
  }

  public Title withColor(int c) {
    return new Title(words, startMs, lengthMs, x, y, size, c, style, align, animation, fadeMs, pin);
  }

  public Title withStyle(Style s) {
    return new Title(words, startMs, lengthMs, x, y, size, color, s, align, animation, fadeMs, pin);
  }

  public Title withAlign(Align a) {
    return new Title(words, startMs, lengthMs, x, y, size, color, style, a, animation, fadeMs, pin);
  }

  public Title withAnimation(Animation a) {
    return new Title(words, startMs, lengthMs, x, y, size, color, style, align, a, fadeMs, pin);
  }

  public Title withFade(long ms) {
    return new Title(words, startMs, lengthMs, x, y, size, color, style, align, animation, ms, pin);
  }

  private static double smooth(double t) {
    return t * t * (3 - 2 * t);
  }

  private static float clamp(float v, float lo, float hi) {
    return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
  }
}
