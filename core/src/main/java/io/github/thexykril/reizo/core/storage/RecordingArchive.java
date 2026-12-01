/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.storage;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.FrameStreamReader;
import io.github.thexykril.reizo.core.format.RecordingMetadata;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * A finalized recording file: a ZIP container with {@value #META_ENTRY} and {@value #STREAM_ENTRY}.
 * Later format versions add entries (snapshots, audio, thumbnails); readers ignore entries they do
 * not know.
 */
public final class RecordingArchive implements Closeable {
  /** File extension of finalized recordings, without the dot. */
  public static final String EXTENSION = "reizo";

  public static final String META_ENTRY = "meta.json";
  public static final String STREAM_ENTRY = "stream.bin";

  /** Optional small PNG preview, taken when the recording started. */
  public static final String THUMBNAIL_ENTRY = "thumbnail.png";

  /**
   * Folder of small pictures taken while recording, one per second of recording time, named by
   * the second ({@code filmstrip/12.png}). The editor's clip filmstrips start from them.
   */
  public static final String FILMSTRIP_PREFIX = "filmstrip/";

  /** Largest filmstrip picture that is packed or read back. */
  public static final int MAX_FILMSTRIP_PICTURE_BYTES = 256 * 1024;

  /** Whether a file name is a filmstrip picture's ({@code <second>.png}). */
  public static boolean isFilmstripName(String name) {
    return name.matches("[0-9]{1,9}\\.png");
  }

  /**
   * Reads a finalized recording's filmstrip pictures by second, without opening the stream.
   * Recordings made before pictures were taken while recording have none.
   */
  public static java.util.Map<Long, byte[]> readFilmstrip(Path path) {
    java.util.Map<Long, byte[]> pictures = new java.util.HashMap<>();
    try (ZipFile zip = new ZipFile(path.toFile())) {
      var entries = zip.entries();
      while (entries.hasMoreElements()) {
        ZipEntry entry = entries.nextElement();
        String name = entry.getName();
        if (!name.startsWith(FILMSTRIP_PREFIX)) {
          continue;
        }
        String file = name.substring(FILMSTRIP_PREFIX.length());
        if (!isFilmstripName(file) || entry.getSize() > MAX_FILMSTRIP_PICTURE_BYTES) {
          continue;
        }
        try (InputStream in = zip.getInputStream(entry)) {
          byte[] bytes = in.readNBytes(MAX_FILMSTRIP_PICTURE_BYTES + 1);
          if (bytes.length <= MAX_FILMSTRIP_PICTURE_BYTES) {
            pictures.put(Long.parseLong(file.substring(0, file.length() - 4)), bytes);
          }
        }
      }
    } catch (IOException | RuntimeException e) {
      // Unreadable: the editor makes the pictures itself.
    }
    return pictures;
  }

  /** Largest thumbnail that is read back; anything bigger is ignored. */
  public static final int MAX_THUMBNAIL_BYTES = 1 << 20;

  private final Path path;
  private final ZipFile zip;
  private final RecordingMetadata metadata;

  private RecordingArchive(Path path, ZipFile zip, RecordingMetadata metadata) {
    this.path = path;
    this.zip = zip;
    this.metadata = metadata;
  }

  public static RecordingArchive open(Path path) throws IOException {
    ZipFile zip = new ZipFile(path.toFile());
    try {
      ZipEntry metaEntry = zip.getEntry(META_ENTRY);
      if (metaEntry == null || zip.getEntry(STREAM_ENTRY) == null) {
        throw new FormatException(path.getFileName() + " is not a recording (missing entries)");
      }
      String json;
      try (InputStream in = zip.getInputStream(metaEntry)) {
        json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      }
      RecordingMetadata meta;
      try {
        meta = RecordingMetadata.fromJson(json);
      } catch (IllegalArgumentException e) {
        throw new FormatException(e.getMessage(), e);
      }
      return new RecordingArchive(path, zip, meta);
    } catch (IOException | RuntimeException e) {
      zip.close();
      throw e;
    }
  }

  public Path path() {
    return path;
  }

  /** A copy of the metadata; changing it does not modify the file. */
  public RecordingMetadata metadata() {
    return metadata.copy();
  }

  /**
   * Reads the thumbnail of a finalized recording without opening the stream.
   *
   * @return the PNG bytes, or {@code null} when the recording has none or it is unreadable
   */
  public static byte[] readThumbnail(Path path) {
    try (ZipFile zip = new ZipFile(path.toFile())) {
      ZipEntry entry = zip.getEntry(THUMBNAIL_ENTRY);
      if (entry == null || entry.getSize() > MAX_THUMBNAIL_BYTES) {
        return null;
      }
      try (InputStream in = zip.getInputStream(entry)) {
        byte[] bytes = in.readNBytes(MAX_THUMBNAIL_BYTES + 1);
        return bytes.length > MAX_THUMBNAIL_BYTES ? null : bytes;
      }
    } catch (IOException | RuntimeException e) {
      return null;
    }
  }

  /** Opens the frame stream for strict sequential reading. The caller closes the reader. */
  public FrameStreamReader openStream() throws IOException {
    return FrameStreamReader.open(zip.getInputStream(zip.getEntry(STREAM_ENTRY)));
  }

  @Override
  public void close() throws IOException {
    zip.close();
  }
}
