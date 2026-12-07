/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.export;

import io.github.thexykril.reizo.core.audio.AudioMixer;
import io.github.thexykril.reizo.core.audio.MusicMix;
import io.github.thexykril.reizo.core.audio.MusicTags;
import io.github.thexykril.reizo.core.export.FfmpegCommand;
import io.github.thexykril.reizo.fabric.RecorderClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

/**
 * Music files for the editor (ADR 0018): picks one with the system's file dialog or from the music
 * folder, and reads each file's length and waveform once, off the game thread.
 */
public final class MusicFiles {
  /** Waveform buckets per file. */
  public static final int PEAKS = 512;

  /**
   * A file's length, waveform and beat (ADR 0033). A file FFmpeg cannot read has length 0.
   */
  public record Info(long lengthMs, float[] peaks, io.github.thexykril.reizo.core.audio.Beats beats) {}

  private static final Info LOADING =
      new Info(-1, new float[0], io.github.thexykril.reizo.core.audio.Beats.NONE);

  private static final Map<String, Info> INFO = new ConcurrentHashMap<>();

  private MusicFiles() {}

  /** The file's info, or null while it is read (the first call starts reading it). */
  public static Info info(String path) {
    Info i = INFO.computeIfAbsent(path, MusicFiles::startReading);
    return i == LOADING ? null : i;
  }

  private static Info startReading(String path) {
    Thread t =
        new Thread(
            () -> {
              Optional<String> ffmpeg = ffmpeg();
              float[] sound =
                  ffmpeg.isPresent() && Files.isRegularFile(Path.of(path))
                      ? MusicPass.decode(ffmpeg.get(), Path.of(path))
                      : null;
              INFO.put(
                  path,
                  sound == null
                      ? new Info(0, new float[0], io.github.thexykril.reizo.core.audio.Beats.NONE)
                      : new Info(
                          sound.length / 2 * 1000L / AudioMixer.SAMPLE_RATE,
                          MusicMix.peaks(sound, PEAKS),
                          io.github.thexykril.reizo.core.audio.Beats.of(
                              sound, AudioMixer.SAMPLE_RATE)));
            },
            "Reizo music info");
    t.setDaemon(true);
    t.start();
    return LOADING;
  }

  /**
   * A file's song title, artist and cover picture (PNG bytes, or null when it has none), as its
   * tags have them; for the "now playing" widget.
   */
  public record Tags(MusicTags tags, byte[] cover) {}

  private static final Map<String, CompletableFuture<Tags>> TAGS = new ConcurrentHashMap<>();

  /** The file's tags, or null while they are read (the first call starts reading them). */
  public static Tags tags(String path) {
    return TAGS.computeIfAbsent(path, MusicFiles::startReadingTags).getNow(null);
  }

  /** The file's tags, waiting at most {@code ms} for them; null if they are still being read. */
  public static Tags tags(String path, long ms) {
    try {
      return TAGS.computeIfAbsent(path, MusicFiles::startReadingTags).get(ms, TimeUnit.MILLISECONDS);
    } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException e) {
      return null;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
  }

  private static CompletableFuture<Tags> startReadingTags(String path) {
    CompletableFuture<Tags> f = new CompletableFuture<>();
    Thread t =
        new Thread(
            () -> {
              Tags tags = new Tags(MusicTags.ofFile(path), null);
              try {
                Optional<String> ffmpeg = ffmpeg();
                Path file = Path.of(path);
                if (ffmpeg.isPresent() && Files.isRegularFile(file)) {
                  byte[] meta = run(FfmpegCommand.readTags(ffmpeg.get(), file));
                  byte[] cover = run(FfmpegCommand.readCover(ffmpeg.get(), file));
                  tags =
                      new Tags(
                          meta == null
                              ? MusicTags.ofFile(path)
                              : MusicTags.parse(
                                  new String(meta, java.nio.charset.StandardCharsets.UTF_8), path),
                          cover);
                }
              } catch (RuntimeException ignored) {
                // keep the file name
              }
              f.complete(tags);
            },
            "Reizo music tags");
    t.setDaemon(true);
    t.start();
    return f;
  }

