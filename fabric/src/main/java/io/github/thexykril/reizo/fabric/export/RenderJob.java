/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.export;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * One export as the render screen shows it (ADR 0027): every clip part, the sound and music passes
 * and the join together, with its progress, timing, file size and a small preview of the last
 * rendered frame. It outlives the export so that the screen can show how it ended.
 *
 * <p>Client (render) thread, except the preview, which the frame read-back may set.
 */
public final class RenderJob {
  /** What the export is doing. */
  public enum Phase {
    PREPARING,
    RENDERING,
    /** FFmpeg finishes the video and the sound is mixed in. */
    FINISHING,
    JOINING,
    MUSIC,
    DONE,
    FAILED,
    CANCELLED;

    public boolean ended() {
      return this == DONE || this == FAILED || this == CANCELLED;
    }
  }

  private static RenderJob current;

  private final Path output;
  private final int fps;
  private final String format;
  private final long startedNanos = System.nanoTime();
  private final List<Path> parts;
  private final long totalFrames;
  private long framesBefore;
  private int part;
  private Phase phase = Phase.PREPARING;
  private String error;
  private long endedNanos;
  private int width;
  private int height;

  // Speed over the last few seconds, for a steady estimate of the time left.
  private final long[] sampleNanos = new long[16];
  private final long[] sampleFrames = new long[16];
  private int samples;
  private long lastSampleNanos;

  private long sizeCheckedNanos;
  private long bytes;

  private volatile Preview preview;
  private long previewNanos;

  /** A small copy of a rendered frame: RGBA bytes, top row first. */
  public record Preview(int width, int height, byte[] rgba, int version) {}

  RenderJob(Path output, int fps, String format, List<Path> parts, long totalFrames) {
    this.output = output;
    this.fps = fps;
    this.format = format;
    this.parts = List.copyOf(parts);
    this.totalFrames = Math.max(1, totalFrames);
  }

  /** The running export, or the last one until the next starts; null before the first. */
  public static RenderJob current() {
    return current;
  }

  static RenderJob begin(Path output, int fps, String format, List<Path> parts, long totalFrames) {
    current = new RenderJob(output, fps, format, parts, totalFrames);
    return current;
  }

  // ---- what the screen shows ----

  public Path output() {
    return output;
  }

  public Phase phase() {
    return phase;
  }

  public String error() {
    return error;
  }

  public int fps() {
    return fps;
  }

  public String format() {
    return format;
  }

  /** The size frames are rendered at, or 0 before the first frame. */
  public int width() {
    return width;
  }

  public int height() {
    return height;
  }

  /** Clip part being rendered, from 0, and how many there are (1 without clips). */
  public int part() {
    return part;
  }

  public int partCount() {
    return Math.max(1, parts.size());
  }

  public long totalFrames() {
    return totalFrames;
  }

  /** Frames rendered so far, over every part. */
  public long framesDone() {
    if (phase == Phase.DONE) {
      return totalFrames;
    }
    ExportSession s = ExportSession.current();
    long now = s == null ? 0 : s.framesCaptured();
    return Math.min(totalFrames, framesBefore + now);
  }

  /** 0..1 over the whole export; the passes after the frames take the last little part. */
  public double progress() {
    return switch (phase) {
      case DONE -> 1;
      case PREPARING, RENDERING -> 0.97 * framesDone() / totalFrames;
      case FINISHING -> framesDone() >= totalFrames ? 0.98 : 0.97 * framesDone() / totalFrames;
      case JOINING, MUSIC -> 0.99;
      default -> Math.min(1, 0.97 * framesDone() / totalFrames);
    };
  }

  public long elapsedMs() {
    long end = phase.ended() ? endedNanos : System.nanoTime();
    return (end - startedNanos) / 1_000_000L;
  }

  /** Rendered frames per second of real time lately, or 0 while unknown. */
  public double framesPerSecond() {
    sample();
    if (samples < 2) {
      return 0;
    }
    int newest = (samples - 1) % sampleNanos.length;
    int oldest = samples > sampleNanos.length ? samples % sampleNanos.length : 0;
    long dt = sampleNanos[newest] - sampleNanos[oldest];
    long df = sampleFrames[newest] - sampleFrames[oldest];
    return dt <= 0 ? 0 : df * 1e9 / dt;
  }

