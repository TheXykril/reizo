/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.audio.MusicTags;
import io.github.thexykril.reizo.core.audio.NowPlaying;
import io.github.thexykril.reizo.fabric.export.ExportControls;
import io.github.thexykril.reizo.fabric.export.MusicFiles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Feeds OneClient's "now playing" widget (EvergreenHUD's media widget) in a replay: instead of the
 * song this computer plays, it shows the music added in the editor's Media panel at the current
 * point of the timeline, with the title, artist and cover from the file's tags. It sets the
 * widget's media service state directly; its own polling is stopped during a replay (see {@code
 * EvergreenMediaMixin}). The position runs on {@link HudInputs#millis}, so it follows pauses, seeks
 * and exports.
 */
public final class HudMedia {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo");
  private static final String SERVICE = "org.polyfrost.evergreenhud.client.utils.media.MediaService";
  private static final String INFO = "org.polyfrost.evergreenhud.client.utils.media.MediaInfo";
  /** How long an export frame waits for a track's tags, so the first frames have its cover. */
  private static final long EXPORT_TAG_WAIT_MS = 3_000;

  private static boolean failed;
  private static Field current;
  private static Method loadArt;
  private static Constructor<?> newInfo;

  private static boolean shown;
  private static NowPlaying last;

  private HudMedia() {}

  /** Whether a replay runs, so the widget's own polling must not replace what this shows. */
  public static boolean active() {
    return ReplayPlayback.current() != null;
  }

  /** Puts what plays now into the widget's media service; restores it after a replay. */
  public static synchronized void apply() {
    if (failed) {
      return;
    }
    try {
      if (!active()) {
        if (shown) {
          shown = false;
          last = null;
          set(null);
        }
        return;
      }
      shown = true;
      long video = ReplayEditor.videoNow();
      NowPlaying now;
      if (video < 0) {
        // a moment that was cut out: hold the last track, paused
        now = last == null ? null : new NowPlaying(last.item(), last.positionMs(), last.lengthMs(), false);
      } else {
        now =
            NowPlaying.at(
                ReplayEditor.music(),
                video,
                path -> {
                  MusicFiles.Info i = MusicFiles.info(path);
                  return i == null ? -1 : i.lengthMs();
                });
        last = now;
      }
      set(now == null ? null : info(now));
    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
      failed = true;
      LOGGER.warn("The now playing widget cannot show the editor's music: {}", e.toString());
    }
  }

  private static Object info(NowPlaying now) throws ReflectiveOperationException {
    String path = now.item().path();
    MusicFiles.Tags tags =
        ExportControls.videoTimeNow() >= 0
            ? MusicFiles.tags(path, EXPORT_TAG_WAIT_MS)
            : MusicFiles.tags(path);
    MusicTags t = tags != null ? tags.tags() : MusicTags.ofFile(path);
    byte[] cover = tags != null ? tags.cover() : null;
    return constructor()
        .newInstance(
            "Reizo",
            t.title(),
            t.artist(),
            null,
            now.playing(),
            now.positionMs(),
            now.lengthMs(),
            false,
            false,
            false,
            cover,
            HudInputs.millis(System.currentTimeMillis()));
  }

  private static void set(Object info) throws ReflectiveOperationException {
    if (current == null) {
      Class<?> service = Class.forName(SERVICE);
      Field f = service.getDeclaredField("current");
      f.setAccessible(true);
      Method m = service.getDeclaredMethod("loadArt", Class.forName(INFO));
      m.setAccessible(true);
      loadArt = m;
      current = f;
    }
    Object service = current.getDeclaringClass().getField("INSTANCE").get(null);
    current.set(null, info);
    // Loads the cover and its colors once per song (it compares a key of player, title and artist).
    loadArt.invoke(service, info);
  }

  private static Constructor<?> constructor() throws ReflectiveOperationException {
    if (newInfo == null) {
      newInfo =
          Class.forName(INFO)
              .getConstructor(
                  String.class,
                  String.class,
                  String.class,
                  String.class,
                  boolean.class,
                  long.class,
                  long.class,
                  boolean.class,
                  boolean.class,
                  boolean.class,
                  byte[].class,
                  long.class);
    }
    return newInfo;
  }
}
