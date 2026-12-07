/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TransitionJoinTest {
  @Test
  void buildsACrossfadeThenACut() {
    List<String> cmd =
        FfmpegCommand.joinWithTransitions(
            "ffmpeg",
            List.of(Path.of("a.mp4"), Path.of("b.mp4"), Path.of("c.mp4")),
            List.of(2500L, 2000L, 1000L),
            Arrays.asList("fade", null),
            List.of(500L, 0L),
            true,
            FfmpegCommand.Settings.h264(18),
            Path.of("out.mp4"));
    String graph = cmd.get(cmd.indexOf("-filter_complex") + 1);
    assertTrue(graph.contains("xfade=transition=fade:duration=0.500:offset=2.000"), graph);
    assertTrue(graph.contains("acrossfade=d=0.500"), graph);
    assertTrue(graph.contains("[jv0][v2]concat=n=2:v=1:a=0[jv1]"), graph);
    assertTrue(cmd.contains("[jv1]") && cmd.contains("[ja1]"), cmd.toString());
    assertTrue(cmd.contains("libx264"));
  }

  @Test
  void rejectsMismatchedJoins() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FfmpegCommand.joinWithTransitions(
                "ffmpeg",
                List.of(Path.of("a.mp4"), Path.of("b.mp4")),
                List.of(1000L, 1000L),
                List.of(),
                List.of(),
                false,
                FfmpegCommand.Settings.h264(18),
                Path.of("out.mp4")));
  }

  /** Runs the real FFmpeg when it is installed: the joined video keeps the clips' total length. */
  @Test
  void realFfmpegKeepsTheLength(@TempDir Path dir) throws Exception {
    assumeTrue(FfmpegCommand.locate(null, System.getenv("PATH")).isPresent(), "no ffmpeg");
    // Part a runs 0.5 s past its 2 s clip for the crossfade; part b is a 1.5 s clip.
    Path a = make(dir.resolve("a.mp4"), 2.5, "red");
    Path b = make(dir.resolve("b.mp4"), 1.5, "blue");
    Path out = dir.resolve("out.mp4");
    List<String> cmd =
        FfmpegCommand.joinWithTransitions(
            "ffmpeg",
            List.of(a, b),
            List.of(2500L, 1500L),
            Arrays.asList("fade"),
            List.of(500L),
            true,
            FfmpegCommand.Settings.h264(30),
            out);
    assertEquals(0, run(cmd).exit, String.join(" ", cmd));
    Result probe = run(List.of("ffmpeg", "-hide_banner", "-i", out.toString()));
    Matcher m = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+\\.\\d+)").matcher(probe.output);
    assertTrue(m.find(), probe.output);
    double seconds = Double.parseDouble(m.group(3)) + 60 * Integer.parseInt(m.group(2));
    assertEquals(3.5, seconds, 0.1);
    assertTrue(probe.output.contains("Audio:"), probe.output);
  }

  private static Path make(Path p, double seconds, String color) throws Exception {
    List<String> cmd = new ArrayList<>();
    cmd.addAll(List.of("ffmpeg", "-hide_banner", "-loglevel", "error", "-y"));
    cmd.addAll(List.of("-f", "lavfi", "-i", "color=c=" + color + ":s=64x48:r=30:d=" + seconds));
    cmd.addAll(List.of("-f", "lavfi", "-i", "sine=f=440:d=" + seconds));
    cmd.addAll(List.of("-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest"));
    cmd.add(p.toString());
    assertEquals(0, run(cmd).exit);
    return p;
  }

  private record Result(int exit, String output) {}

  private static Result run(List<String> cmd) throws Exception {
    Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
    p.getOutputStream().close();
    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    return new Result(p.waitFor(), out);
  }
}
