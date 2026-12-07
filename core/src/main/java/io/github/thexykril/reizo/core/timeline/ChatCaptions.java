/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import java.util.ArrayList;
import java.util.List;

/**
 * Captions made from the chat of a recording (ADR 0040): each message becomes a short-video caption
 * at the moment it arrived, long enough to read, and gone when the next one comes.
 */
public final class ChatCaptions {
  /** Shortest and longest a caption stays, ms. */
  public static final long MIN_MS = 1800;

  public static final long MAX_MS = 6000;

  /** Longest caption text; longer messages are cut with an ellipsis. */
  public static final int MAX_CHARS = 90;

  /** A chat message: video time, who sent it (null or empty for the server), and its words. */
  public record Message(long videoMs, String sender, String text) {}

  private ChatCaptions() {}

  /** How long a caption of {@code chars} letters takes to read, ms. */
  public static long readingMs(int chars) {
    return Math.max(MIN_MS, Math.min(MAX_MS, 1200 + 55L * chars));
  }

  /**
   * Titles for the messages (in any order), in time order, in the {@code preset}'s look. Blank
   * messages are skipped; a caption ends when the next begins.
   */
  public static List<Title> of(List<Message> messages, Title.Preset preset) {
    List<Message> sorted = new ArrayList<>();
    for (Message m : messages) {
      if (m != null && m.text() != null && !m.text().isBlank() && m.videoMs() >= 0) {
        sorted.add(m);
      }
    }
    sorted.sort((a, b) -> Long.compare(a.videoMs(), b.videoMs()));
    List<Title> out = new ArrayList<>();
    for (int i = 0; i < sorted.size(); i++) {
      Message m = sorted.get(i);
      String words = words(m);
      long length = readingMs(words.length());
      if (i + 1 < sorted.size()) {
        long next = sorted.get(i + 1).videoMs();
        length = Math.min(length, next - m.videoMs());
      }
      if (length < Title.MIN_MS) {
        // Messages faster than anyone can read: the next one takes over.
        continue;
      }
      out.add(preset.make(words, m.videoMs(), length));
    }
    return out;
  }

  /** The caption's words: "Name: message", cut to {@link #MAX_CHARS}, on one line. */
  static String words(Message m) {
    String text = m.text().strip().replaceAll("\\s+", " ");
    String sender = m.sender() == null ? "" : m.sender().strip();
    String words = sender.isEmpty() ? text : sender + ": " + text;
    if (words.length() > MAX_CHARS) {
      words = words.substring(0, MAX_CHARS - 1).stripTrailing() + "…";
    }
    return words;
  }

  /** {@code titles} with {@code added} put in, skipping any already there (same time and words). */
  public static List<Title> merge(List<Title> titles, List<Title> added) {
    List<Title> out = new ArrayList<>(titles);
    for (Title t : added) {
      boolean there =
          titles.stream().anyMatch(o -> o.startMs() == t.startMs() && o.words().equals(t.words()));
      if (!there) {
        out.add(t);
      }
    }
    return out;
  }
}
