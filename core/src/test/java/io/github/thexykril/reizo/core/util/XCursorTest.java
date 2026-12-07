/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class XCursorTest {
  /** A cursor file with one 2x1 image per given nominal size; pixel 0 is half-transparent red. */
  private static byte[] file(int... sizes) {
    int header = 16;
    int toc = sizes.length * 12;
    int chunk = 36 + 2 * 4;
    ByteBuffer b =
        ByteBuffer.allocate(header + toc + chunk * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
    b.putInt(0x72756358).putInt(header).putInt(0x10000).putInt(sizes.length);
    for (int i = 0; i < sizes.length; i++) {
      b.putInt(0xfffd0002).putInt(sizes[i]).putInt(header + toc + i * chunk);
    }
    for (int s : sizes) {
      b.putInt(36).putInt(0xfffd0002).putInt(s).putInt(1);
      b.putInt(2).putInt(1).putInt(s).putInt(0).putInt(0); // width, height, hotspot, delay
      b.putInt(0x80800000).putInt(0xFFFFFFFF); // premultiplied
    }
    return b.array();
  }

  @Test
  void readsTheNearestSizeWithStraightAlpha() {
    XCursor.Image image = XCursor.read(file(24, 48), 40);
    assertNotNull(image);
    assertEquals(48, image.xHot());
    assertEquals(2, image.width());
    assertEquals(0x80FF0000, image.argb()[0]);
    assertEquals(0xFFFFFFFF, image.argb()[1]);
  }

  @Test
  void rejectsOtherData() {
    assertNull(XCursor.read(new byte[] {1, 2, 3, 4, 5, 6, 7, 8}, 24));
  }

  @Test
  void findsTheThemesPointerThroughInheritance(@TempDir Path home) throws Exception {
    Path child = Files.createDirectories(home.resolve(".local/share/icons/Child"));
    Files.writeString(child.resolve("index.theme"), "[Icon Theme]\nInherits=Parent\n");
    Path parent = Files.createDirectories(home.resolve(".icons/Parent/cursors"));
    Files.write(parent.resolve("left_ptr"), file(24));
    XCursor.Image image =
        XCursor.desktopPointer(
            Map.of("HOME", home.toString(), "XCURSOR_THEME", "Child", "XDG_DATA_DIRS", "/none"));
    assertNotNull(image);
    assertEquals(24, image.xHot());
  }
}
