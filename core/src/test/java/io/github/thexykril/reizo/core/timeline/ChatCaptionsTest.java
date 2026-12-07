/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChatCaptionsTest {
  @Test
  void eachMessageBecomesACaptionThatEndsAtTheNext() {
    var titles =
        ChatCaptions.of(
            List.of(
                new ChatCaptions.Message(5000, "Steve", "gg"),
                new ChatCaptions.Message(1000, "Alex", "watch this"),
                new ChatCaptions.Message(9000, "", "  ")),
            Title.Preset.CAPTION_SHORT);
    assertEquals(2, titles.size());
    assertEquals("Alex: watch this", titles.get(0).words());
    assertEquals(1000, titles.get(0).startMs());
    assertTrue(titles.get(0).endMs() <= 5000);
    assertEquals(Title.Style.OUTLINE, titles.get(1).style());
    assertEquals(Title.Animation.WORDS, titles.get(1).animation());
  }

  @Test
  void longMessagesAreCut() {
    String words = ChatCaptions.words(new ChatCaptions.Message(0, null, "a".repeat(200)));
    assertEquals(ChatCaptions.MAX_CHARS, words.length());
    assertTrue(words.endsWith("…"));
  }

  @Test
  void readingTimeGrowsWithLength() {
    assertEquals(ChatCaptions.MIN_MS, ChatCaptions.readingMs(2));
    assertTrue(ChatCaptions.readingMs(60) > ChatCaptions.readingMs(20));
    assertEquals(ChatCaptions.MAX_MS, ChatCaptions.readingMs(500));
  }

  @Test
  void mergeSkipsCaptionsAlreadyThere() {
    var once =
        ChatCaptions.of(
            List.of(new ChatCaptions.Message(0, "A", "hi")), Title.Preset.CAPTION_SHORT);
    assertEquals(1, ChatCaptions.merge(once, once).size());
  }

  @Test
  void wordsPopInOneAfterAnother() {
    Title t = Title.Preset.CAPTION_SHORT.make("one two three", 0, 3000);
    assertEquals(1, t.wordIn(0, 3, 500), 1e-6);
    assertEquals(0, t.wordIn(2, 3, 10), 1e-6);
    assertTrue(t.wordIn(2, 3, 2000) > 0.99);
  }

  @Test
  void karaokeLightsTheWordBeingSaid() {
    Title t =
        Title.Preset.CAPTION_SHORT.make("a b c d", 0, 4400).withAnimation(Title.Animation.KARAOKE);
    assertEquals(0, t.spokenWord(4, 100));
    assertEquals(3, t.spokenWord(4, 4300));
  }

  @Test
  void bounceSpringsIn() {
    Title t = Title.Preset.TITLE.make("x", 0, 3000).withAnimation(Title.Animation.BOUNCE);
    assertEquals(0, t.scaleAt(0), 1e-6);
    float peak = 0;
    for (int ms = 0; ms < 600; ms += 10) {
      peak = Math.max(peak, t.scaleAt(ms));
    }
    assertTrue(peak > 1.05f, "overshoots: " + peak);
    assertEquals(1, t.scaleAt(1500), 0.02);
  }
}
