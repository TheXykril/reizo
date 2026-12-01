/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import java.util.Objects;

/**
 * How a clip begins after the clip before it (ADR 0022). Dips fade the picture to a colour and
 * back, centred on the cut; blends mix the end of the previous clip into the start of this one.
 *
 * @param kind the look of the transition
 * @param durationMs how long it takes; 0 for a cut
 */
public record Transition(Kind kind, long durationMs) {

  /** Longest transition, in ms. */
  public static final long MAX_MS = 5000;

  /** The default length when a transition is picked. */
  public static final long DEFAULT_MS = 600;

  public static final Transition CUT = new Transition(Kind.CUT, 0);

  /** The kinds of transition. */
  public enum Kind {
    /** A hard cut. */
    CUT(null, false),
    /** Fade to black and back. */
    DIP_BLACK(null, true),
    /** Fade to white and back. */
    DIP_WHITE(null, true),
    /** The previous clip fades into this one. */
    CROSSFADE("fade", false),
    /** This clip wipes in from the right. */
    WIPE("wipeleft", false),
    /** This clip slides in from the right, pushing the previous one out. */
    SLIDE("slideleft", false),
    /** This clip opens from the centre in a growing circle. */
    CIRCLE("circleopen", false);

    private final String xfade;
    private final boolean dip;

    Kind(String xfade, boolean dip) {
      this.xfade = xfade;
      this.dip = dip;
    }

    /** FFmpeg's xfade transition name for a blend, or null for cuts and dips. */
    public String xfade() {
      return xfade;
    }

    /** Whether the game draws this one (a dip) rather than FFmpeg mixing two clips. */
    public boolean isDip() {
      return dip;
    }

    /** Whether the previous clip and this one are mixed. */
    public boolean isBlend() {
      return xfade != null;
    }
  }

  public Transition {
    kind = Objects.requireNonNullElse(kind, Kind.CUT);
    durationMs = kind == Kind.CUT ? 0 : Math.max(100, Math.min(MAX_MS, durationMs));
  }

  public static Transition of(Kind kind) {
    return new Transition(kind, DEFAULT_MS);
  }

  public boolean isCut() {
    return kind == Kind.CUT;
  }

  /** The same kind with another length. */
  public Transition withDuration(long ms) {
    return new Transition(kind, ms);
  }

  /**
   * How far a dip covers the picture at {@code videoMs}, from 0 (clear) to 1 (all colour), for a
   * cut at {@code cutMs} with this transition.
   */
  public float dipAmount(long cutMs, long videoMs) {
    if (!kind.isDip()) {
      return 0;
    }
    double half = durationMs / 2.0;
    double d = Math.abs(videoMs - cutMs);
    if (d >= half) {
      return 0;
    }
    double t = 1 - d / half;
    return (float) (t * t * (3 - 2 * t));
  }

  /**
   * How far a blend has progressed at {@code videoMs} for a cut at {@code cutMs}: -1 outside it,
   * else 0 (all previous clip) to 1 (all this clip). Blends run over the first part of this clip.
   */
  public float blendProgress(long cutMs, long videoMs) {
    if (!kind.isBlend() || videoMs < cutMs || videoMs >= cutMs + durationMs) {
      return -1;
    }
    return (float) (videoMs - cutMs) / durationMs;
  }
}