  /** A command's output, or null when it fails or prints nothing. */
  private static byte[] run(List<String> command) {
    try {
      Process p =
          new ProcessBuilder(command)
              .redirectError(ProcessBuilder.Redirect.DISCARD)
              .redirectInput(ProcessBuilder.Redirect.PIPE)
              .start();
      p.getOutputStream().close();
      byte[] out = p.getInputStream().readAllBytes();
      return p.waitFor() == 0 && out.length > 0 ? out : null;
    } catch (java.io.IOException e) {
      return null;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
  }

  /** FFmpeg as configured or on the PATH. */
  public static Optional<String> ffmpeg() {
    return FfmpegCommand.locate(RecorderClient.get().config().ffmpegPath, System.getenv("PATH"));
  }

  /** Sound file endings the picker and the music folder list. */
  private static final String[] ENDINGS = {
    ".mp3", ".ogg", ".wav", ".flac", ".m4a", ".opus", ".aac"
  };

  /** The music folder, next to the recordings folder; created on first use. */
  public static Path folder() {
    Path dir = RecorderClient.get().storage().root().resolveSibling("music");
    try {
      Files.createDirectories(dir);
    } catch (java.io.IOException ignored) {
      // listed as empty
    }
    return dir;
  }

  /** Opens the music folder in the system's file manager. */
  public static void openFolder() {
    Util.getPlatform().openPath(folder());
  }

  /** Sound files in the music folder, by name. */
  public static List<Path> library() {
    try (var files = Files.list(folder())) {
      return files.filter(MusicFiles::isSound).sorted().toList();
    } catch (java.io.IOException e) {
      return List.of();
    }
  }

  private static boolean isSound(Path p) {
    String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
    for (String e : ENDINGS) {
      if (n.endsWith(e)) {
        return Files.isRegularFile(p);
      }
    }
    return false;
  }

  /**
   * Opens the system's file dialog for a sound file on its own thread, and hands the chosen path to
   * {@code onPick} on the game thread, or {@code onNoDialog} when this system has no dialog.
   * Nothing happens when the dialog is cancelled.
   */
  public static void pick(String title, Consumer<String> onPick, Runnable onNoDialog) {
    Thread t =
        new Thread(
            () -> {
              Optional<String> chosen;
              try {
                chosen = tinyfd(title);
              } catch (Throwable noTinyfd) {
                // Minecraft 26.3 no longer ships LWJGL's tinyfd: ask the system's own tools.
                chosen = systemDialog(title);
              }
              Minecraft mc = Minecraft.getInstance();
              if (chosen == null) {
                mc.execute(onNoDialog);
              } else {
                chosen
                    .filter(c -> !c.isBlank())
                    .ifPresent(c -> mc.execute(() -> onPick.accept(c.strip())));
              }
            },
            "Reizo music picker");
    t.setDaemon(true);
    t.start();
  }

  /** LWJGL's tinyfd through reflection, since not every Minecraft version ships it. */
  private static Optional<String> tinyfd(String title) throws ReflectiveOperationException {
    Class<?> dialogs = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
    Class<?> stackClass = Class.forName("org.lwjgl.system.MemoryStack");
    Class<?> pointers = Class.forName("org.lwjgl.PointerBuffer");
    try (AutoCloseable stack = (AutoCloseable) stackClass.getMethod("stackPush").invoke(null)) {
      Object filters = stackClass.getMethod("mallocPointer", int.class).invoke(stack, ENDINGS.length);
      for (String e : ENDINGS) {
        Object text = stackClass.getMethod("UTF8", CharSequence.class).invoke(stack, "*" + e);
        pointers.getMethod("put", java.nio.ByteBuffer.class).invoke(filters, text);
      }
      pointers.getMethod("flip").invoke(filters);
      Object chosen =
          dialogs
              .getMethod(
                  "tinyfd_openFileDialog",
                  CharSequence.class,
                  CharSequence.class,
                  pointers,
                  CharSequence.class,
                  boolean.class)
              .invoke(null, title, null, filters, "Audio", false);
      return Optional.ofNullable((String) chosen);
    } catch (ReflectiveOperationException e) {
      throw e;
    } catch (Exception e) {
      throw new ReflectiveOperationException(e);
    }
  }

  /**
   * The system's file dialog through its own tools: zenity or kdialog on Linux, AppleScript on
   * macOS, PowerShell on Windows. Empty when cancelled, null when none of them runs.
   */
  private static Optional<String> systemDialog(String title) {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    List<List<String>> tries;
    if (os.contains("win")) {
      tries =
          List.of(
              List.of(
                  "powershell",
                  "-NoProfile",
                  "-Command",
                  "Add-Type -AssemblyName System.Windows.Forms;"
                      + "$d=New-Object System.Windows.Forms.OpenFileDialog;"
                      + "$d.Filter='Audio|*.mp3;*.ogg;*.wav;*.flac;*.m4a;*.opus;*.aac';"
                      + "if($d.ShowDialog() -eq 'OK'){$d.FileName}"));
    } else if (os.contains("mac")) {
      tries =
          List.of(
              List.of(
                  "osascript",
                  "-e",
                  "POSIX path of (choose file with prompt \"" + title.replace("\"", "") + "\")"));
    } else {
      tries =
          List.of(
              List.of(
                  "zenity",
                  "--file-selection",
                  "--title=" + title,
                  "--file-filter=Audio | *.mp3 *.ogg *.wav *.flac *.m4a *.opus *.aac"),
              List.of(
                  "kdialog",
                  "--getopenfilename",
                  System.getProperty("user.home"),
                  "*.mp3 *.ogg *.wav *.flac *.m4a *.opus *.aac"));
    }
    for (List<String> command : tries) {
      try {
        Process p = new ProcessBuilder(command).redirectErrorStream(false).start();
        p.getOutputStream().close();
        String out = new String(p.getInputStream().readAllBytes()).strip();
        p.waitFor();
        return Optional.of(out);
      } catch (java.io.IOException e) {
        // this tool is not installed; try the next
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return Optional.empty();
      }
    }
    return null;
  }
}
