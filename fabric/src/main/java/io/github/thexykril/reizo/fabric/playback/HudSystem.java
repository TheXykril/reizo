/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.format.SystemState;
import io.github.thexykril.reizo.core.playback.SystemTrack;

/**
 * The recording computer's memory use and battery at the replay's current time, for OneClient's
 * memory and battery widgets. Null outside a replay and for recordings made before these were
 * recorded, so the widgets then show this computer as usual.
 */
public final class HudSystem {
  private static SystemTrack track;

  private HudSystem() {}

  static void setTrack(SystemTrack t) {
    track = t;
  }

  /** The recorded state now, or null. */
  public static SystemState now() {
    SystemTrack t = track;
    ReplayServer server = ReplayPlayback.current();
    return t == null || t.isEmpty() || server == null ? null : t.at(server.replayTimeMs());
  }

  /** The recorded battery now, or null when the replay has none (or no replay runs). */
  public static SystemState battery() {
    SystemState s = now();
    return s != null && s.hasBattery() ? s : null;
  }
}
