/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import io.github.thexykril.reizo.core.format.RecordingMetadata;
import io.github.thexykril.reizo.core.storage.RecordingStorage;
import io.github.thexykril.reizo.fabric.RecorderClient;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Opens the replay browser, and the text and actions it shows for saved recordings. */
public final class Replays {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Browser");
  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT).withZone(ZoneId.systemDefault());

  private Replays() {}

  /** The replay browser, returning to {@code parent}. */
  public static Screen browser(Screen parent) {
    return ComposeScreens.browser(parent);
  }

  /** Opens Reizo's page in OneConfig's menu. */
  public static void openSettings() {
    io.github.thexykril.reizo.fabric.compat.OneConfigIntegration.openPage();
  }

  /** Whether this Minecraft version can play the recording. */
  static boolean playable(RecordingStorage.Entry entry) {
    return entry.metadata().protocolVersion == SharedConstants.getProtocolVersion();
  }

  /** When and where it was recorded. */
  static String recordedLine(RecordingMetadata m) {
    String server = m.serverName != null ? m.serverName : String.valueOf(m.serverType);
    return DATE.format(Instant.ofEpochMilli(m.startedAtEpochMs)) + "  ·  " + server;
  }

  /** Version, size and markers of a playable recording. */
  static String detailsLine(RecordingStorage.Entry entry) {
    RecordingMetadata m = entry.metadata();
    return m.minecraftVersion
        + "  ·  "
        + size(entry.sizeBytes())
        + (m.markers.isEmpty()
            ? ""
            : "  ·  " + m.markers.size() + (m.markers.size() == 1 ? " marker" : " markers"));
  }

  static void openFolder() {
    try {
      Files.createDirectories(storage().root());
      Util.getPlatform().openPath(storage().root());
    } catch (IOException e) {
      LOGGER.warn("Could not open the recordings folder", e);
    }
  }

  static RecordingStorage storage() {
    return RecorderClient.get().storage();
  }

  static String duration(int ms) {
    int s = Math.max(0, ms) / 1000;
    return s >= 3600
        ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
  }

  static String size(long bytes) {
    if (bytes < 1024 * 1024) {
      return Math.max(1, bytes / 1024) + " KB";
    }
    return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
  }
}
