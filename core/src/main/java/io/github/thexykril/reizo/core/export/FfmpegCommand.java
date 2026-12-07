/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.export;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Builds the FFmpeg command that turns raw RGBA frames on stdin into a video file, and finds the
 * FFmpeg executable. FFmpeg is not bundled: the user's own installation is used (system PATH or a
 * configured path), which keeps licensing simple and allows hardware encoders.
 */
public final class FfmpegCommand {
  private FfmpegCommand() {}

  /** Encoder settings. */
  public record Settings(
      String codec, int crf, String preset, int outWidth, int outHeight, String pixelFormat) {
    public static Settings h264(int crf) {
      return new Settings("libx264", crf, "medium", 0, 0, "yuv420p");
    }
  }

  /**
   * The command line. Input frames are {@code inWidth x inHeight} RGBA at {@code fps}; when the
   * settings give an output size, frames are scaled (Lanczos) to it.
   */
  public static List<String> build(
      String ffmpeg, int inWidth, int inHeight, int fps, Settings s, Path output) {
    if (inWidth <= 0 || inHeight <= 0) {
      throw new IllegalArgumentException("bad frame size " + inWidth + "x" + inHeight);
    }
    List<String> cmd = new ArrayList<>();
    String codec = s.codec();
    boolean vaapi = codec.endsWith("_vaapi");
    cmd.add(ffmpeg);
    cmd.addAll(List.of("-hide_banner", "-loglevel", "error", "-y"));
    if (vaapi) {
      // The usual first render node; frames are uploaded to it after scaling.
      cmd.addAll(List.of("-vaapi_device", "/dev/dri/renderD128"));
    }
    cmd.addAll(List.of("-f", "rawvideo", "-pix_fmt", "rgba"));
    cmd.addAll(List.of("-s", inWidth + "x" + inHeight, "-r", Integer.toString(fps)));
    cmd.addAll(List.of("-i", "-"));
    // Most encoders need even dimensions for 4:2:0.
    int w = s.outWidth() > 0 ? s.outWidth() : inWidth;
    int h = s.outHeight() > 0 ? s.outHeight() : inHeight;
    w -= w % 2;
    h -= h % 2;
    List<String> filters = new ArrayList<>();
    if (w != inWidth || h != inHeight) {
      filters.add("scale=" + w + ":" + h + ":flags=lanczos");
    }
    if (vaapi) {
      filters.add("format=nv12");
      filters.add("hwupload");
    }
    if (!filters.isEmpty()) {
      cmd.addAll(List.of("-vf", String.join(",", filters)));
    }
    cmd.addAll(encoderArgs(s));
    if (output.getFileName().toString().endsWith(".mp4")) {
      cmd.addAll(List.of("-movflags", "+faststart"));
    }
    cmd.add(output.toString());
    return cmd;
  }

  /** The arguments that pick and tune the video encoder: {@code -c:v} onwards. */
  static List<String> encoderArgs(Settings s) {
    List<String> cmd = new ArrayList<>();
    String codec = s.codec();
    boolean vaapi = codec.endsWith("_vaapi");
    cmd.addAll(List.of("-c:v", codec));
    String q = Integer.toString(s.crf());
    if (codec.startsWith("libx26")) {
      cmd.addAll(List.of("-preset", s.preset(), "-crf", q));
    } else if (codec.equals("libvpx-vp9")) {
      // Constant quality needs a zero bitrate target; row-mt and deadline keep it usable.
      cmd.addAll(List.of("-crf", q, "-b:v", "0", "-row-mt", "1", "-deadline", "good"));
    } else if (codec.equals("libsvtav1")) {
      cmd.addAll(List.of("-crf", q, "-preset", "8"));
    } else if (codec.endsWith("_nvenc")) {
      cmd.addAll(List.of("-preset", "p5", "-rc", "vbr", "-cq", q, "-b:v", "0"));
    } else if (vaapi) {
      cmd.addAll(List.of("-rc_mode", "CQP", "-qp", q));
    } else if (codec.endsWith("_qsv")) {
      cmd.addAll(List.of("-global_quality", q));
    }
    if (!vaapi) {
      // VAAPI frames are already in GPU memory as nv12; QSV wants nv12 too.
      cmd.addAll(List.of("-pix_fmt", codec.endsWith("_qsv") ? "nv12" : s.pixelFormat()));
    }
    return cmd;
  }

