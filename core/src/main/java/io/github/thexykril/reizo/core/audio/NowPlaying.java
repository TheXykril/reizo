/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.audio;

import java.util.List;
import java.util.function.ToLongFunction;

/**
 * The editor music a "now playing" widget shows at a video time: the track playing then, else the
 * last track that ended (paused at its end), else the next one to start (paused at its start).
 *
 * @param item the track
 * @param positionMs the position in the file (its trim included)
 * @param lengthMs the file's length, or the played part's end while the length is not known
 * @param playing whether the track plays at that time
 */
public record NowPlaying(MusicItem item, long positionMs, long lengthMs, boolean playing) {
  /**
   * What plays at {@code videoMs}, or null when there is no music.
   *
   * @param fileLength a file's length in milliseconds, or a negative number while it is not known
   */
  public static NowPlaying at(
      List<MusicItem> items, long videoMs, ToLongFunction<String> fileLength) {
    MusicItem playing = null;
    MusicItem ended = null;
    long endedAt = Long.MIN_VALUE;
    MusicItem next = null;
    for (MusicItem m : items) {
      long end = m.startMs() + played(m, fileLength);
      if (videoMs >= m.startMs() && videoMs < end) {
        if (playing == null || m.startMs() >= playing.startMs()) {
          playing = m; // the later of overlapping tracks is the one heard last
        }
      } else if (end <= videoMs) {
        if (end >= endedAt) {
          ended = m;
          endedAt = end;
        }
      } else if (next == null || m.startMs() < next.startMs()) {
        next = m;
      }
    }
    if (playing != null) {
      return of(playing, playing.trimMs() + videoMs - playing.startMs(), true, fileLength);
    }
    if (ended != null) {
      return of(ended, ended.trimMs() + played(ended, fileLength), false, fileLength);
    }
    return next == null ? null : of(next, next.trimMs(), false, fileLength);
  }

  private static NowPlaying of(
      MusicItem m, long position, boolean playing, ToLongFunction<String> fileLength) {
    long file = fileLength.applyAsLong(m.path());
    long length = file > 0 ? file : m.trimMs() + played(m, fileLength);
    return new NowPlaying(m, Math.min(position, length), length, playing);
  }

  /** The track's played length; a track whose file length is unknown plays its set length. */
  private static long played(MusicItem m, ToLongFunction<String> fileLength) {
    long file = fileLength.applyAsLong(m.path());
    if (file >= 0) {
      return m.playedMs(file);
    }
    return m.lengthMs() > 0 ? m.lengthMs() : 0;
  }
}
