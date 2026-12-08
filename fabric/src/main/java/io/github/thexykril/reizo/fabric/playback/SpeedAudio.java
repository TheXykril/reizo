/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.timeline.SpeedSound;
import io.github.thexykril.reizo.fabric.export.ExportControls;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/**
 * Game sounds in slow motion and time-lapse (ADR 0042): their pitch follows the speed the world
 * runs at, and fast time-lapses leave them out, as the project's {@link SpeedSound} says. The same
 * rule serves the preview (the game's own sound engine) and the export's sound track.
 */
public final class SpeedAudio {
  private SpeedAudio() {}

  /**
   * How fast the replay's world runs now: the clip's speed times the viewer's in the preview, the
   * clip's speed in an export; 1 outside replays.
   */
  public static double worldSpeed() {
    if (ExportSession.isExporting()) {
      return ExportControls.speedNow();
    }
    ReplayServer server = ReplayPlayback.current();
    if (server == null || server.isManual() || !server.clock().isRunning()) {
      return 1;
    }
    return server.clock().speed();
  }

  /** The pitch a game sound plays at, given the pitch the game chose. */
  public static float pitch(SoundInstance sound, float pitch) {
    if (!affected(sound)) {
      return pitch;
    }
    return ReplayEditor.speedSound().pitch(pitch, worldSpeed());
  }

  /** Whether a game sound is left out at the speed the world runs now. */
  public static boolean muted(SoundInstance sound) {
    return affected(sound) && ReplayEditor.speedSound().muted(worldSpeed());
  }

  /** Game sounds of a replay; music and the interface keep their own speed. */
  private static boolean affected(SoundInstance sound) {
    return ReplayPlayback.isActive()
        && sound.getSource() != SoundSource.MUSIC
        && sound.getSource() != SoundSource.UI;
  }
}
