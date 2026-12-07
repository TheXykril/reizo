/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.Frame;
import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.LocalPlayerState;
import io.github.thexykril.reizo.core.format.PlayerHudState;
import io.github.thexykril.reizo.core.format.PlayerInputState;
import java.util.ArrayList;
import java.util.List;

/**
 * Moments worth showing in a recording (ADR 0034), found from what the recording player did and
 * went through: hits landed, damage taken, deaths, level-ups, fast travel and big drops, and the
 * markers set while recording. The auto-edit builds its first cut from them.
 */
public final class Highlights {
  /** Why a moment counts. */
  public enum Kind {
    HIT,
    HURT,
    DEATH,
    LEVEL_UP,
    SPEED,
    DROP,
    MARKER
  }

  /** One moment: replay time, why, and how much it counts. */
  public record Moment(long timeMs, Kind kind, double weight) {}

  private Highlights() {}

  /**
   * The moments in a recording's frames (in stream order) and its markers' times, in time order.
   */
  public static List<Moment> of(List<Frame> frames, List<Integer> markerTimes) {
    List<Moment> out = new ArrayList<>();
    boolean attacks = frames.stream().anyMatch(f -> f.typeId() == FrameType.PLAYER_ATTACK.id());
    float health = -1;
    int level = -1;
    double[] last = null;
    long lastSpeedMoment = -10_000;
    double groundY = Double.NaN;
    for (Frame f : frames) {
      FrameType type = FrameType.byId(f.typeId());
      if (type == null) {
        continue;
      }
      try {
        switch (type) {
          case PLAYER_ATTACK -> out.add(new Moment(f.timeMs(), Kind.HIT, 1));
          case PLAYER_INPUT -> {
            // Older recordings have no attack frames: count attack clicks, for less.
            if (!attacks
                && (PlayerInputState.decode(f.payload()).clicks() & PlayerInputState.ATTACK) != 0) {
              out.add(new Moment(f.timeMs(), Kind.HIT, 0.4));
            }
          }
          case PLAYER_HUD -> {
            PlayerHudState h = PlayerHudState.decode(f.payload());
            if (health >= 0 && h.health() < health) {
              boolean died = h.health() <= 0;
              out.add(
                  new Moment(
                      f.timeMs(),
                      died ? Kind.DEATH : Kind.HURT,
                      died ? 6 : Math.min(4, (health - h.health()) / 2)));
            }
            if (level >= 0 && h.experienceLevel() > level) {
              out.add(new Moment(f.timeMs(), Kind.LEVEL_UP, 1.5));
            }
            health = h.health();
            level = h.experienceLevel();
          }
          case LOCAL_PLAYER -> {
            LocalPlayerState p = LocalPlayerState.decode(f.payload());
            if (last != null) {
              double dt = (f.timeMs() - last[3]) / 1000.0;
              if (dt > 0 && dt < 1) {
                double speed = Math.hypot(p.x() - last[0], p.z() - last[2]) / dt;
                // Faster than sprint-jumping: flying, elytra, riding, being launched.
                if (speed > 9 && speed < 120 && f.timeMs() - lastSpeedMoment > 1000) {
                  out.add(new Moment(f.timeMs(), Kind.SPEED, Math.min(2, speed / 15)));
                  lastSpeedMoment = f.timeMs();
                }
              }
              // A big drop: the height falls a long way from where the player last stood still.
              if (Double.isNaN(groundY) || p.y() >= last[1]) {
                groundY = p.y();
              } else if (groundY - p.y() > 8) {
                out.add(new Moment(f.timeMs(), Kind.DROP, Math.min(3, (groundY - p.y()) / 8)));
                groundY = p.y();
              }
            }
            last = new double[] {p.x(), p.y(), p.z(), f.timeMs()};
          }
          default -> {}
        }
      } catch (FormatException e) {
        // An unreadable sample counts for nothing.
      }
    }
    for (int t : markerTimes) {
      out.add(new Moment(t, Kind.MARKER, 5));
    }
    out.sort((a, b) -> Long.compare(a.timeMs(), b.timeMs()));
    return out;
  }
}
