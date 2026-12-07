/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.settings;

import io.github.thexykril.reizo.core.effects.PropertyTracks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The settings the timeline can keyframe, and the driver that applies a project's setting tracks
 * while its replay plays: Minecraft's own video settings, plus every number and switch of every
 * OneConfig config when OneConfig is installed (OneClient's mods). The first time a track touches a
 * setting its live value is remembered; it is put back when the track goes away or the replay
 * closes, so a replay never leaves the player's settings changed. Render (client) thread only.
 */
public final class KeyframedSettings {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Settings");

  private static final Map<String, KeyframedSetting> byId = new HashMap<>();
  private static final Map<String, Double> originals = new HashMap<>();
  private static boolean oneConfigFailed;

  /** Settings added by tests, listed after the rest. */
  private static final List<KeyframedSetting> forTests = new ArrayList<>();

  private KeyframedSettings() {}

  /**
   * Every setting, Minecraft's first, then OneConfig's by config. Looks them up again each call.
   */
  public static List<KeyframedSetting> all() {
    List<KeyframedSetting> out = new ArrayList<>(VanillaSettings.all());
    // Hidden entities, one switch each, listed while the open project has them.
    if (io.github.thexykril.reizo.fabric.playback.ReplayEditor.project() != null) {
      for (String id : io.github.thexykril.reizo.fabric.playback.ReplayEditor.settings().properties()) {
        KeyframedSetting hide = io.github.thexykril.reizo.fabric.playback.ReplayEntityHider.setting(id);
        if (hide != null) {
          out.add(hide);
        }
      }
    }
    if (!oneConfigFailed && FabricLoader.getInstance().isModLoaded("oneconfig")) {
      try {
        out.addAll(io.github.thexykril.reizo.fabric.compat.OneConfigSettings.all());
      } catch (Throwable t) {
        // Another OneConfig version with a different API: keep Minecraft's settings working.
        oneConfigFailed = true;
        LOGGER.warn("Could not list OneConfig settings; only Minecraft's can be keyframed", t);
      }
    }
    out.addAll(forTests);
    // A mod setting with no range (or not a number) cannot be drawn as a slider; leave it out.
    out.removeIf(s -> !usable(s));
    byId.clear();
    for (KeyframedSetting s : out) {
      byId.putIfAbsent(s.id(), s);
    }
    return out;
  }

  /** Whether a setting can be shown and keyframed: an on/off switch, or a real, finite range. */
  public static boolean usable(KeyframedSetting s) {
    if (s.kind() == io.github.thexykril.reizo.core.effects.PropertyTracks.Kind.TOGGLE) {
      return true;
    }
    double min = s.min();
    double max = s.max();
    return Double.isFinite(min) && Double.isFinite(max) && max > min;
  }

  /** Lists an extra setting; for tests. */
  public static void addForTests(KeyframedSetting s) {
    forTests.add(s);
  }

  /** Removes the settings tests added. */
  public static void clearForTests() {
    forTests.clear();
  }

  /** The setting with this id, or null when it is not installed. */
  public static KeyframedSetting find(String id) {
    KeyframedSetting hide = io.github.thexykril.reizo.fabric.playback.ReplayEntityHider.setting(id);
    if (hide != null) {
      return hide;
    }
    KeyframedSetting s = byId.get(id);
    if (s == null && byId.isEmpty()) {
      all();
      s = byId.get(id);
    }
    return s;
  }

  /** Whether a setting's value is currently driven by a track (and so saved to restore later). */
  public static boolean isDriven(String id) {
    return originals.containsKey(id);
  }

  /** The value the player had before the replay drove it, or the live value. */
  public static double original(KeyframedSetting s) {
    Double v = originals.get(s.id());
    return v != null ? v : s.get();
  }

  /** Applies the tracks at a replay time. Settings whose track went away are put back. */
  public static void apply(PropertyTracks tracks, double timeMs) {
    Set<String> ids = tracks.properties();
    originals
        .entrySet()
        .removeIf(
            e -> {
              if (ids.contains(e.getKey())) {
                return false;
              }
              KeyframedSetting s = find(e.getKey());
              if (s != null) {
                restoreSafely(s, e.getValue());
              }
              return true;
            });
    for (String id : ids) {
      KeyframedSetting s = find(id);
      if (s == null) {
        continue; // the mod is not installed now; the track stays in the project
      }
      double v = tracks.valueAt(id, timeMs);
      if (Double.isNaN(v)) {
        continue;
      }
      if (!originals.containsKey(id)) {
        originals.put(id, s.get());
      }
      if (s.get() != v) {
        setSafely(s, v);
      }
    }
  }

  /** Puts back every setting a replay changed. */
  public static void restoreAll() {
    if (originals.isEmpty()) {
      return;
    }
    for (Map.Entry<String, Double> e : originals.entrySet()) {
      KeyframedSetting s = find(e.getKey());
      if (s != null) {
        restoreSafely(s, e.getValue());
      }
    }
    originals.clear();
  }

  private static void setSafely(KeyframedSetting s, double v) {
    try {
      s.set(v);
    } catch (RuntimeException e) {
      LOGGER.warn("Could not set {}", s.id(), e);
    }
  }

  private static void restoreSafely(KeyframedSetting s, double v) {
    try {
      s.restore(v);
    } catch (RuntimeException e) {
      LOGGER.warn("Could not restore {}", s.id(), e);
    }
  }

  /** Clamps a value into the setting's range (and to 0 or 1 for a toggle). */
  public static double clamp(KeyframedSetting s, double v) {
    if (s.kind() == PropertyTracks.Kind.TOGGLE) {
      return v != 0 ? 1 : 0;
    }
    return Math.max(s.min(), Math.min(s.max(), v));
  }
}
