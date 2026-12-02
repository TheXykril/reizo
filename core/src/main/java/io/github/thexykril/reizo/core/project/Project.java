/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.project;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.camera.CameraPath;
import io.github.thexykril.reizo.core.effects.EffectTrack;
import io.github.thexykril.reizo.core.effects.Grade;
import io.github.thexykril.reizo.core.effects.PropertyTracks;
import io.github.thexykril.reizo.core.timeline.Sequence;
import io.github.thexykril.reizo.core.timeline.Title;
import io.github.thexykril.reizo.core.timeline.Transition;
import java.util.ArrayList;
import java.util.List;

/**
 * An editing project: references one recording (never copies it) and holds the edits made on top of
 * it. Saved as JSON; unknown fields are ignored and missing ones take defaults, so adding a field
 * stays backward compatible. Schema changes that are not additive bump {@link #schema}.
 */
public final class Project {
  public static final int CURRENT_SCHEMA = 1;
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

  public int schema = CURRENT_SCHEMA;
  public String id;
  public String name;

  /** File name of the recording in the recordings folder. */
  public String recordingFile;

  /** The recording's metadata id, to find it again if the file was renamed. */
  public String recordingId;

  public long createdAtEpochMs;
  public long modifiedAtEpochMs;

  /** The camera path, empty when the project has none. */
  public List<Keyframe> cameraKeyframes = new ArrayList<>();

  public String interpolation = CameraPath.Interpolation.CATMULL_ROM.name();
  public String easing = CameraPath.Easing.LINEAR.name();

  /** Trim: the part of the recording that is exported, in ms. -1 = from start / to end. */
  public long inMs = -1;

  public long outMs = -1;

  /** Export settings. */
  public Render render = new Render();

  /** The clips in play order (ADR 0016); empty plays the In/Out range. */
  public List<ClipRange> clips = new ArrayList<>();

  /** JSON form of a clip: a replay range. */
  public static final class ClipRange {
    public long in;
    public long out;

    /** The transition into this clip ({@link Transition.Kind}); null = a cut. */
    public String transition;

    public long transitionMs;
  }

  /** Effect keyframes (image grade over time); empty when the project has none. */
  public List<Effect> effects = new ArrayList<>();

  /** Imported music on the video (ADR 0018). */
  public List<Music> music = new ArrayList<>();

  /** JSON form of a {@link io.github.thexykril.reizo.core.audio.MusicItem}. */
  public static final class Music {
    public String path;
    public long start;
    public long trim;
    public long length;
    public float volume = 1;
    public long fadeIn;
    public long fadeOut;
  }

  /** The imported music, skipping entries without a file. */
  public List<io.github.thexykril.reizo.core.audio.MusicItem> musicItems() {
    List<io.github.thexykril.reizo.core.audio.MusicItem> list = new ArrayList<>();
    for (Music m : music) {
      if (m != null && m.path != null && !m.path.isBlank()) {
        list.add(
            new io.github.thexykril.reizo.core.audio.MusicItem(
                m.path, m.start, m.trim, m.length, m.volume, m.fadeIn, m.fadeOut));
      }
    }
    return list;
  }

  /** Replaces the stored music. */
  public void setMusic(List<io.github.thexykril.reizo.core.audio.MusicItem> items) {
    music = new ArrayList<>();
    for (io.github.thexykril.reizo.core.audio.MusicItem i : items) {
      Music m = new Music();
      m.path = i.path();
      m.start = i.startMs();
      m.trim = i.trimMs();
      m.length = i.lengthMs();
      m.volume = i.volume();
      m.fadeIn = i.fadeInMs();
      m.fadeOut = i.fadeOutMs();
      music.add(m);
    }
  }

  /** The camera track's shots, in replay time (ADR 0025); empty when none. */
  public List<Shot> shots = new ArrayList<>();

  /** JSON form of a {@link io.github.thexykril.reizo.core.camera.CameraShot}. */
  public static final class Shot {
    public long start;
    public long end;
    public String kind;
    public String target;
    public String name;

