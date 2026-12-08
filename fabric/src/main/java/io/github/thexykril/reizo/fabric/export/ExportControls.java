/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.export;

import io.github.thexykril.reizo.core.audio.MusicItem;
import io.github.thexykril.reizo.core.export.ExportFormat;
import io.github.thexykril.reizo.core.export.ExportPlan;
import io.github.thexykril.reizo.core.export.UploadPreset;
import io.github.thexykril.reizo.core.export.FfmpegCommand;
import io.github.thexykril.reizo.core.project.Project;
import io.github.thexykril.reizo.fabric.RecorderClient;
import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import io.github.thexykril.reizo.fabric.playback.ReplayServer;
import io.github.thexykril.reizo.core.timeline.Sequence;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** Starts an export of the running replay with its project's settings, and reports the result. */
public final class ExportControls {
  private static final DateTimeFormatter FILE_DATE =
      DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT);

  private ExportControls() {}

  /** The part of the picture the window shows during the export (see ExportSession). */
  public static float[] visibleFraction() {
    return ExportSession.visibleFraction();
  }

  /** Opens the exports folder in the system's file manager. */
  public static void openFolder() {
    try {
      Files.createDirectories(exportsDir());
      Util.getPlatform().openPath(exportsDir());
    } catch (IOException | RuntimeException e) {
      // Nothing to open: the folder can't be made or there is no file manager.
    }
  }

  /** Exports folder, next to the recordings folder. */
  public static Path exportsDir() {
    return RecorderClient.get().storage().root().resolveSibling("exports");
  }

  /**
   * Exports the running replay: the project's in/out range (or all of it), its frame rate, size and
   * quality. Returns false (with a toast) when it cannot start.
   */
  public static boolean exportCurrent(Minecraft mc, Consumer<ExportSession> onEnd) {
    net.minecraft.client.gui.screens.Screen back =
        mc.screen != null && mc.screen.getClass().getName().startsWith("io.github.thexykril.reizo.")
            ? mc.screen
            : null;
    return exportCurrent(mc, onEnd, back);
  }

  /**
   * Exports the running replay and shows the render screen until it ends; its buttons then go back
   * to {@code back} (the editor, or the game when null).
   */
  public static boolean exportCurrent(
      Minecraft mc, Consumer<ExportSession> onEnd, net.minecraft.client.gui.screens.Screen back) {
    ReplayServer server = ReplayPlayback.current();
    Project project = ReplayEditor.project();
    if (server == null || project == null || mc.level == null) {
      return false;
    }
    Optional<String> ffmpeg =
        FfmpegCommand.locate(RecorderClient.get().config().ffmpegPath, System.getenv("PATH"));
    if (ffmpeg.isEmpty()) {
      RecorderClient.toast("reizo.export.no_ffmpeg", null);
      return false;
    }
    long duration = server.script().durationMs();
    long in = project.inMs >= 0 ? Math.min(project.inMs, duration) : 0;
    long out = project.outMs >= 0 ? Math.min(project.outMs, duration) : duration;
    if (out <= in) {
      in = 0;
      out = duration;
    }
    Project.Render r = project.render;
    ExportFormat format = ExportFormat.forEncoder(r.codec);
    String name =
        format.fileName(
            r.output != null && !r.output.isBlank()
                ? r.output.strip()
                : safe(project.name) + "_" + LocalDateTime.now().format(FILE_DATE));
    Path output = exportsDir().resolve(name);
    cancelled = false;
    partsProgress = 0;
    partCount = 1;
    FfmpegCommand.Settings settings =
        new FfmpegCommand.Settings(format.encoder(), r.crf, "medium", r.width, r.height, "yuv420p");
    Sequence clips = ReplayEditor.sequence();
    int fps = r.fps;
    if (clips.size() > 1) {
      // One frame-exact export per clip, joined without re-encoding (ADR 0016).
      List<Path> parts = new ArrayList<>();
      long frames = 0;
      for (int i = 0; i < clips.size(); i++) {
        parts.add(output.resolveSibling(output.getFileName() + ".part" + i + "." + format.extension()));
        frames +=
            new ExportPlan(
                    partStart(clips, i), partEnd(clips, i, duration), fps, 1, 0, clips.clip(i).speed())
                .frameCount();
      }
      RenderJob.begin(output, fps, format.label(), parts, frames);
      partFramesBefore = 0;
      showScreen(mc, back);
      exportPart(mc, clips, 0, parts, output, settings, ffmpeg.get(), r, onEnd);
      return true;
    }
    if (clips.size() == 1) {
      in = clips.clip(0).inMs();
      out = Math.min(clips.clip(0).outMs(), duration);
    }
    // The replay can't be sought before its first packet (the world starts there).
    in = Math.max(in, server.script().startMs());
    out = Math.max(out, in);
    List<MusicItem> music = ReplayEditor.music();
    long videoMs = Math.round(partSpeedOf(clips).videoBetween(in, out));
    // Video time: the clip's when there is one, else the replay's own (no clips = no mapping).
    partVideoStart =
        clips.size() == 1 ? Math.round(clips.clip(0).speed().videoBetween(clips.clip(0).inMs(), in)) : in;
    partIn = in;
    partSpeed =
        clips.size() == 1
            ? clips.clip(0).speed()
            : io.github.thexykril.reizo.core.timeline.SpeedCurve.NORMAL;
    RenderJob job =
        RenderJob.begin(
            output,
            fps,
            format.label(),
            List.of(),
            new ExportPlan(in, out, fps, 1, 0, partSpeed).frameCount());
    job.partStarted(0, 0);
    showScreen(mc, back);
    ExportSession.start(
        mc,
        new ExportPlan(
            in,
            out,
            r.fps,
            Math.max(1, Math.min(16, r.motionBlur)),
            UploadPreset.shutter(r.shutterAngle),
            partSpeed),
        output,
        settings,
        ffmpeg.get(),
        r.audio,
        Math.max(0, Math.min(100, r.soundVolume)) / 100f,
        Math.max(0, Math.min(100, r.musicVolume)) / 100f,
        session -> {
          if (session.state() == ExportSession.State.DONE && !music.isEmpty()) {
            job.phase(RenderJob.Phase.MUSIC);
            addMusicThenFinish(mc, ffmpeg.get(), output, music, videoMs, session, onEnd);
            return;
          }
          dismissProgress();
          finishJob(session.state(), session.error());
          switch (session.state()) {
            case DONE ->
                RecorderClient.toast(
                    "reizo.export.done",
                    Component.literal(session.output().getFileName().toString()));
            case CANCELLED -> RecorderClient.toast("reizo.export.cancelled", null);
            default ->
                RecorderClient.toast(
                    "reizo.export.failed", Component.literal(String.valueOf(session.error())));
          }
          if (onEnd != null) {
            onEnd.accept(session);
          }
        });
    return true;
  }

  /** Frames of the clip parts before the one rendering now. */
  private static long partFramesBefore;

  /** Where clip part {@code index} starts: its in point, but not before the replay's first packet. */
  private static long partStart(Sequence clips, int index) {
    ReplayServer server = ReplayPlayback.current();
    long first = server == null ? 0 : server.script().startMs();
    return Math.max(clips.clip(index).inMs(), first);
  }

  /** Where clip part {@code index} ends: its out point, or later when a blend follows it. */
  private static long partEnd(Sequence clips, int index, long duration) {
    Sequence.Clip clip = clips.clip(index);
    var next = clips.transitionInto(index + 1);
    long end = Math.min(clip.outMs(), duration);
    if (next.kind().isBlend()) {
      // The blend lasts its length of video: at the clip's end speed that is more or less replay.
      long replayMs = Math.round(next.durationMs() * clip.speed().speedAt(clip.outMs()));
      end = Math.min(duration, clip.outMs() + replayMs);
    }
    return Math.max(end, partStart(clips, index));
  }

  /** The render screen, in place of the editor, until the export ends. */
  private static void showScreen(Minecraft mc, net.minecraft.client.gui.screens.Screen back) {
    net.minecraft.client.gui.screens.Screen screen = RenderScreens.create(back);
    if (screen == null) {
      // No render screen (OneConfig's UI is missing): the window shows the export as before.
      mc.setScreen(null);
      startedToast(RenderJob.current().output());
      return;
    }
    ExportSession.progressScreen(screen);
    mc.setScreen(screen);
    io.github.thexykril.reizo.fabric.playback.ReplayPlayback.rememberScreen(screen);
  }

  /** The export as a whole has ended: the render screen shows how. */
  private static void finishJob(ExportSession.State state, String error) {
    RenderJob job = RenderJob.current();
    if (job != null) {
      job.end(
          switch (state) {
            case DONE -> RenderJob.Phase.DONE;
            case CANCELLED -> RenderJob.Phase.CANCELLED;
            default -> RenderJob.Phase.FAILED;
          },
          error);
    }
    ExportSession.progressScreen(null);
  }

  private static void finishJob(String error) {
    finishJob(error == null ? ExportSession.State.DONE : ExportSession.State.FAILED, error);
  }

  /** Cancels the running export, whichever pass it is in. */
  public static void cancel() {
    ExportSession s = ExportSession.current();
    cancelled = true;
    if (s != null) {
      s.cancel();
    } else {
      RenderJob job = RenderJob.current();
      if (job != null && !job.phase().ended()) {
        // FFmpeg's join or music pass runs on: its result is thrown away.
        job.end(RenderJob.Phase.CANCELLED, null);
        ExportSession.progressScreen(null);
      }
    }
  }

  /** Set when the user cancels during a pass after the frames. */
  private static volatile boolean cancelled;

  /** Overall progress of a clip export: parts done plus the running part's share. */
  private static double partsProgress;

  private static int partCount = 1;

  private static double progress() {
    ExportSession s = ExportSession.current();
    double part = s == null ? 1 : s.progress();
    return Math.min(1, (partsProgress + part) / partCount);
  }

  private static void exportPart(
      Minecraft mc,
      Sequence clips,
      int index,
      List<Path> parts,
      Path output,
      FfmpegCommand.Settings settings,
      String ffmpeg,
      Project.Render r,
      Consumer<ExportSession> onEnd) {
    partsProgress = index;
    partCount = clips.size();
    Sequence.Clip clip = clips.clip(index);
    long duration = ReplayPlayback.current() == null ? clip.outMs() : ReplayPlayback.current().script().durationMs();
    if (index == 0) {
      partLengths.clear();
    }
    // A part followed by a blend runs on for the blend's length (ADR 0022), as far as the replay goes.
    long end = partEnd(clips, index, duration);
    RenderJob job = RenderJob.current();
    if (index == 0) {
      partFramesBefore = 0;
      cancelled = false;
    }
    if (job != null) {
      job.partStarted(index, partFramesBefore);
    }
    long start = partStart(clips, index);
    partFramesBefore += new ExportPlan(start, end, r.fps, 1, 0, clip.speed()).frameCount();
    partLengths.add(Math.round(clip.speed().videoBetween(start, end)));
    partVideoStart = clips.startOf(index) + Math.round(clip.speed().videoBetween(clip.inMs(), start));
    partIn = start;
    partSpeed = clip.speed();
    ExportSession.start(
        mc,
        new ExportPlan(
            start,
            end,
            r.fps,
            Math.max(1, Math.min(16, r.motionBlur)),
            UploadPreset.shutter(r.shutterAngle),
            clip.speed()),
        parts.get(index),
        settings,
        ffmpeg,
        r.audio,
        Math.max(0, Math.min(100, r.soundVolume)) / 100f,
        Math.max(0, Math.min(100, r.musicVolume)) / 100f,
        session -> {
          if (session.state() == ExportSession.State.DONE && index + 1 < clips.size()) {
            exportPart(mc, clips, index + 1, parts, output, settings, ffmpeg, r, onEnd);
            return;
          }
          if (session.state() != ExportSession.State.DONE) {
            dismissProgress();
            finishJob(session.state(), session.error());
            deleteAll(parts);
            if (session.state() == ExportSession.State.CANCELLED) {
              RecorderClient.toast("reizo.export.cancelled", null);
            } else {
              RecorderClient.toast(
                  "reizo.export.failed", Component.literal(String.valueOf(session.error())));
            }
            if (onEnd != null) {
              onEnd.accept(session);
            }
            return;
          }
          partsProgress = partCount;
          if (job != null) {
            job.phase(RenderJob.Phase.JOINING);
          }
          List<MusicItem> music = ReplayEditor.music();
          long videoMs = clipsLength(clips);
          Thread joiner =
              new Thread(
                  () -> {
                    String error = join(ffmpeg, clips, List.copyOf(partLengths), parts, output, settings);
                    deleteAll(parts);
                    if (error == null && !music.isEmpty() && !cancelled) {
                      if (job != null) {
                        mc.execute(() -> job.phase(RenderJob.Phase.MUSIC));
                      }
                      error = MusicPass.apply(ffmpeg, output, music, videoMs);
                    }
                    String result = error;
                    mc.execute(
                        () -> {
                          dismissProgress();
                          if (cancelled) {
                            deleteQuietly(output);
                            RecorderClient.toast("reizo.export.cancelled", null);
                            if (onEnd != null) {
                              onEnd.accept(session);
                            }
                            return;
                          }
                          finishJob(result);
                          if (result == null) {
                            RecorderClient.toast(
                                "reizo.export.done",
                                Component.literal(output.getFileName().toString()));
                          } else {
                            RecorderClient.toast("reizo.export.failed", Component.literal(result));
                          }
                          if (onEnd != null) {
                            onEnd.accept(session);
                          }
                        });
                  },
                  "Reizo export join");
          joiner.setDaemon(true);
          joiner.start();
        });
  }

  /** Adds the imported music off the game thread, then reports the export's end. */
  private static void addMusicThenFinish(
      Minecraft mc,
      String ffmpeg,
      Path output,
      List<MusicItem> music,
      long videoMs,
      ExportSession session,
      Consumer<ExportSession> onEnd) {
    Thread t =
        new Thread(
            () -> {
              String error = MusicPass.apply(ffmpeg, output, music, videoMs);
              mc.execute(
                  () -> {
                    dismissProgress();
                    if (cancelled) {
                      deleteQuietly(output);
                      RecorderClient.toast("reizo.export.cancelled", null);
                      if (onEnd != null) {
                        onEnd.accept(session);
                      }
                      return;
                    }
                    finishJob(error);
                    if (error == null) {
                      RecorderClient.toast(
                          "reizo.export.done", Component.literal(output.getFileName().toString()));
                    } else {
                      RecorderClient.toast("reizo.export.failed", Component.literal(error));
                    }
                    if (onEnd != null) {
                      onEnd.accept(session);
                    }
                  });
            },
            "Reizo export music");
    t.setDaemon(true);
    t.start();
  }

  /** The joined video's length: the clips' lengths added up. */
  /** The speed of a one-clip export; normal without clips. */
  private static io.github.thexykril.reizo.core.timeline.SpeedCurve partSpeedOf(Sequence clips) {
    return clips.size() == 1
        ? clips.clip(0).speed()
        : io.github.thexykril.reizo.core.timeline.SpeedCurve.NORMAL;
  }

  private static long clipsLength(Sequence clips) {
    long duration =
        ReplayPlayback.current() == null ? Long.MAX_VALUE : ReplayPlayback.current().script().durationMs();
    long total = 0;
    for (int i = 0; i < clips.size(); i++) {
      Sequence.Clip c = clips.clip(i);
      long end = Math.min(c.outMs(), duration);
      total += end <= c.inMs() ? 0 : Math.round(c.speed().videoBetween(c.inMs(), end));
    }
    return total;
  }

  /** Rendered length of each clip part of the running export, in ms. */
  private static final List<Long> partLengths = new ArrayList<>();

  /** Video time where the running export part starts, and its replay start. */
  private static long partVideoStart;

  private static long partIn;

  /** Speed of the running export part (ADR 0029). */
  private static io.github.thexykril.reizo.core.timeline.SpeedCurve partSpeed =
      io.github.thexykril.reizo.core.timeline.SpeedCurve.NORMAL;

  /**
   * The video time of the frame an export is rendering, or -1 when nothing exports. A part may run
   * past its clip for a blend; its video time runs on with it.
   */
  public static long videoTimeNow() {
    ReplayServer server = ReplayPlayback.current();
    if (!ExportSession.isExporting() || server == null) {
      return -1;
    }
    if (!partSpeed.holds().isEmpty()) {
      // A freeze frame (ADR 0039) stops replay time while video time runs on: count renders.
      double v = ExportSession.videoMsOfRender();
      if (v >= 0) {
        return partVideoStart + Math.round(v);
      }
    }
    return partVideoStart
        + Math.max(0, Math.round(partSpeed.videoBetween(partIn, server.replayTimeMs())));
  }

  /** How fast the world runs in the frame an export is rendering (ADR 0042); 1 when not exporting. */
  public static double speedNow() {
    ReplayServer server = ReplayPlayback.current();
    if (!ExportSession.isExporting() || server == null || partSpeed.isNormal()) {
      return 1;
    }
    return partSpeed.speedAt(server.replayTimeMs());
  }

  /**
   * The freeze frame an export is rendering (ADR 0039) and how far into it, or null. Null when
   * nothing exports.
   */
  public static io.github.thexykril.reizo.core.timeline.SpeedCurve.HoldAt holdNow() {
    if (!ExportSession.isExporting() || partSpeed.holds().isEmpty()) {
      return null;
    }
    double v = ExportSession.videoMsOfRender();
    return v < 0 ? null : partSpeed.holdAt(partIn, v);
  }

  /**
   * Joins clip parts: copying the streams when every join is a cut or a dip (the game drew those),
   * else re-encoding with FFmpeg's blends (ADR 0022). Null on success.
   */
  static String join(
      String ffmpeg,
      Sequence clips,
      List<Long> lengths,
      List<Path> parts,
      Path output,
      FfmpegCommand.Settings settings) {
    List<String> blends = new ArrayList<>();
    List<Long> blendMs = new ArrayList<>();
    boolean any = false;
    for (int i = 1; i < parts.size(); i++) {
      var t = clips.transitionInto(i);
      String name = t.kind().isBlend() ? t.kind().xfade() : null;
      // A blend needs the part before it to run on; at the replay's end it can't.
      long room = lengths.get(i - 1) - clips.clip(i - 1).videoMs();
      if (name != null && room < 50) {
        name = null;
      }
      blends.add(name);
      blendMs.add(name == null ? 0L : Math.min(t.durationMs(), room));
      any |= name != null;
    }
    if (!any || lengths.size() != parts.size()) {
      return join(ffmpeg, parts, output);
    }
    boolean audio = true;
    for (Path p : parts) {
      audio &= hasAudio(ffmpeg, p);
    }
    List<String> cmd =
        FfmpegCommand.joinWithTransitions(
            ffmpeg, parts, lengths, blends, blendMs, audio, settings, output);
    try {
      Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
      p.getOutputStream().close();
      String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      int code = p.waitFor();
      return code == 0 ? null : "FFmpeg could not join the clips: " + out.strip();
    } catch (IOException e) {
      return "could not join the clips: " + e.getMessage();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return "interrupted";
    }
  }

  /** Whether FFmpeg finds a sound track in a file. */
  private static boolean hasAudio(String ffmpeg, Path file) {
    try {
      Process p =
          new ProcessBuilder(ffmpeg, "-hide_banner", "-i", file.toString())
              .redirectErrorStream(true)
              .start();
      p.getOutputStream().close();
      String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      p.waitFor();
      return out.contains("Audio:");
    } catch (IOException e) {
      return false;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  /** Joins the parts with FFmpeg's concat demuxer, copying the streams. Null on success. */
  static String join(String ffmpeg, List<Path> parts, Path output) {
    Path list = output.resolveSibling(output.getFileName() + ".parts.txt");
    try {
      StringBuilder sb = new StringBuilder();
      for (Path p : parts) {
        sb.append("file '")
            .append(p.toAbsolutePath().toString().replace("'", "'\\''"))
            .append("'\n");
      }
      Files.writeString(list, sb.toString());
      Process p =
          new ProcessBuilder(
                  ffmpeg, "-y", "-hide_banner", "-loglevel", "error", "-f", "concat", "-safe", "0",
                  "-i", list.toString(), "-c", "copy", output.toString())
              .redirectErrorStream(true)
              .start();
      p.getOutputStream().close();
      String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      int code = p.waitFor();
      return code == 0 ? null : "FFmpeg could not join the clips: " + out.strip();
    } catch (IOException e) {
      return "could not join the clips: " + e.getMessage();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return "interrupted";
    } finally {
      try {
        Files.deleteIfExists(list);
      } catch (IOException ignored) {
        // a leftover list file
      }
    }
  }

  private static void deleteQuietly(Path file) {
    try {
      Files.deleteIfExists(file);
    } catch (IOException ignored) {
      // a leftover file
    }
  }

  private static void deleteAll(List<Path> parts) {
    for (Path p : parts) {
      try {
        Files.deleteIfExists(p);
      } catch (IOException ignored) {
        // a leftover part
      }
    }
  }

  private static void startedToast(Path output) {
    if (RecorderClient.useOneConfigNotifications()) {
      // In OneClient: one notification with a progress bar instead of a start toast.
      try {
        progressNotification =
            io.github.thexykril.reizo.fabric.compat.OneConfigNotifications.progress(
                Component.translatable("reizo.export.started").getString(),
                output.getFileName().toString(),
                ExportControls::progress);
        return;
      } catch (Throwable t) {
        RecorderClient.oneConfigNotificationsFailed(t);
      }
    }
    RecorderClient.toast("reizo.export.started", null);
  }

  /** The OneConfig progress notification of the running export, or null. */
  private static Object progressNotification;

  private static void dismissProgress() {
    Object n = progressNotification;
    progressNotification = null;
    if (n != null) {
      try {
        io.github.thexykril.reizo.fabric.compat.OneConfigNotifications.dismiss(n);
      } catch (Throwable t) {
        RecorderClient.oneConfigNotificationsFailed(t);
      }
    }
  }

  private static String safe(String name) {
    String s = name == null ? "replay" : name.replaceAll("[^A-Za-z0-9 ._-]", "_").strip();
    return s.isEmpty() ? "replay" : s;
  }
}