  /** Estimated time left in ms, or -1 while unknown. */
  public long remainingMs() {
    if (phase.ended()) {
      return 0;
    }
    double speed = framesPerSecond();
    if (speed <= 0.01) {
      return -1;
    }
    long left = totalFrames - framesDone();
    // The passes after the frames: about a second of FFmpeg work per minute of video.
    long after = Math.round(totalFrames / (double) fps / 60 * 1000);
    return Math.round(left / speed * 1000) + after;
  }

  /** Bytes written so far (finished parts and the file being written); checked twice a second. */
  public long bytesWritten() {
    long now = System.nanoTime();
    if (now - sizeCheckedNanos < 500_000_000L && bytes > 0) {
      return bytes;
    }
    sizeCheckedNanos = now;
    long total = 0;
    if (phase == Phase.DONE || parts.isEmpty()) {
      total += size(output);
      ExportSession s = ExportSession.current();
      if (phase != Phase.DONE && s != null) {
        Path video = s.videoFile();
        if (!video.equals(output)) {
          total += size(video);
        }
      }
    } else {
      for (Path p : parts) {
        total += size(p);
      }
      ExportSession s = ExportSession.current();
      if (s != null && !parts.contains(s.videoFile())) {
        total += size(s.videoFile());
      }
      if (phase == Phase.JOINING || phase == Phase.MUSIC) {
        total = Math.max(total, size(output));
      }
    }
    bytes = total;
    return bytes;
  }

  public Preview preview() {
    return preview;
  }

  // ---- updates from the export ----

  void partStarted(int index, long framesInPartsBefore) {
    part = index;
    framesBefore = framesInPartsBefore;
    if (phase == Phase.PREPARING || phase == Phase.FINISHING) {
      phase = index == 0 ? Phase.PREPARING : Phase.RENDERING;
    }
  }

  void rendering(int width, int height) {
    this.width = width;
    this.height = height;
    if (!phase.ended()) {
      phase = Phase.RENDERING;
    }
  }

  void phase(Phase next) {
    if (!phase.ended()) {
      phase = next;
    }
  }

  void end(Phase result, String message) {
    if (phase.ended()) {
      return;
    }
    phase = result;
    error = message;
    endedNanos = System.nanoTime();
    sizeCheckedNanos = 0;
    bytes = 0;
  }

  /**
   * Offers a rendered frame (ABGR ints, as read back) for the preview; keeps a small copy about four
   * times a second.
   */
  void offerFrame(int[] abgr, int w, int h) {
    long now = System.nanoTime();
    if (preview != null && now - previewNanos < 250_000_000L) {
      return;
    }
    previewNanos = now;
    int max = 480;
    int pw = w >= h ? Math.min(max, w) : Math.max(1, Math.round(Math.min(max, h) * (float) w / h));
    int ph = Math.max(1, Math.round(pw * (float) h / w));
    byte[] out = new byte[pw * ph * 4];
    for (int y = 0, o = 0; y < ph; y++) {
      int sy = Math.min(h - 1, (int) ((y + 0.5) * h / ph));
      int row = sy * w;
      for (int x = 0; x < pw; x++) {
        int p = abgr[row + Math.min(w - 1, (int) ((x + 0.5) * w / pw))];
        out[o++] = (byte) p;
        out[o++] = (byte) (p >>> 8);
        out[o++] = (byte) (p >>> 16);
        out[o++] = (byte) 0xFF;
      }
    }
    Preview old = preview;
    preview = new Preview(pw, ph, out, old == null ? 1 : old.version() + 1);
  }

  private void sample() {
    long now = System.nanoTime();
    if (phase != Phase.RENDERING || now - lastSampleNanos < 250_000_000L) {
      return;
    }
    lastSampleNanos = now;
    int i = samples % sampleNanos.length;
    sampleNanos[i] = now;
    sampleFrames[i] = framesDone();
    samples++;
  }

  private static long size(Path p) {
    try {
      return Files.exists(p) ? Files.size(p) : 0;
    } catch (IOException e) {
      return 0;
    }
  }

  /** The parts' file names, for tests. */
  List<Path> parts() {
    return new ArrayList<>(parts);
  }
}