  /**
   * The command that joins clip exports into one video, re-encoding it, with a transition at each
   * join (ADR 0022). {@code blends.get(j)} is FFmpeg's xfade name for the join before part {@code j
   * + 1}, or null for a cut; {@code blendMs.get(j)} its length. A part followed by a blend must run
   * that much past its clip, so the video keeps the clips' total length.
   *
   * @param lengthsMs each part's length as rendered
   * @param audio whether every part has a sound track to join too
   */
  public static List<String> joinWithTransitions(
      String ffmpeg,
      List<Path> parts,
      List<Long> lengthsMs,
      List<String> blends,
      List<Long> blendMs,
      boolean audio,
      Settings s,
      Path output) {
    int n = parts.size();
    if (n < 2 || lengthsMs.size() != n || blends.size() != n - 1 || blendMs.size() != n - 1) {
      throw new IllegalArgumentException("parts and joins do not match");
    }
    List<String> cmd = new ArrayList<>();
    cmd.add(ffmpeg);
    cmd.addAll(List.of("-hide_banner", "-loglevel", "error", "-y"));
    boolean vaapi = s.codec().endsWith("_vaapi");
    if (vaapi) {
      cmd.addAll(List.of("-vaapi_device", "/dev/dri/renderD128"));
    }
    for (Path p : parts) {
      cmd.addAll(List.of("-i", p.toString()));
    }
    StringBuilder graph = new StringBuilder();
    // Reset timestamps so that xfade offsets count from each part's start.
    for (int i = 0; i < n; i++) {
      graph
          .append('[')
          .append(i)
          .append(":v]settb=AVTB,setpts=PTS-STARTPTS[v")
          .append(i)
          .append("];");
      if (audio) {
        graph.append('[').append(i).append(":a]asetpts=PTS-STARTPTS[a").append(i).append("];");
      }
    }
    String v = "v0";
    String a = "a0";
    long total = lengthsMs.get(0);
    for (int j = 0; j < n - 1; j++) {
      String next = "v" + (j + 1);
      String nextA = "a" + (j + 1);
      String outV = "jv" + j;
      String outA = "ja" + j;
      String blend = blends.get(j);
      long d = blend == null ? 0 : Math.max(1, Math.min(blendMs.get(j), total));
      if (blend == null) {
        graph
            .append('[')
            .append(v)
            .append("][")
            .append(next)
            .append("]concat=n=2:v=1:a=0[")
            .append(outV)
            .append("];");
        if (audio) {
          graph
              .append('[')
              .append(a)
              .append("][")
              .append(nextA)
              .append("]concat=n=2:v=0:a=1[")
              .append(outA)
              .append("];");
        }
      } else {
        graph
            .append('[')
            .append(v)
            .append("][")
            .append(next)
            .append("]xfade=transition=")
            .append(blend)
            .append(":duration=")
            .append(seconds(d))
            .append(":offset=")
            .append(seconds(total - d))
            .append('[')
            .append(outV)
            .append("];");
        if (audio) {
          graph
              .append('[')
              .append(a)
              .append("][")
              .append(nextA)
              .append("]acrossfade=d=")
              .append(seconds(d))
              .append('[')
              .append(outA)
              .append("];");
        }
      }
      total += lengthsMs.get(j + 1) - d;
      v = outV;
      a = outA;
    }
    String finalV = v;
    if (vaapi) {
      graph.append('[').append(v).append("]format=nv12,hwupload[vout];");
      finalV = "vout";
    }
    graph.setLength(graph.length() - 1);
    cmd.addAll(List.of("-filter_complex", graph.toString(), "-map", "[" + finalV + "]"));
    if (audio) {
      cmd.addAll(List.of("-map", "[" + a + "]"));
      boolean webm = output.getFileName().toString().endsWith(".webm");
      cmd.addAll(
          webm
              ? List.of("-c:a", "libopus", "-b:a", "160k")
              : List.of("-c:a", "aac", "-b:a", "192k"));
    }
    cmd.addAll(encoderArgs(s));
    if (output.getFileName().toString().endsWith(".mp4")) {
      cmd.addAll(List.of("-movflags", "+faststart"));
    }
    cmd.add(output.toString());
    return cmd;
  }

