/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.camera;

import java.util.ArrayList;
import java.util.List;

/**
 * A camera take (ADR 0030): the camera as someone flew it while the replay played, turned into
 * smooth camera path keyframes. Poses are taken every frame; {@link #keyframes} evens out the
 * hand's jitter with a moving average and keeps one keyframe per {@link #spacingMs}, which the
 * path's smooth curve then joins.
 *
 * <p>Not thread-safe.
 */
public final class CameraTake {
  /** Replay ms between the keyframes a take makes. */
  public long spacingMs = 300;

  /** Replay ms on each side of a sample that the smoothing averages over. */
  public long smoothingMs = 150;

  private final List<CameraKeyframe> samples = new ArrayList<>();

  /** Adds the camera at a replay time. Times that do not move forward are ignored. */
  public void add(CameraKeyframe pose) {
    if (!samples.isEmpty() && pose.timeMs() <= samples.get(samples.size() - 1).timeMs()) {
      return;
    }
    samples.add(pose);
  }

  public boolean isEmpty() {
    return samples.isEmpty();
  }

  /** Replay time of the first and last sample. */
  public long startMs() {
    return samples.isEmpty() ? 0 : samples.get(0).timeMs();
  }

  public long endMs() {
    return samples.isEmpty() ? 0 : samples.get(samples.size() - 1).timeMs();
  }

  /** The take as keyframes: smoothed, one per {@link #spacingMs}, the first and last kept. */
  public List<CameraKeyframe> keyframes() {
    List<CameraKeyframe> out = new ArrayList<>();
    if (samples.isEmpty()) {
      return out;
    }
    long next = startMs();
    for (int i = 0; i < samples.size(); i++) {
      CameraKeyframe s = samples.get(i);
      boolean last = i == samples.size() - 1;
      if (s.timeMs() >= next || last) {
        if (last
            && !out.isEmpty()
            && s.timeMs() - out.get(out.size() - 1).timeMs() < spacingMs / 3) {
          out.remove(out.size() - 1);
        }
        out.add(smoothed(i));
        next = s.timeMs() + spacingMs;
      }
    }
    return out;
  }

  /** Sample i averaged with its neighbours within {@link #smoothingMs}; angles the short way. */
  private CameraKeyframe smoothed(int i) {
    CameraKeyframe c = samples.get(i);
    double x = 0;
    double y = 0;
    double z = 0;
    double yaw = 0;
    double pitch = 0;
    double roll = 0;
    double fov = 0;
    int n = 0;
    for (int j = i; j >= 0 && c.timeMs() - samples.get(j).timeMs() <= smoothingMs; j--) {
      n++;
    }
    int from = i - n + 1;
    int count = 0;
    for (int j = from;
        j < samples.size() && samples.get(j).timeMs() - c.timeMs() <= smoothingMs;
        j++) {
      CameraKeyframe s = samples.get(j);
      x += s.x();
      y += s.y();
      z += s.z();
      yaw += c.yaw() + CameraPath.wrap(s.yaw() - c.yaw());
      pitch += s.pitch();
      roll += c.roll() + CameraPath.wrap(s.roll() - c.roll());
      fov += s.fov();
      count++;
    }
    return new CameraKeyframe(
        c.timeMs(),
        x / count,
        y / count,
        z / count,
        (float) CameraPath.wrap(yaw / count),
        (float) (pitch / count),
        (float) CameraPath.wrap(roll / count),
        (float) (fov / count),
        CameraKeyframe.Curve.SMOOTH,
        CameraKeyframe.Ease.NONE);
  }
}