    /** Glide into the shot in milliseconds (ADR 0026); absent or 0 for a cut. */
    public long smoothOut;
  }

  /** The camera track, skipping broken entries. */
  public io.github.thexykril.reizo.core.camera.CameraShots cameraShots() {
    List<io.github.thexykril.reizo.core.camera.CameraShot> list = new ArrayList<>();
    if (shots != null) {
      for (Shot s : shots) {
        if (s == null || s.start < 0 || s.end <= s.start) {
          continue;
        }
        list.add(
            new io.github.thexykril.reizo.core.camera.CameraShot(
                s.start,
                s.end,
                parseOr(
                    io.github.thexykril.reizo.core.camera.CameraShot.Kind.class,
                    s.kind,
                    io.github.thexykril.reizo.core.camera.CameraShot.Kind.PATH),
                s.target,
                s.name,
                s.smoothOut));
      }
    }
    return io.github.thexykril.reizo.core.camera.CameraShots.of(list);
  }

  /** Replaces the stored camera track. */
  public void setCameraShots(io.github.thexykril.reizo.core.camera.CameraShots track) {
    shots = new ArrayList<>();
    for (io.github.thexykril.reizo.core.camera.CameraShot c : track.shots()) {
      Shot s = new Shot();
      s.start = c.startMs();
      s.end = c.endMs();
      s.kind = c.kind().name();
      s.target = c.target();
      s.name = c.targetName();
      s.smoothOut = c.smoothOutMs();
      shots.add(s);
    }
  }

  /** Text titles over the video (ADR 0022). */
  public List<TitleJson> titles = new ArrayList<>();

  /** JSON form of a {@link Title}. */
  public static final class TitleJson {
    public String text;
    public long start;
    public long length;
    public float x = 0.5f;
    public float y = 0.5f;
    public float size = 0.08f;
    public int color = 0xFFFFFFFF;
    public String style;
    public String align;
    public String animation;
    public long fade = 400;
  }

  /** The titles, skipping broken entries. */
  public List<Title> titleItems() {
    List<Title> list = new ArrayList<>();
    if (titles == null) {
      return list;
    }
    for (TitleJson t : titles) {
      if (t != null) {
        list.add(
            new Title(
                t.text,
                t.start,
                t.length,
                t.x,
                t.y,
                t.size,
                t.color,
                parseOr(Title.Style.class, t.style, Title.Style.SHADOW),
                parseOr(Title.Align.class, t.align, Title.Align.CENTER),
                parseOr(Title.Animation.class, t.animation, Title.Animation.FADE),
                t.fade));
      }
    }
    return list;
  }

  /** Replaces the stored titles. */
  public void setTitles(List<Title> items) {
    titles = new ArrayList<>();
    for (Title t : items) {
      TitleJson j = new TitleJson();
      j.text = t.words();
      j.start = t.startMs();
      j.length = t.lengthMs();
      j.x = t.x();
      j.y = t.y();
      j.size = t.size();
      j.color = t.color();
      j.style = t.style().name();
      j.align = t.align().name();
      j.animation = t.animation().name();
      j.fade = t.fadeMs();
      titles.add(j);
    }
  }

  /** Keyframed game and mod settings (see {@link PropertyTracks}); empty when none. */
  public List<Setting> settings = new ArrayList<>();

  /** JSON form of one setting's track. */
  public static final class Setting {
    public String id;
    public String kind = PropertyTracks.Kind.NUMBER.name();
    public List<SettingKey> keys = new ArrayList<>();
  }

  /** JSON form of a setting keyframe. */
  public static final class SettingKey {
    public long t;
    public double v;
  }

  /** JSON form of an effect keyframe. */
  public static final class Effect {
    public long t;
    public float exposure;
    public float contrast = 1;
    public float saturation = 1;
    public float temperature;
    public float vignette;
    public float letterbox;
    public float bloom;
    public float dof;
    public float focus = Grade.DEFAULT_FOCUS;
  }

