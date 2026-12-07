/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.audio;

import java.util.Locale;

/**
 * A music file's song title and artist, as its tags name them; a file without a title tag is titled
 * by its file name.
 */
public record MusicTags(String title, String artist) {
  public MusicTags {
    title = title == null ? "" : title;
    artist = artist == null ? "" : artist;
  }

  /**
   * Reads the title and artist from FFmpeg's metadata format ({@code -f ffmetadata}), falling back
   * to the file name for the title and to the album artist for the artist.
   */
  public static MusicTags parse(String ffmetadata, String path) {
    String title = null;
    String artist = null;
    String albumArtist = null;
    for (String line : ffmetadata.split("(?<!\\\\)\n")) {
      line = line.strip();
      if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) {
        continue;
      }
      if (line.startsWith("[")) {
        break; // a stream or chapter section: the file's own tags came first
      }
      int eq = unescapedEquals(line);
      if (eq <= 0) {
        continue;
      }
      String key = unescape(line.substring(0, eq)).toLowerCase(Locale.ROOT);
      String value = unescape(line.substring(eq + 1)).strip();
      if (value.isEmpty()) {
        continue;
      }
      switch (key) {
        case "title" -> title = title == null ? value : title;
        case "artist" -> artist = artist == null ? value : artist;
        case "album_artist", "albumartist" ->
            albumArtist = albumArtist == null ? value : albumArtist;
        default -> {}
      }
    }
    return new MusicTags(
        title != null ? title : fileTitle(path), artist != null ? artist : albumArtist);
  }

  /** The file name without its folder and extension. */
  public static MusicTags ofFile(String path) {
    return new MusicTags(fileTitle(path), "");
  }

  private static String fileTitle(String path) {
    String name = path == null ? "" : path;
    name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    int dot = name.lastIndexOf('.');
    return dot > 0 ? name.substring(0, dot) : name;
  }

  private static int unescapedEquals(String line) {
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c == '\\') {
        i++;
      } else if (c == '=') {
        return i;
      }
    }
    return -1;
  }

  private static String unescape(String s) {
    StringBuilder b = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '\\' && i + 1 < s.length()) {
        c = s.charAt(++i);
      }
      b.append(c);
    }
    return b.toString();
  }
}