  private static String seconds(long ms) {
    return String.format(java.util.Locale.ROOT, "%.3f", ms / 1000.0);
  }

  /**
   * The command that adds a sound track to an encoded video without re-encoding the picture: AAC
   * for MP4 and MKV, Opus for WebM.
   */
  public static List<String> muxAudio(String ffmpeg, Path video, Path wav, Path output) {
    String name = output.getFileName().toString();
    boolean webm = name.endsWith(".webm");
    List<String> cmd = new ArrayList<>();
    cmd.add(ffmpeg);
    cmd.addAll(List.of("-hide_banner", "-loglevel", "error", "-y"));
    cmd.addAll(List.of("-i", video.toString(), "-i", wav.toString()));
    cmd.addAll(List.of("-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy"));
    cmd.addAll(
        webm ? List.of("-c:a", "libopus", "-b:a", "160k") : List.of("-c:a", "aac", "-b:a", "192k"));
    cmd.add("-shortest");
    if (name.endsWith(".mp4")) {
      cmd.addAll(List.of("-movflags", "+faststart"));
    }
    cmd.add(output.toString());
    return cmd;
  }

  /**
   * The command that decodes the sound of any file FFmpeg reads to raw 48 kHz stereo 32-bit floats
   * (little-endian) on its standard output.
   */
  public static List<String> decodeAudio(String ffmpeg, Path input) {
    return List.of(
        ffmpeg,
        "-hide_banner",
        "-loglevel",
        "error",
        "-i",
        input.toString(),
        "-vn",
        "-f",
        "f32le",
        "-ac",
        "2",
        "-ar",
        "48000",
        "-");
  }

  /** Prints a file's tags (title, artist, ...) in FFmpeg's metadata format. */
  public static List<String> readTags(String ffmpeg, Path input) {
    return List.of(
        ffmpeg,
        "-hide_banner",
        "-loglevel",
        "error",
        "-i",
        input.toString(),
        "-f",
        "ffmetadata",
        "-");
  }

  /**
   * Writes a file's first picture (an audio file's embedded cover) as one PNG, at most 512 pixels
   * on its longer side. Fails when the file has none.
   */
  public static List<String> readCover(String ffmpeg, Path input) {
    return List.of(
        ffmpeg,
        "-hide_banner",
        "-loglevel",
        "error",
        "-i",
        input.toString(),
        "-map",
        "0:v:0",
        "-frames:v",
        "1",
        "-vf",
        "scale=w='min(iw,512)':h='min(ih,512)':force_original_aspect_ratio=decrease",
        "-c:v",
        "png",
        "-f",
        "image2pipe",
        "-");
  }

  /**
   * The command that replaces a video's sound with a WAV file, copying the picture. Like {@link
   * #muxAudio} but from a finished video that may already have sound.
   */
  public static List<String> replaceAudio(String ffmpeg, Path video, Path wav, Path output) {
    return muxAudio(ffmpeg, video, wav, output);
  }

  /**
   * Finds FFmpeg: the configured path if it is an executable file, else {@code ffmpeg} on the PATH.
   * Empty when neither exists.
   */
  public static Optional<String> locate(String configured, String pathEnv) {
    if (configured != null && !configured.isBlank()) {
      Path p = Path.of(configured.strip());
      return Files.isRegularFile(p) && Files.isExecutable(p)
          ? Optional.of(p.toString())
          : Optional.empty();
    }
    if (pathEnv == null) {
      return Optional.empty();
    }
    boolean windows = File.separatorChar == '\\';
    for (String dir : pathEnv.split(File.pathSeparator)) {
      if (dir.isBlank()) {
        continue;
      }
      Path candidate = Path.of(dir, windows ? "ffmpeg.exe" : "ffmpeg");
      if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
        return Optional.of(candidate.toString());
      }
    }
    return Optional.empty();
  }
}