  /** JSON form of a camera keyframe (records are not Gson-friendly on all versions). */
  public static final class Keyframe {
    public long t;
    public double x;
    public double y;
    public double z;
    public float yaw;
    public float pitch;
    public float roll;
    public float fov = CameraKeyframe.DEFAULT_FOV;

    /** Motion to the next keyframe ({@link CameraKeyframe.Curve}); null = the path's. */
    public String curve;

    /** Timing to the next keyframe ({@link CameraKeyframe.Ease}); null = the path's. */
    public String ease;

    /** Glide onto the path in milliseconds (ADR 0026); absent or 0 for a cut. */
    public long smoothOut;
  }

  /** Export settings for the renderer. */
  public static final class Render {
    public int width = 1920;
    public int height = 1080;
    public int fps = 60;

    /** Constant rate factor for software H.264 (lower = better quality, bigger file). */
    public int crf = 18;

    public String codec = "libx264";

    /** Include the game's sounds (rendered offline from the sounds that play). */
    public boolean audio = true;

    /** Level of the game's sounds other than music in the export, percent (0 to 100). */
    public int soundVolume = 100;

    /** Level of the music in the export, percent (0 to 100). */
    public int musicVolume = 100;

    /** Motion blur: renders averaged per frame (180° shutter); 1 is off. */
    public int motionBlur = 1;

    /** Output file name; relative to the exports folder unless absolute. */
    public String output;
  }

  public static Project create(String id, String name, String recordingFile, long now) {
    Project p = new Project();
    p.id = id;
    p.name = name;
    p.recordingFile = recordingFile;
    p.createdAtEpochMs = now;
    p.modifiedAtEpochMs = now;
    return p;
  }

  /** The clips described by this project. */
  public Sequence sequence() {
    List<Sequence.Clip> list = new ArrayList<>();
    for (ClipRange c : clips) {
      if (c != null && c.in >= 0 && c.out > c.in) {
        Transition t =
            new Transition(
                parseOr(Transition.Kind.class, c.transition, Transition.Kind.CUT), c.transitionMs);
        list.add(new Sequence.Clip(c.in, c.out, t));
      }
    }
    return Sequence.of(list);
  }

  /** Replaces the stored clips. */
  public void setSequence(Sequence sequence) {
    clips = new ArrayList<>();
    for (Sequence.Clip c : sequence.clips()) {
      ClipRange r = new ClipRange();
      r.in = c.inMs();
      r.out = c.outMs();
      if (!c.transition().isCut()) {
        r.transition = c.transition().kind().name();
        r.transitionMs = c.transition().durationMs();
      }
      clips.add(r);
    }
  }

  /** The camera path described by this project. */
  public CameraPath cameraPath() {
    CameraPath path = new CameraPath();
    path.setInterpolation(parse(CameraPath.Interpolation.class, interpolation));
    path.setEasing(parse(CameraPath.Easing.class, easing));
    for (Keyframe k : cameraKeyframes) {
      path.put(
          new CameraKeyframe(
              k.t,
              k.x,
              k.y,
              k.z,
              k.yaw,
              k.pitch,
              k.roll,
              k.fov,
              parseOr(CameraKeyframe.Curve.class, k.curve, CameraKeyframe.Curve.PATH),
              parseOr(CameraKeyframe.Ease.class, k.ease, CameraKeyframe.Ease.PATH),
              k.smoothOut));
    }
    return path;
  }

  /** Replaces the stored camera path. */
  public void setCameraPath(CameraPath path) {
    interpolation = path.interpolation().name();
    easing = path.easing().name();
    cameraKeyframes = new ArrayList<>();
    for (CameraKeyframe c : path.keyframes()) {
      Keyframe k = new Keyframe();
      k.t = c.timeMs();
      k.x = c.x();
      k.y = c.y();
      k.z = c.z();
      k.yaw = c.yaw();
      k.pitch = c.pitch();
      k.roll = c.roll();
      k.fov = c.fov();
      k.curve = c.curve() == CameraKeyframe.Curve.PATH ? null : c.curve().name();
      k.ease = c.ease() == CameraKeyframe.Ease.PATH ? null : c.ease().name();
      k.smoothOut = c.smoothOutMs();
      cameraKeyframes.add(k);
    }
  }

