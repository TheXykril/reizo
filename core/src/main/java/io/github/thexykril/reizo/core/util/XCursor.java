/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.util;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the desktop's mouse pointer from its X cursor theme (the format Linux desktops, Wayland
 * compositors such as Hyprland included, ship their cursors in), so a replay can show the pointer
 * the player sees on their desktop. Only the first frame of an animated cursor is used.
 */
public final class XCursor {
  private static final int MAGIC = 0x72756358; // "Xcur", little-endian
  private static final int IMAGE = 0xfffd0002;

  /**
   * One cursor image.
   *
   * @param argb width * height pixels, row by row, straight (not premultiplied) alpha
   */
  public record Image(int width, int height, int xHot, int yHot, int[] argb) {}

  private XCursor() {}

  /**
   * The image of a cursor file nearest a nominal size, or null when the data is not a cursor file.
   */
  public static Image read(byte[] data, int size) {
    ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    try {
      if (b.getInt(0) != MAGIC) {
        return null;
      }
      int headerSize = b.getInt(4);
      int count = b.getInt(12);
      int best = -1;
      int bestSize = 0;
      for (int i = 0; i < count; i++) {
        int at = headerSize + i * 12;
        if (b.getInt(at) != IMAGE) {
          continue;
        }
        int nominal = b.getInt(at + 4);
        if (best < 0 || Math.abs(nominal - size) < Math.abs(bestSize - size)) {
          best = b.getInt(at + 8);
          bestSize = nominal;
        }
      }
      if (best < 0) {
        return null;
      }
      int chunkHeader = b.getInt(best);
      int width = b.getInt(best + 16);
      int height = b.getInt(best + 20);
      int xHot = b.getInt(best + 24);
      int yHot = b.getInt(best + 28);
      if (width <= 0 || height <= 0 || width > 1024 || height > 1024) {
        return null;
      }
      int[] argb = new int[width * height];
      int pixels = best + chunkHeader;
      for (int i = 0; i < argb.length; i++) {
        argb[i] = unpremultiply(b.getInt(pixels + i * 4));
      }
      return new Image(width, height, xHot, yHot, argb);
    } catch (IndexOutOfBoundsException e) {
      return null;
    }
  }

  private static int unpremultiply(int p) {
    int a = p >>> 24;
    if (a == 0) {
      return 0;
    }
    if (a == 255) {
      return p;
    }
    int r = Math.min(255, ((p >> 16) & 0xFF) * 255 / a);
    int g = Math.min(255, ((p >> 8) & 0xFF) * 255 / a);
    int bl = Math.min(255, (p & 0xFF) * 255 / a);
    return a << 24 | r << 16 | g << 8 | bl;
  }

  /**
   * The desktop's pointer (the "default" or "left_ptr" cursor of the theme named by {@code
   * XCURSOR_THEME}, following the themes it inherits), or null when there is none to read.
   */
  public static Image desktopPointer(Map<String, String> env) {
    String home = env.getOrDefault("HOME", System.getProperty("user.home", ""));
    List<Path> roots = new ArrayList<>();
    String path = env.get("XCURSOR_PATH");
    if (path != null && !path.isBlank()) {
      for (String p : path.split(":")) {
        roots.add(Path.of(p.replace("~", home)));
      }
    } else {
      String dataHome = env.getOrDefault("XDG_DATA_HOME", home + "/.local/share");
      roots.add(Path.of(dataHome, "icons"));
      roots.add(Path.of(home, ".icons"));
      String dataDirs = env.getOrDefault("XDG_DATA_DIRS", "/usr/local/share:/usr/share");
      for (String d : dataDirs.split(":")) {
        if (!d.isBlank()) {
          roots.add(Path.of(d, "icons"));
        }
      }
      roots.add(Path.of("/usr/share/pixmaps"));
    }
    int size = 24;
    try {
      size = Integer.parseInt(env.getOrDefault("XCURSOR_SIZE", "24").trim());
    } catch (NumberFormatException ignored) {
      // the default
    }
    String theme = env.get("XCURSOR_THEME");
    if (theme == null || theme.isBlank()) {
      theme = env.get("HYPRCURSOR_THEME");
    }
    List<String> themes = new ArrayList<>();
    if (theme != null && !theme.isBlank()) {
      themes.add(theme.trim());
    }
    themes.add("default");
    Set<String> seen = new LinkedHashSet<>();
    for (int i = 0; i < themes.size() && i < 16; i++) {
      String t = themes.get(i);
      if (!seen.add(t)) {
        continue;
      }
      for (Path root : roots) {
        Path dir = root.resolve(t);
        for (String name : new String[] {"default", "left_ptr", "arrow"}) {
          Image image = readFile(dir.resolve("cursors").resolve(name), size);
          if (image != null) {
            return image;
          }
        }
        themes.addAll(inherits(dir.resolve("index.theme")));
      }
    }
    return null;
  }

  private static Image readFile(Path file, int size) {
    try {
      if (!Files.isRegularFile(file) || Files.size(file) > 8 << 20) {
        return null;
      }
      return read(Files.readAllBytes(file), size);
    } catch (IOException | SecurityException e) {
      return null;
    }
  }

  private static List<String> inherits(Path indexTheme) {
    List<String> out = new ArrayList<>();
    try {
      if (!Files.isRegularFile(indexTheme)) {
        return out;
      }
      for (String line : Files.readAllLines(indexTheme)) {
        String l = line.trim();
        if (l.startsWith("Inherits")) {
          int eq = l.indexOf('=');
          if (eq > 0) {
            for (String t : l.substring(eq + 1).split("[,;]")) {
              if (!t.isBlank()) {
                out.add(t.trim());
              }
            }
          }
        }
      }
    } catch (IOException | RuntimeException e) {
      // an unreadable theme index: no parents
    }
    return out;
  }
}
