/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.camera.CameraPath;
import io.github.thexykril.reizo.core.effects.EffectTrack;
import io.github.thexykril.reizo.core.effects.PropertyTracks;
import java.util.List;

/**
 * An immutable snapshot of everything the timeline edits, for undo and redo: the camera path, the
 * effect keyframes, the setting keyframes, the export region and the clips.
 *
 * @param inMs start of the export region, -1 for the start of the recording
 * @param outMs end of the export region, -1 for the end of the recording
 */
public record TimelineState(
    List<CameraKeyframe> keyframes,
    CameraPath.Interpolation interpolation,
    CameraPath.Easing easing,
    long inMs,
    long outMs,
    List<EffectTrack.Keyframe> effects,
    List<PropertyTracks.Keyframe> settings,
    Sequence clips,
    List<io.github.thexykril.reizo.core.audio.MusicItem> music,
    List<Title> titles,
    io.github.thexykril.reizo.core.camera.CameraShots shots,
    List<io.github.thexykril.reizo.core.camera.ShakeHit> shakes) {
  public TimelineState {
    shakes = shakes == null ? List.of() : List.copyOf(shakes);
    shots = shots == null ? io.github.thexykril.reizo.core.camera.CameraShots.empty() : shots;
    music = music == null ? List.of() : List.copyOf(music);
    titles = titles == null ? List.of() : List.copyOf(titles);
    keyframes = List.copyOf(keyframes);
    effects = List.copyOf(effects);
    settings = List.copyOf(settings);
    clips = clips == null ? Sequence.empty() : clips;
  }

  public static TimelineState of(CameraPath path, long inMs, long outMs) {
    return of(path, new EffectTrack(), inMs, outMs);
  }

  public static TimelineState of(CameraPath path, EffectTrack effects, long inMs, long outMs) {
    return of(path, effects, new PropertyTracks(), inMs, outMs);
  }

  public static TimelineState of(
      CameraPath path, EffectTrack effects, PropertyTracks settings, long inMs, long outMs) {
    return of(path, effects, settings, inMs, outMs, Sequence.empty());
  }

  public static TimelineState of(
      CameraPath path,
      EffectTrack effects,
      PropertyTracks settings,
      long inMs,
      long outMs,
      Sequence clips) {
    return of(path, effects, settings, inMs, outMs, clips, List.of());
  }

  public static TimelineState of(
      CameraPath path,
      EffectTrack effects,
      PropertyTracks settings,
      long inMs,
      long outMs,
      Sequence clips,
      List<io.github.thexykril.reizo.core.audio.MusicItem> music) {
    return of(path, effects, settings, inMs, outMs, clips, music, List.of());
  }

  public static TimelineState of(
      CameraPath path,
      EffectTrack effects,
      PropertyTracks settings,
      long inMs,
      long outMs,
      Sequence clips,
      List<io.github.thexykril.reizo.core.audio.MusicItem> music,
      List<Title> titles) {
    return of(
        path,
        effects,
        settings,
        inMs,
        outMs,
        clips,
        music,
        titles,
        io.github.thexykril.reizo.core.camera.CameraShots.empty());
  }

  public static TimelineState of(
      CameraPath path,
      EffectTrack effects,
      PropertyTracks settings,
      long inMs,
      long outMs,
      Sequence clips,
      List<io.github.thexykril.reizo.core.audio.MusicItem> music,
      List<Title> titles,
      io.github.thexykril.reizo.core.camera.CameraShots shots) {
    return of(path, effects, settings, inMs, outMs, clips, music, titles, shots, List.of());
  }

  public static TimelineState of(
      CameraPath path,
      EffectTrack effects,
      PropertyTracks settings,
      long inMs,
      long outMs,
      Sequence clips,
      List<io.github.thexykril.reizo.core.audio.MusicItem> music,
      List<Title> titles,
      io.github.thexykril.reizo.core.camera.CameraShots shots,
      List<io.github.thexykril.reizo.core.camera.ShakeHit> shakes) {
    return new TimelineState(
        path.keyframes(),
        path.interpolation(),
        path.easing(),
        inMs,
        outMs,
        effects.keyframes(),
        settings.keyframes(),
        clips,
        music,
        titles,
        shots,
        shakes);
  }

  /** Writes the snapshot's setting keyframes into {@code tracks}. */
  public void applyTo(PropertyTracks tracks) {
    tracks.setAll(settings);
  }

  /** Writes the snapshot's effect keyframes into {@code track}. */
  public void applyTo(EffectTrack track) {
    for (EffectTrack.Keyframe k : track.keyframes()) {
      track.remove(k.timeMs());
    }
    for (EffectTrack.Keyframe k : effects) {
      track.put(k.timeMs(), k.grade());
    }
  }

  /** Writes the snapshot's camera path into {@code path}. */
  public void applyTo(CameraPath path) {
    path.clear();
    path.setInterpolation(interpolation);
    path.setEasing(easing);
    for (CameraKeyframe k : keyframes) {
      path.put(k);
    }
  }
}
