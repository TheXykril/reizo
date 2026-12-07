/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import java.util.Objects;

/**
 * One block on the camera track (ADR 0025): from {@code startMs} to {@code endMs} of replay time
 * the video is filmed by the camera path, by a camera that follows a player, or from a player's own
 * view.
 *
 * @param startMs replay time the shot begins
 * @param endMs replay time the shot ends (exclusive)
 * @param kind which camera films it
 * @param target the followed or viewed player's UUID as text; empty for the recorded player, and
 *     unused by {@link Kind#PATH}
 * @param targetName the player's name when the shot was made, for labels
 * @param smoothOutMs how long the camera glides from the view before the shot into this one (ADR
 *     0026); 0 cuts straight to it
 * @param follow how a {@link Kind#FOLLOW} shot frames its player (ADR 0028); {@link
 *     FollowStyle#DEFAULT} for the other kinds
 */
public record CameraShot(
    long startMs,
    long endMs,
    Kind kind,
    String target,
    String targetName,
    long smoothOutMs,
    FollowStyle follow) {

  /** Shots never get shorter than this, so they stay visible and grabbable. */
  public static final long MIN_MS = 250;

  /** The longest glide into a shot. */
  public static final long MAX_SMOOTH_MS = 5_000;

  /** Which camera films a shot. */
  public enum Kind {
    /** The keyframed camera path. */
    PATH,
    /** A camera that glides behind a player. */
    FOLLOW,
    /** Through a player's own eyes. */
    POV;

    /** Whether the shot needs a player. */
    public boolean needsPlayer() {
      return this != PATH;
    }
  }

  public CameraShot {
    Objects.requireNonNull(kind, "kind");
    if (startMs < 0) {
      throw new IllegalArgumentException("startMs < 0: " + startMs);
    }
    if (endMs <= startMs) {
      throw new IllegalArgumentException("empty shot " + startMs + ".." + endMs);
    }
    target = kind.needsPlayer() && target != null ? target : "";
    targetName = kind.needsPlayer() && targetName != null ? targetName : "";
    smoothOutMs = Math.max(0, Math.min(MAX_SMOOTH_MS, smoothOutMs));
    follow = follow == null ? FollowStyle.DEFAULT : follow;
  }

  /** A shot with the default follow style. */
  public CameraShot(
      long startMs, long endMs, Kind kind, String target, String targetName, long smoothOutMs) {
    this(startMs, endMs, kind, target, targetName, smoothOutMs, FollowStyle.DEFAULT);
  }

  /** A shot that cuts straight in. */
  public CameraShot(long startMs, long endMs, Kind kind, String target, String targetName) {
    this(startMs, endMs, kind, target, targetName, 0);
  }

  /** A shot filmed by the camera path. */
  public static CameraShot path(long startMs, long endMs) {
    return new CameraShot(startMs, endMs, Kind.PATH, "", "");
  }

  public long lengthMs() {
    return endMs - startMs;
  }

  /** Whether the shot films replay time {@code timeMs}. */
  public boolean covers(long timeMs) {
    return timeMs >= startMs && timeMs < endMs;
  }

  /** Whether this shot films the recorded player rather than a named one. */
  public boolean recordedPlayer() {
    return kind.needsPlayer() && target.isEmpty();
  }

  /** The same shot over another time range. */
  public CameraShot withTiming(long start, long end) {
    return new CameraShot(start, end, kind, target, targetName, smoothOutMs, follow);
  }

  /** The same time range filmed another way. */
  public CameraShot withCamera(Kind newKind, String newTarget, String newName) {
    return new CameraShot(startMs, endMs, newKind, newTarget, newName, smoothOutMs, follow);
  }

  /** The same shot gliding in over {@code ms} (0 for a cut). */
  public CameraShot withSmoothOut(long ms) {
    return new CameraShot(startMs, endMs, kind, target, targetName, ms, follow);
  }

  /** The same shot framed another way (ADR 0028). */
  public CameraShot withFollow(FollowStyle style) {
    return new CameraShot(startMs, endMs, kind, target, targetName, smoothOutMs, style);
  }

  /** How long the glide into the shot lasts: never longer than the shot. */
  public long smoothOutEffectiveMs() {
    return Math.min(smoothOutMs, lengthMs());
  }
}
