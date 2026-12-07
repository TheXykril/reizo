/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.export;

import io.github.thexykril.reizo.core.timeline.SpeedCurve;

/**
 * The frames of an export: a fixed frame rate over a replay time range. Frame {@code i} shows the
 * replay at {@link #timeOfFrame(int)}, computed from the index (never accumulated), so long exports
 * do not drift.
 *
 * <p>With motion blur, each frame is the average of {@code samples} renders spread over the {@code
 * shutter} part of the frame interval (0.5 = a 180° shutter, like film cameras).
 *
 * <p>With a {@link SpeedCurve} (ADR 0029) frames are spread evenly over video time, and each shows
 * the replay time that video time maps to: slow motion shows more frames per replay second.
 */
public record ExportPlan(
    long startMs, long endMs, int fps, int samples, double shutter, SpeedCurve speed) {
  public ExportPlan(long startMs, long endMs, int fps) {
    this(startMs, endMs, fps, 1, 0);
  }

  public ExportPlan(long startMs, long endMs, int fps, int samples, double shutter) {
    this(startMs, endMs, fps, samples, shutter, SpeedCurve.NORMAL);
  }

  public ExportPlan {
    if (samples < 1 || samples > 32) {
      throw new IllegalArgumentException("samples out of range: " + samples);
    }
    if (!(shutter >= 0 && shutter <= 1)) {
      throw new IllegalArgumentException("shutter out of range: " + shutter);
    }
    if (fps < 1 || fps > 240) {
      throw new IllegalArgumentException("fps out of range: " + fps);
    }
    if (startMs < 0 || endMs <= startMs) {
      throw new IllegalArgumentException("bad range " + startMs + ".." + endMs);
    }
    speed = speed == null ? SpeedCurve.NORMAL : speed;
  }

  /** Length of the video this plan makes, in milliseconds. */
  public double videoMs() {
    return speed.isNormal() ? endMs - startMs : speed.videoBetween(startMs, endMs);
  }

  /** Number of frames; the last frame is at or before the end. */
  public int frameCount() {
    return (int) (videoMs() * fps / 1000) + 1;
  }

  /** Replay time of a frame, in milliseconds (fractional). */
  public double timeOfFrame(int frame) {
    return replayAt(frame * 1000.0 / fps);
  }

  /** Replay time at a video time from the plan's start. */
  private double replayAt(double videoMs) {
    if (speed.isNormal()) {
      return startMs + videoMs;
    }
    return Math.min(endMs, speed.replayAfter(startMs, videoMs));
  }

  /** Video time of render {@code i} from the plan's start, in milliseconds. */
  public double videoTimeOfSample(int i) {
    int k = i % samples;
    return (i / samples) * 1000.0 / fps + k * (shutter * 1000.0 / fps) / samples;
  }

  /** Number of renders: {@link #samples()} per frame. */
  public int sampleCount() {
    return frameCount() * samples;
  }

  /** Replay time of render {@code i}: frame {@code i / samples}, opened by the shutter. */
  public double timeOfSample(int i) {
    return replayAt(videoTimeOfSample(i));
  }

  /** Progress after a number of frames, 0..1. */
  public double progress(int framesDone) {
    return Math.min(1.0, (double) framesDone / frameCount());
  }
}
