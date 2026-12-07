/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MusicTagsTest {
  @Test
  void readsTitleAndArtistAndUnescapes() {
    MusicTags t =
        MusicTags.parse(
            ";FFMETADATA1\ntitle=Song \\= One\\; \\#x\nartist=The Band\nencoder=Lavf60\n",
            "/music/file.mp3");
    assertEquals("Song = One; #x", t.title());
    assertEquals("The Band", t.artist());
  }

  @Test
  void keysIgnoreCaseAndAlbumArtistFillsIn() {
    MusicTags t = MusicTags.parse(";FFMETADATA1\nTITLE=Loud\nALBUM_ARTIST=Group\n", "x.flac");
    assertEquals("Loud", t.title());
    assertEquals("Group", t.artist());
  }

  @Test
  void noTagsUsesTheFileName() {
    MusicTags t =
        MusicTags.parse(";FFMETADATA1\n[STREAM]\ntitle=video\n", "C:\\Music\\My Song.v2.ogg");
    assertEquals("My Song.v2", t.title());
    assertEquals("", t.artist());
    assertEquals("track", MusicTags.ofFile("/a/track.wav").title());
  }

  @Test
  void anEscapedNewlineStaysInTheValue() {
    MusicTags t = MusicTags.parse(";FFMETADATA1\ntitle=Two\\\nLines\nartist=A\n", "f.mp3");
    assertEquals("Two\nLines", t.title());
    assertEquals("A", t.artist());
  }
}
