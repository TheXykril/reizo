/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.export;

import java.util.List;

/**
 * One-click export settings for where a video goes (ADR 0037): size, frame rate, quality and
 * shutter. The sites re-encode every upload, so each preset sends them what they keep best: full
 * size, their own frame rate, and a high quality so their encoder starts from a clean picture.
 *
 * @param id stable name, also the end of the label's translation key
 * @param width output width in pixels
 * @param height output height in pixels
 * @param fps frames per second
 * @param crf quality (lower is better)
 * @param motionBlur renders averaged per frame; 1 is off
 * @param shutterAngle shutter in degrees, used with motion blur
 */
public record UploadPreset(
    String id, int width, int height, int fps, int crf, int motionBlur, int shutterAngle) {
  /** YouTube: 1080p at 60 fps. */
  public static final UploadPreset YOUTUBE =
      new UploadPreset("youtube", 1920, 1080, 60, 18, 1, 180);

  /** YouTube in 4K: YouTube gives 4K uploads a better encode, even when watched at 1080p. */
  public static final UploadPreset YOUTUBE_4K =
      new UploadPreset("youtube_4k", 3840, 2160, 60, 18, 1, 180);

  /** YouTube Shorts: vertical 1080x1920 at 60 fps. */
  public static final UploadPreset SHORTS = new UploadPreset("shorts", 1080, 1920, 60, 18, 1, 180);

  /** TikTok: vertical 1080x1920; TikTok plays 60 fps uploads. */
  public static final UploadPreset TIKTOK = new UploadPreset("tiktok", 1080, 1920, 60, 18, 1, 180);

  /** Instagram Reels: vertical 1080x1920 at 30 fps, the rate Instagram plays Reels at. */
  public static final UploadPreset REELS = new UploadPreset("reels", 1080, 1920, 30, 18, 4, 180);

  /** Film look: 24 fps with a 180° shutter's motion blur. */
  public static final UploadPreset CINEMA = new UploadPreset("cinema", 1920, 1080, 24, 16, 8, 180);

  /** All presets, in the order the export screen shows them. */
  public static final List<UploadPreset> ALL =
      List.of(YOUTUBE, YOUTUBE_4K, SHORTS, TIKTOK, REELS, CINEMA);

  /** Shutter angles offered with motion blur, in degrees. */
  public static final List<Integer> SHUTTER_ANGLES = List.of(45, 90, 180, 270, 360);

  public UploadPreset {
    if (width < 16 || height < 16 || fps < 1 || fps > 240) {
      throw new IllegalArgumentException("bad preset " + id);
    }
  }

  /** Whether the video is taller than wide. */
  public boolean vertical() {
    return height > width;
  }

  /** Whether settings already match this preset. */
  public boolean matches(int w, int h, int f, int blur, int angle) {
    return w == width
        && h == height
        && f == fps
        && Math.max(1, blur) == motionBlur
        && (motionBlur <= 1 || shutter(angle) == shutter(shutterAngle));
  }

  /**
   * The part of a frame's interval the shutter stays open (0 to 1) for an angle in degrees: 180° is
   * half the frame, like film cameras; 360° blurs over the whole frame.
   */
  public static double shutter(int angleDegrees) {
    return Math.max(1, Math.min(360, angleDegrees)) / 360.0;
  }
}
