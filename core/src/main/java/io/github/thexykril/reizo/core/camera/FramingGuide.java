/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

/**
 * Framing guides drawn over the editor's viewer (ADR 0031). They are only a help for framing: never
 * recorded, never exported. Each press of the guides key goes to the next set.
 */
public enum FramingGuide {
  OFF(0),
  /** Rule of thirds, a centre cross and the title-safe area. */
  THIRDS(0),
  /** The 9:16 part of the picture a vertical export keeps. */
  VERTICAL(9.0 / 16.0),
  /** The 1:1 square of a square export. */
  SQUARE(1),
  /** The 2.39:1 band of a widescreen ("scope") frame. */
  SCOPE(2.39);

  /** The share of the picture inside the action-safe and title-safe margins. */
  public static final double ACTION_SAFE = 0.93;

  public static final double TITLE_SAFE = 0.9;

  private final double aspect;

  FramingGuide(double aspect) {
    this.aspect = aspect;
  }

  /** The aspect (width / height) this guide marks out, or 0 for none. */
  public double aspect() {
    return aspect;
  }

  /** The next guide set, wrapping round to off. */
  public FramingGuide next() {
    FramingGuide[] all = values();
    return all[(ordinal() + 1) % all.length];
  }

  /**
   * The centred part of a picture of the given aspect this guide marks out, as fractions of the
   * picture: {x, y, width, height}. The whole picture when the guide marks no aspect.
   */
  public double[] crop(double pictureAspect) {
    if (aspect <= 0 || pictureAspect <= 0) {
      return new double[] {0, 0, 1, 1};
    }
    if (aspect < pictureAspect) {
      double w = aspect / pictureAspect;
      return new double[] {(1 - w) / 2, 0, w, 1};
    }
    double h = pictureAspect / aspect;
    return new double[] {0, (1 - h) / 2, 1, h};
  }
}