  /** The effect track described by this project. */
  public EffectTrack effects() {
    EffectTrack track = new EffectTrack();
    for (Effect e : effects) {
      track.put(
          e.t,
          new Grade(
              e.exposure,
              e.contrast,
              e.saturation,
              e.temperature,
              e.vignette,
              e.letterbox,
              e.bloom,
              e.dof,
              e.focus));
    }
    return track;
  }

  /** Replaces the stored effect keyframes. */
  public void setEffects(EffectTrack track) {
    effects = new ArrayList<>();
    for (EffectTrack.Keyframe k : track.keyframes()) {
      Effect e = new Effect();
      Grade g = k.grade();
      e.t = k.timeMs();
      e.exposure = g.exposure();
      e.contrast = g.contrast();
      e.saturation = g.saturation();
      e.temperature = g.temperature();
      e.vignette = g.vignette();
      e.letterbox = g.letterbox();
      e.bloom = g.bloom();
      e.dof = g.dof();
      e.focus = g.focus();
      effects.add(e);
    }
  }

  /** The setting tracks described by this project. */
  public PropertyTracks settings() {
    PropertyTracks tracks = new PropertyTracks();
    for (Setting s : settings) {
      if (s == null || s.id == null || s.keys == null) {
        continue;
      }
      PropertyTracks.Kind kind = parse(PropertyTracks.Kind.class, s.kind);
      for (SettingKey k : s.keys) {
        if (k != null && Double.isFinite(k.v)) {
          tracks.put(s.id, kind, k.t, k.v);
        }
      }
    }
    return tracks;
  }

  /** Replaces the stored setting tracks. */
  public void setSettings(PropertyTracks tracks) {
    settings = new ArrayList<>();
    for (String id : tracks.properties()) {
      Setting s = new Setting();
      s.id = id;
      s.kind = tracks.kind(id).name();
      for (PropertyTracks.Keyframe k : tracks.keyframes(id)) {
        SettingKey key = new SettingKey();
        key.t = k.timeMs();
        key.v = k.value();
        s.keys.add(key);
      }
      settings.add(s);
    }
  }

  public String toJson() {
    return GSON.toJson(this);
  }

  /**
   * @throws IllegalArgumentException if the JSON is not a project or is from a newer schema
   */
  public static Project fromJson(String json) {
    Project p;
    try {
      p = GSON.fromJson(json, Project.class);
    } catch (JsonParseException e) {
      throw new IllegalArgumentException("not a project: " + e.getMessage(), e);
    }
    if (p == null || p.recordingFile == null) {
      throw new IllegalArgumentException("not a project");
    }
    if (p.schema > CURRENT_SCHEMA) {
      throw new IllegalArgumentException(
          "project schema " + p.schema + " is newer than this version (" + CURRENT_SCHEMA + ")");
    }
    if (p.cameraKeyframes == null) {
      p.cameraKeyframes = new ArrayList<>();
    }
    if (p.effects == null) {
      p.effects = new ArrayList<>();
    }
    if (p.settings == null) {
      p.settings = new ArrayList<>();
    }
    if (p.clips == null) {
      p.clips = new ArrayList<>();
    }
    if (p.music == null) {
      p.music = new ArrayList<>();
    }
    if (p.render == null) {
      p.render = new Render();
    }
    return p;
  }

  private static <E extends Enum<E>> E parse(Class<E> type, String value) {
    try {
      return Enum.valueOf(type, value);
    } catch (RuntimeException e) {
      return type.getEnumConstants()[0];
    }
  }

  private static <E extends Enum<E>> E parseOr(Class<E> type, String value, E fallback) {
    if (value == null) {
      return fallback;
    }
    try {
      return Enum.valueOf(type, value);
    } catch (RuntimeException e) {
      return fallback;
    }
  }
}
