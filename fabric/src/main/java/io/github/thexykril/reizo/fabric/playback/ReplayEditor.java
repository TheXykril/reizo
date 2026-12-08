/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.camera.CameraPath;
import io.github.thexykril.reizo.core.format.RecordingMetadata;
import io.github.thexykril.reizo.core.project.Project;
import io.github.thexykril.reizo.core.project.ProjectStore;
import io.github.thexykril.reizo.core.timeline.EditHistory;
import io.github.thexykril.reizo.core.timeline.TimelineState;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The editing state of the replay that is playing: its project (loaded or created per recording)
 * and camera path. Every change is saved at once (autosave), atomically. Client thread only, except
 * {@link #cameraNow()}, which the render thread (the same thread in Minecraft) reads per frame.
 */
public final class ReplayEditor {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Editor");

  /** Keyframes this close to the current time are replaced or removed by the keys. */
  static final long KEYFRAME_TOLERANCE_MS = 500;

  private static ProjectStore store;
  private static Project project;
  private static CameraPath path = new CameraPath();
  private static io.github.thexykril.reizo.core.effects.EffectTrack effects =
      new io.github.thexykril.reizo.core.effects.EffectTrack();
  private static io.github.thexykril.reizo.core.effects.PropertyTracks settings =
      new io.github.thexykril.reizo.core.effects.PropertyTracks();
  private static boolean pathPlaying;
  private static io.github.thexykril.reizo.core.timeline.Sequence sequence =
      io.github.thexykril.reizo.core.timeline.Sequence.empty();

  /** The clip playback is in, for following the clip order (-1 = not known yet). */
  private static int playingClip = -1;

  /** Seeks done when clip following last seeked; it waits until the server has carried it out. */
  private static int seeksBefore = -1;

  /** Roll (degrees) and FOV of the free camera while the path does not drive it; NaN = none. */
  private static float freeRoll;

  private static float freeFov = Float.NaN;

  /** Free camera FOV limits. */
  static final float MIN_FOV = 10;

  static final float MAX_FOV = 150;

  private static final EditHistory<TimelineState> history = new EditHistory<>(200);

  private ReplayEditor() {}

  public static void init(ProjectStore projects) {
    store = projects;
  }

  public static ProjectStore store() {
    return store;
  }

  /** Opens (or creates) the project for a recording. Called when a replay starts. */
  static void open(Path archive, RecordingMetadata meta) {
    pathPlaying = false;
    String file = archive.getFileName().toString();
    try {
      project = store == null ? null : store.findForRecording(file, meta.id);
    } catch (IOException e) {
      LOGGER.warn("Could not read projects", e);
      project = null;
    }
    if (project == null) {
      project =
          Project.create(UUID.randomUUID().toString(), meta.name, file, System.currentTimeMillis());
      project.recordingId = meta.id;
    }
    path = project.cameraPath();
    effects = project.effects();
    settings = project.settings();
    sequence = project.sequence();
    // Speed keyframes are shared by all clips (ADR 0043); older projects had a speed per clip.
    sequence = sequence.withSpeed(sequence.sharedSpeed());
    music = project.musicItems();
    titles = project.titleItems();
    shots = project.cameraShots();
    shakes = project.shakeItems();
    playingClip = -1;
    history.clear();
    resetFreeCamera();
  }

  static void close() {
    LiveDirector.reset();
    ShakeFx.reset();
    holding = null;
    parkedHold = null;
    lastReplayMs = -1;
    history.clear();
    resetFreeCamera();
    project = null;
    path = new CameraPath();
    effects = new io.github.thexykril.reizo.core.effects.EffectTrack();
    settings = new io.github.thexykril.reizo.core.effects.PropertyTracks();
    sequence = io.github.thexykril.reizo.core.timeline.Sequence.empty();
    music = java.util.List.of();
    titles = java.util.List.of();
    shots = io.github.thexykril.reizo.core.camera.CameraShots.empty();
    shakes = java.util.List.of();
    playingClip = -1;
    // The settings are put back by the next frame's applySettings() on the render thread: close()
    // can run on the replay server's thread.
    pathPlaying = false;
  }

  /**
   * The keyframed game and mod settings of the open project. Call {@link #settingsChanged()} after
   * a change.
   */
  public static io.github.thexykril.reizo.core.effects.PropertyTracks settings() {
    return settings;
  }

  /** Stores the setting keyframes in the project and saves it. */
  public static void settingsChanged() {
    if (project != null) {
      project.setSettings(settings);
      save();
    }
  }

  /**
   * Drives the keyframed settings for the frame about to render, or puts the player's values back
   * once no replay is playing. Called per frame on the render thread.
   */
  public static void applySettings() {
    ReplayServer server = ReplayPlayback.current();
    if (server != null) {
      server.beginFrame();
    }
    WorldChangeCover.frame(Minecraft.getInstance(), server);
    if (server == null) {
      io.github.thexykril.reizo.fabric.settings.KeyframedSettings.restoreAll();
      return;
    }
    io.github.thexykril.reizo.fabric.settings.KeyframedSettings.apply(
        settings, server.replayTimeMs());
    applyClipSpeed(server);
    LiveDirector.frame(Minecraft.getInstance(), server);
    // Cuts between shots land on the frame, not on the next client tick.
    if (pathPlaying) {
      ReplayCamera.sync(Minecraft.getInstance());
    }
  }

  /** The effect keyframes of the open project. Call {@link #effectsChanged()} after a change. */
  public static io.github.thexykril.reizo.core.effects.EffectTrack effects() {
    return effects;
  }

  /** Stores the effect keyframes in the project and saves it. */
  public static void effectsChanged() {
    if (project != null) {
      project.setEffects(effects);
      save();
    }
  }

  /** The grade at the current replay time; neutral without a replay or effects. */
  public static io.github.thexykril.reizo.core.effects.Grade gradeNow() {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || effects.isEmpty()) {
      return io.github.thexykril.reizo.core.effects.Grade.NEUTRAL;
    }
    return effects.at(server.replayTimeMs());
  }

  public static Project project() {
    return project;
  }

  public static CameraPath path() {
    return path;
  }

  public static boolean isPathPlaying() {
    return pathPlaying;
  }

  /**
   * Sets camera track playback (the preview: shots and the camera path drive the camera, as in an
   * export). It stays off while there is neither a path nor a shot.
   */
  public static void setPathPlaying(boolean on) {
    pathPlaying = on && hasCameraTrack();
  }

  /** Turns the camera track preview on or off. Returns the new state. */
  public static boolean togglePath() {
    pathPlaying = !pathPlaying && hasCameraTrack();
    return pathPlaying;
  }

  /** Whether the project has anything to film with: camera keyframes or shots. */
  public static boolean hasCameraTrack() {
    return !path.isEmpty() || !shots.isEmpty();
  }

  private static io.github.thexykril.reizo.core.camera.CameraShots shots =
      io.github.thexykril.reizo.core.camera.CameraShots.empty();

  /** The camera track (ADR 0025). */
  public static io.github.thexykril.reizo.core.camera.CameraShots shots() {
    return shots;
  }

  /**
   * Replaces the camera track, undoable. With {@code record} false it neither records undo nor
   * saves: for the steps of a drag.
   */
  public static void setShots(
      io.github.thexykril.reizo.core.camera.CameraShots track, boolean record) {
    if (project == null || track.equals(shots)) {
      return;
    }
    if (record) {
      recordUndo();
    }
    shots = track;
    if (record) {
      changed();
    }
  }

  private static java.util.List<io.github.thexykril.reizo.core.camera.ShakeHit> shakes =
      java.util.List.of();

  /** The camera shakes (ADR 0038), in time order. */
  public static java.util.List<io.github.thexykril.reizo.core.camera.ShakeHit> shakes() {
    return shakes;
  }

  /** Replaces the camera shakes, undoable. */
  public static void setShakes(
      java.util.List<io.github.thexykril.reizo.core.camera.ShakeHit> items, boolean record) {
    if (project == null || items.equals(shakes)) {
      return;
    }
    if (record) {
      recordUndo();
    }
    var sorted = new java.util.ArrayList<>(items);
    sorted.sort((a, b) -> Long.compare(a.timeMs(), b.timeMs()));
    shakes = java.util.List.copyOf(sorted);
    if (record) {
      changed();
    }
  }

  /** Adds a shake preset at a replay time, undoable. */
  public static void addShake(io.github.thexykril.reizo.core.camera.ShakeHit hit) {
    var next = new java.util.ArrayList<>(shakes);
    next.removeIf(h -> h.timeMs() == hit.timeMs());
    next.add(hit);
    setShakes(next, true);
  }

  /**
   * Adds impact shakes at the recording player's hits, damage and death (ADR 0038), replacing the
   * impacts that are there; explosions and footsteps stay. Returns how many it added.
   */
  public static int autoShakes() {
    var found =
        io.github.thexykril.reizo.core.camera.ShakeHit.fromHighlights(ReplayPlayback.highlights());
    var next = new java.util.ArrayList<>(shakes);
    next.removeIf(h -> h.kind() == io.github.thexykril.reizo.core.camera.ShakeHit.Kind.IMPACT);
    next.addAll(found);
    setShakes(next, true);
    return found.size();
  }

  /** Whether explosions near the camera shake it (ADR 0038). */
  public static boolean shakeOnExplosions() {
    return project != null && project.shakeOnExplosions;
  }

  /** What game sounds do in slowed or sped-up clips (ADR 0042). */
  public static io.github.thexykril.reizo.core.timeline.SpeedSound speedSound() {
    return project == null
        ? io.github.thexykril.reizo.core.timeline.SpeedSound.AUTO
        : io.github.thexykril.reizo.core.timeline.SpeedSound.parse(project.speedSound);
  }

  /** Sets what game sounds do in slowed or sped-up clips, and saves. */
  public static void setSpeedSound(io.github.thexykril.reizo.core.timeline.SpeedSound mode) {
    if (project != null && speedSound() != mode) {
      project.speedSound = mode.name();
      save();
    }
  }

  /** Turns the explosion shake on or off, and saves. */
  public static void setShakeOnExplosions(boolean on) {
    if (project != null && project.shakeOnExplosions != on) {
      project.shakeOnExplosions = on;
      save();
    }
  }

  /** A stand-in shot for the gaps between shots, which the camera path films when it has keys. */
  private static final io.github.thexykril.reizo.core.camera.CameraShot GAP_PATH =
      io.github.thexykril.reizo.core.camera.CameraShot.path(0, 1);

  /**
   * The shot that films the camera now, or null when the live camera does: the camera track is not
   * playing, or the current time is in a gap and there is no camera path.
   */
  public static io.github.thexykril.reizo.core.camera.CameraShot shotNow() {
    ReplayServer server = ReplayPlayback.current();
    return server == null ? null : shotAt(server, server.replayTimeMs());
  }

  /**
   * The shot that films replay time {@code timeMs} in the world shown now, or null for the live
   * camera (see {@link #shotNow()}).
   */
  public static io.github.thexykril.reizo.core.camera.CameraShot shotAt(
      ReplayServer server, long timeMs) {
    if (server == null || !pathPlaying) {
      return null;
    }
    var shot = shots.at(timeMs);
    CameraPath here = pathHere(server);
    if (shot != null
        && (shot.kind() != io.github.thexykril.reizo.core.camera.CameraShot.Kind.PATH
            || !here.isEmpty())) {
      return shot;
    }
    // The path keeps to the world its keyframes were set in: in another world it would fly at
    // the same coordinates through a different place, so the live camera films there instead.
    return here.isEmpty() ? null : gapShot(here, timeMs);
  }

  /** The pose the camera path gives at a replay time in the world shown now, or null. */
  public static CameraKeyframe pathAt(ReplayServer server, long timeMs) {
    CameraPath here = pathHere(server);
    return here.isEmpty() ? null : PathAim.apply(here, here.sample(timeMs), timeMs);
  }

  /**
   * The stretch between shots that the camera path films, as a stand-in shot. It glides into the
   * next shot by the smooth-out of the keyframe whose stretch it ends in (ADR 0026).
   */
  private static io.github.thexykril.reizo.core.camera.CameraShot gapShot(
      CameraPath here, long timeMs) {
    if (shots.isEmpty()) {
      return GAP_PATH;
    }
    long start = 0;
    long end = Long.MAX_VALUE;
    for (var s : shots.shots()) {
      if (s.endMs() <= timeMs) {
        start = Math.max(start, s.endMs());
      } else if (s.startMs() > timeMs) {
        end = Math.min(end, s.startMs());
      }
    }
    if (end <= start) {
      return GAP_PATH;
    }
    CameraKeyframe last = end == Long.MAX_VALUE ? null : here.stretchAt(end - 1);
    return new io.github.thexykril.reizo.core.camera.CameraShot(
        start,
        end == Long.MAX_VALUE ? Long.MAX_VALUE / 2 : end,
        io.github.thexykril.reizo.core.camera.CameraShot.Kind.PATH,
        "",
        "",
        last == null ? 0 : last.smoothOutMs());
  }

  /** Sets how long the camera glides off the path into the next shot, at a keyframe. */
  public static boolean setKeyframeSmoothOut(long timeMs, long ms) {
    CameraKeyframe k = nearest(timeMs, 0);
    if (k == null || k.smoothOutMs() == ms) {
      return false;
    }
    recordUndo();
    path.setSmoothOut(k.timeMs(), ms);
    changed();
    return true;
  }

  /** The camera path's keyframes in the world shown now. */
  static CameraPath pathHere(ReplayServer server) {
    long[] world = server.worldAround(server.replayTimeMs());
    return path.within(world[0], world[1]);
  }

  /**
   * Adds a keyframe at the current replay time from the current camera, replacing one within the
   * tolerance. Returns the keyframe, or null when no replay is playing.
   */
  public static CameraKeyframe addKeyframe(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    Entity camera = mc.getCameraEntity();
    if (server == null || camera == null || project == null) {
      return null;
    }
    long t = Math.min(server.replayTimeMs(), server.script().durationMs());
    recordUndo();
    CameraKeyframe near = path.removeNearest(t, KEYFRAME_TOLERANCE_MS);
    long at = near != null ? near.timeMs() : t;
    CameraKeyframe k =
        new CameraKeyframe(
            at,
            camera.getX(),
            camera.getEyeY(),
            camera.getZ(),
            camera.getYRot(),
            camera.getXRot(),
            freeRoll,
            Float.isNaN(freeFov) ? mc.options.fov().get().floatValue() : freeFov);
    path.put(k);
    save();
    return k;
  }

  /**
   * Replaces a keyframe's pose from the editor's fields. With {@code record} false it saves without
   * a new undo step: for the steps of one drag on a field.
   */
  public static void updateKeyframe(CameraKeyframe k, boolean record) {
    if (record) {
      recordUndo();
    }
    path.put(k);
    save();
  }

  /** Puts a keyframe as given (tests, future editor UI). */
  public static void putKeyframe(CameraKeyframe k) {
    recordUndo();
    path.put(k);
    save();
  }

  /** Removes the keyframe nearest to the current time. Returns it, or null. */
  public static CameraKeyframe removeNearestKeyframe() {
    ReplayServer server = ReplayPlayback.current();
    if (server == null) {
      return null;
    }
    CameraKeyframe near = nearest(server.replayTimeMs(), KEYFRAME_TOLERANCE_MS);
    if (near == null) {
      return null;
    }
    recordUndo();
    path.remove(near.timeMs());
    changed();
    return near;
  }

  /** Cycles interpolation, then easing: catmull-rom, linear, each with and without easing. */
  public static String cycleSmoothing() {
    recordUndo();
    if (path.easing() == CameraPath.Easing.LINEAR) {
      path.setEasing(CameraPath.Easing.EASE_IN_OUT);
    } else {
      path.setEasing(CameraPath.Easing.LINEAR);
      path.setInterpolation(
          path.interpolation() == CameraPath.Interpolation.CATMULL_ROM
              ? CameraPath.Interpolation.LINEAR
              : CameraPath.Interpolation.CATMULL_ROM);
    }
    save();
    return path.interpolation().name().toLowerCase(java.util.Locale.ROOT)
        + (path.easing() == CameraPath.Easing.EASE_IN_OUT ? " + ease" : "");
  }

  /**
   * The camera pose the path gives right now, or null when the path does not drive the camera (no
   * replay, path off, or a camera mode other than free).
   */
  public static CameraKeyframe cameraNow() {
    ReplayServer server = ReplayPlayback.current();
    if (server == null
        || !pathPlaying
        || path.isEmpty()
        || ReplayCamera.mode() != ReplayCamera.Mode.FREE) {
      return null;
    }
    // A player's shot whose player is not there yet falls back to the path rather than to
    // wherever the free camera was left; only the keyframes of the world shown now count.
    CameraPath here = pathHere(server);
    long now = server.replayTimeMs();
    return PathAim.apply(here, here.sample(now), now);
  }

  /**
   * How far the player the playing path aims at is from the camera (the focus pull, ADR 0031); 0
   * when the path does not drive the camera or aims at no one.
   */
  public static float aimFocusNow() {
    CameraKeyframe k = cameraNow();
    ReplayServer server = ReplayPlayback.current();
    if (k == null || server == null) {
      return 0;
    }
    return PathAim.distance(pathHere(server), k, server.replayTimeMs());
  }

  /** Roll of the free camera in degrees (0 = level). */
  public static float freeRoll() {
    return freeRoll;
  }

  /** FOV of the free camera, or NaN for the FOV setting. */
  public static float freeFov() {
    return freeFov;
  }

  /** Rolls the free camera by some degrees, wrapped to -180..180. */
  public static void rollBy(float degrees) {
    float r = freeRoll + degrees;
    r = ((r + 180) % 360 + 360) % 360 - 180;
    freeRoll = r;
  }

  /** Widens (positive) or narrows the free camera's FOV, starting from the FOV setting. */
  public static void zoomBy(float degrees, float settingFov) {
    float base = Float.isNaN(freeFov) ? settingFov : freeFov;
    freeFov = Math.max(MIN_FOV, Math.min(MAX_FOV, base + degrees));
  }

  /** Levels the free camera and returns it to the FOV setting. */
  public static void resetFreeCamera() {
    freeRoll = 0;
    freeFov = Float.NaN;
  }

  /**
   * Roll in degrees to apply to the camera this frame: the path's while it plays, else the free
   * camera's in free mode, else NaN (leave the camera alone).
   */
  public static float rollNow() {
    CameraKeyframe k = cameraNow();
    if (k != null) {
      return k.roll();
    }
    return freeCameraActive() && freeRoll != 0 ? freeRoll : Float.NaN;
  }

  /** FOV to apply this frame, or NaN for the normal FOV. Same rules as {@link #rollNow()}. */
  public static float fovNow() {
    CameraKeyframe k = cameraNow();
    if (k != null) {
      return k.fov();
    }
    return freeCameraActive() ? freeFov : Float.NaN;
  }

  private static boolean freeCameraActive() {
    ReplayServer server = ReplayPlayback.current();
    return server != null && !server.isManual() && ReplayCamera.mode() == ReplayCamera.Mode.FREE;
  }

  /** Keeps the camera player (and so chunk loading and culling) where the path camera is. */
  static void tick(Minecraft mc) {
    CameraKeyframe k = cameraNow();
    if (k != null && mc.player != null) {
      mc.player.setPos(k.x(), k.y() - mc.player.getEyeHeight(), k.z());
      mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
      mc.player.setYRot(k.yaw());
      mc.player.setXRot(k.pitch());
    }
  }

  /** The keyframe nearest to a time within a tolerance, or null. */
  public static CameraKeyframe nearest(long timeMs, long toleranceMs) {
    CameraKeyframe best = null;
    for (CameraKeyframe k : path.keyframes()) {
      long d = Math.abs(k.timeMs() - timeMs);
      if (d <= toleranceMs && (best == null || d < Math.abs(best.timeMs() - timeMs))) {
        best = k;
      }
    }
    return best;
  }

  /** Everything the timeline edits, as an immutable snapshot. */
  public static TimelineState state() {
    return project == null
        ? TimelineState.of(
            path, effects, settings, -1, -1, sequence, music, titles, shots, shakes)
        : TimelineState.of(
            path,
            effects,
            settings,
            project.inMs,
            project.outMs,
            sequence,
            music,
            titles,
            shots,
            shakes);
  }

  /**
   * Records the current state for undo. Call once before a change (for a drag: once when it
   * starts), then {@link #changed()} after it.
   */
  public static void recordUndo() {
    history.record(state());
  }

  /** Saves after a change made directly on {@link #path()} or the project. */
  public static void changed() {
    if (!hasCameraTrack()) {
      pathPlaying = false;
    }
    save();
  }

  public static boolean undo() {
    return restore(history.undo(state()));
  }

  public static boolean redo() {
    return restore(history.redo(state()));
  }

  public static boolean canUndo() {
    return history.canUndo();
  }

  public static boolean canRedo() {
    return history.canRedo();
  }

  private static boolean restore(TimelineState s) {
    if (s == null) {
      return false;
    }
    s.applyTo(path);
    s.applyTo(effects);
    s.applyTo(settings);
    if (project != null) {
      project.setSettings(settings);
      project.inMs = s.inMs();
      project.outMs = s.outMs();
      project.setEffects(effects);
    }
    sequence = s.clips();
    music = s.music();
    titles = s.titles();
    shots = s.shots();
    shakes = s.shakes();
    changed();
    return true;
  }

  /** Start of the export region, or -1 for the start of the recording. */
  public static long inMs() {
    return project == null ? -1 : project.inMs;
  }

  /** End of the export region, or -1 for the end of the recording. */
  public static long outMs() {
    return project == null ? -1 : project.outMs;
  }

  /**
   * Sets the export region's start (or end); -1 clears it. An end before the start (or a start
   * after the end) clears the other side, so the region is never inverted.
   */
  public static void setRegion(boolean start, long timeMs) {
    if (project == null) {
      return;
    }
    recordUndo();
    if (start) {
      project.inMs = timeMs;
      if (timeMs >= 0 && project.outMs >= 0 && project.outMs <= timeMs) {
        project.outMs = -1;
      }
    } else {
      project.outMs = timeMs;
      if (timeMs >= 0 && project.inMs >= 0 && project.inMs >= timeMs) {
        project.inMs = -1;
      }
    }
    changed();
  }

  // --- Clips (ADR 0016) ---------------------------------------------------------------------

  /** The clips in play order; empty when the project plays its In/Out range. */
  public static io.github.thexykril.reizo.core.timeline.Sequence sequence() {
    return sequence;
  }

  /**
   * Applies a clip edit, undoable. The first edit starts from one clip over the In/Out range (or
   * the whole replay).
   */
  public static boolean editClips(
      java.util.function.UnaryOperator<io.github.thexykril.reizo.core.timeline.Sequence> edit) {
    return editClips(edit, true);
  }

  /**
   * Applies a clip edit. With {@code record} false it neither records undo nor saves: for the moves
   * of a drag, which records undo once when it starts and calls {@link #changed()} when it ends.
   */
  public static boolean editClips(
      java.util.function.UnaryOperator<io.github.thexykril.reizo.core.timeline.Sequence> edit,
      boolean record) {
    ReplayServer server = ReplayPlayback.current();
    if (project == null || server == null) {
      return false;
    }
    io.github.thexykril.reizo.core.timeline.Sequence before = sequence;
    long duration = Math.max(1, server.script().durationMs());
    long in = project.inMs >= 0 ? Math.min(project.inMs, duration - 1) : 0;
    long out = project.outMs >= 0 ? Math.min(project.outMs, duration) : duration;
    io.github.thexykril.reizo.core.timeline.Sequence whole =
        io.github.thexykril.reizo.core.timeline.Sequence.of(in, Math.max(in + 1, out));
    io.github.thexykril.reizo.core.timeline.Sequence base = sequence.isEmpty() ? whole : sequence;
    io.github.thexykril.reizo.core.timeline.Sequence after = edit.apply(base);
    // Every clip plays the one speed curve (ADR 0043): a new or changed clip takes it too. Without
    // clips the speed keyframes stay on one clip over In/Out.
    var shared = pendingSpeed != null ? pendingSpeed : speedOf(before);
    if (after.isEmpty() && !shared.isNormal()) {
      after = whole;
    }
    after = after.withSpeed(shared);
    if (after.equals(before)) {
      return false;
    }
    if (record) {
      recordUndo();
    }
    sequence = after;
    playingClip = -1;
    seeksBefore = -1;
    BlendPreview.clear();
    if (record) {
      changed();
    }
    return true;
  }

  // --- Music (ADR 0018) ---------------------------------------------------------------------

  private static java.util.List<io.github.thexykril.reizo.core.audio.MusicItem> music =
      java.util.List.of();

  /** The imported music, in the order it was added. */
  public static java.util.List<io.github.thexykril.reizo.core.audio.MusicItem> music() {
    return music;
  }

  /**
   * Replaces the music, undoable. With {@code record} false it neither records undo nor saves:
   * for the moves of a drag.
   */
  public static void setMusic(
      java.util.List<io.github.thexykril.reizo.core.audio.MusicItem> items, boolean record) {
    if (project == null || items.equals(music)) {
      return;
    }
    if (record) {
      recordUndo();
    }
    music = java.util.List.copyOf(items);
    if (record) {
      changed();
    }
  }

  private static java.util.List<io.github.thexykril.reizo.core.timeline.Title> titles =
      java.util.List.of();

  /** The text titles over the video. */
  public static java.util.List<io.github.thexykril.reizo.core.timeline.Title> titles() {
    return titles;
  }

  /**
   * Replaces the titles, undoable. With {@code record} false it neither records undo nor saves:
   * for the steps of a drag or a slider.
   */
  public static void setTitles(
      java.util.List<io.github.thexykril.reizo.core.timeline.Title> items, boolean record) {
    if (project == null || items.equals(titles)) {
      return;
    }
    if (record) {
      recordUndo();
    }
    titles = java.util.List.copyOf(items);
    if (record) {
      changed();
    }
  }

  /** Sets the transition into clip {@code index}, undoable. Returns whether it changed. */
  public static boolean setTransition(
      int index, io.github.thexykril.reizo.core.timeline.Transition transition) {
    return editClips(s -> s.setTransition(index, transition));
  }

  /** Sets the curve and easing from the keyframe at {@code timeMs} to the next, undoable. */
  public static boolean setKeyframeMotion(
      long timeMs, CameraKeyframe.Curve curve, CameraKeyframe.Ease ease) {
    CameraKeyframe k = nearest(timeMs, 0);
    if (k == null || (k.curve() == curve && k.ease() == ease)) {
      return false;
    }
    recordUndo();
    path.setMotion(timeMs, curve, ease);
    changed();
    return true;
  }

  /** A speed curve being set; editClips gives it to every clip. */
  private static io.github.thexykril.reizo.core.timeline.SpeedCurve pendingSpeed;

  private static io.github.thexykril.reizo.core.timeline.SpeedCurve speedOf(
      io.github.thexykril.reizo.core.timeline.Sequence s) {
    return s.isEmpty() ? io.github.thexykril.reizo.core.timeline.SpeedCurve.NORMAL : s.clip(0).speed();
  }

  /**
   * The speed keyframes (ADR 0043): one curve in replay time, shared by all clips. Normal speed
   * when there are none.
   */
  public static io.github.thexykril.reizo.core.timeline.SpeedCurve speed() {
    return speedOf(sequence);
  }

  /**
   * Sets the speed keyframes. With {@code record} it records undo and saves; without, for the
   * moves of a drag, it does neither (call {@link #changed()} when the drag ends).
   */
  public static boolean setSpeed(
      io.github.thexykril.reizo.core.timeline.SpeedCurve speed, boolean record) {
    pendingSpeed = speed;
    try {
      return editClips(s -> s, record);
    } finally {
      pendingSpeed = null;
    }
  }

  /** Plays clip {@code index} at another speed (ADR 0029): now the whole replay's curve. */
  public static boolean setClipSpeed(int index, io.github.thexykril.reizo.core.timeline.SpeedCurve speed, boolean record) {
    boolean done = setSpeed(speed, record);
    if (done && !record) {
      changed();
    }
    return done;
  }

  /** Sets the path's timing (per keyframe, or even speed; ADR 0028), undoable. */
  public static void setPathTiming(CameraPath.Easing easing) {
    if (path.easing() == easing) {
      return;
    }
    recordUndo();
    path.setEasing(easing);
    changed();
  }

  /** Aims the camera at a player from the keyframe at {@code timeMs} on (ADR 0028), undoable. */
  public static boolean setKeyframeAim(long timeMs, String aim, String name) {
    CameraKeyframe k = nearest(timeMs, 0);
    if (k == null || k.aim().equals(aim)) {
      return false;
    }
    recordUndo();
    path.put(k.withAim(aim, name));
    changed();
    return true;
  }

  /**
   * Sets the hand-held shake at the keyframe at {@code timeMs}; {@code record} starts an undo step
   * (the first step of a slider drag).
   */
  public static boolean setKeyframeShake(long timeMs, float shake, boolean record) {
    CameraKeyframe k = nearest(timeMs, 0);
    if (k == null) {
      return false;
    }
    if (record) {
      recordUndo();
    }
    path.put(k.withShake(shake));
    changed();
    return true;
  }

  /**
   * Puts a ready-made camera move round {@code player} on the path from the current time (ADR
   * 0028): replaces the keyframes in its time, puts a path shot over it when the camera track has
   * shots, and turns the preview on. Undoable as one step. Returns the move's keyframes, or an empty
   * list when there is no replay.
   */
  public static java.util.List<CameraKeyframe> addMove(
      Minecraft mc, io.github.thexykril.reizo.core.camera.CameraMoves.Move move, Entity player) {
    ReplayServer server = ReplayPlayback.current();
    Entity camera = mc.getCameraEntity();
    double[] pose = io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc);
    if (server == null || project == null || player == null || pose == null) {
      return java.util.List.of();
    }
    long duration = server.script().durationMs();
    long start = Math.min(server.replayTimeMs(), duration);
    long length = Math.min(move.defaultMs, Math.max(500, duration - start));
    String aim =
        ReplayCamera.isRecordedPlayer(mc, player)
            ? CameraKeyframe.AIM_RECORDED
            : player.getUUID().toString();
    float fov = Float.isNaN(freeFov) ? mc.options.fov().get().floatValue() : freeFov;
    // From a player's view the camera is in their head: start the move from behind them instead.
    double[] from = {pose[0], pose[1], pose[2]};
    if (camera == player && ReplayCamera.mode() == ReplayCamera.Mode.POV) {
      double r = Math.toRadians(player.getYRot());
      from = new double[] {player.getX() + Math.sin(r) * 5, player.getEyeY() + 1.5, player.getZ() - Math.cos(r) * 5};
    }
    var keys =
        io.github.thexykril.reizo.core.camera.CameraMoves.make(
            move,
            new double[] {player.getX(), player.getEyeY(), player.getZ()},
            player.getYRot(),
            from,
            fov,
            start,
            length,
            aim,
            player.getName().getString());
    recordUndo();
    for (CameraKeyframe k : java.util.List.copyOf(path.keyframes())) {
      if (k.timeMs() >= start && k.timeMs() <= start + length) {
        path.remove(k.timeMs());
      }
    }
    for (CameraKeyframe k : keys) {
      path.put(k);
    }
    if (!shots.isEmpty()) {
      shots = shots.place(io.github.thexykril.reizo.core.camera.CameraShot.path(start, start + length));
    }
    // The move is filmed by the path: the live camera leaves the player so the preview shows it.
    ReplayCamera.set(mc, ReplayCamera.Mode.FREE);
    pathPlaying = true;
    changed();
    return keys;
  }

  /**
   * The video time on screen now: during an export the part's own clock (it may run past its clip
   * for a transition), else the replay time mapped through the clips; -1 when the replay shows a
   * moment that was cut out.
   */
  public static long videoNow() {
    long exported = io.github.thexykril.reizo.fabric.export.ExportControls.videoTimeNow();
    if (exported >= 0) {
      return exported;
    }
    ReplayServer server = ReplayPlayback.current();
    if (server == null) {
      return -1;
    }
    long replay = server.replayTimeMs();
    long video = sequence.isEmpty() ? replay : sequence.toVideo(replay);
    var hold = holdNow();
    return video >= 0 && hold != null
        ? video + Math.round(hold.progress() * hold.point().holdMs())
        : video;
  }

  /**
   * Adds a caption for each chat message (ADR 0040) in the short-video caption look, at the moment
   * it arrived; with {@code all} false only what players said. Messages in cut-out parts are
   * skipped, and captions already there are not added again. Undoable; returns how many it added.
   */
  public static int captionsFromChat(boolean all) {
    if (project == null) {
      return 0;
    }
    java.util.List<io.github.thexykril.reizo.core.timeline.ChatCaptions.Message> messages =
        new java.util.ArrayList<>();
    for (ChatScan.Line l : ChatScan.lines(all)) {
      long video = sequence.isEmpty() ? l.replayMs() : sequence.toVideo(l.replayMs());
      if (video < 0
          || (sequence.isEmpty()
              && ((project.inMs >= 0 && l.replayMs() < project.inMs)
                  || (project.outMs >= 0 && l.replayMs() > project.outMs)))) {
        continue;
      }
      messages.add(
          new io.github.thexykril.reizo.core.timeline.ChatCaptions.Message(
              video, l.sender(), l.message()));
    }
    var made =
        io.github.thexykril.reizo.core.timeline.ChatCaptions.of(
            messages, io.github.thexykril.reizo.core.timeline.Title.Preset.CAPTION_SHORT);
    var next = io.github.thexykril.reizo.core.timeline.ChatCaptions.merge(titles, made);
    int added = next.size() - titles.size();
    if (added > 0) {
      setTitles(next, true);
    }
    return added;
  }

  // --- Freeze frames (ADR 0039) ---------------------------------------------------------------

  /** The freeze frame holding the preview: its point, when it started (nanoTime), or null. */
  private static io.github.thexykril.reizo.core.timeline.SpeedCurve.Point holding;

  private static long holdingSince;

  /** A freeze frame the playhead was put into while paused, and how far in; or null. */
  private static io.github.thexykril.reizo.core.timeline.SpeedCurve.HoldAt parkedHold;

  /** Replay time last frame, to see the playhead pass a freeze frame. */
  private static long lastReplayMs = -1;

  private static int lastSeeks = -1;

  /**
   * The freeze frame on screen now and how far into it: in an export from the render's video time,
   * in the preview from how long it has held. Null when the picture moves.
   */
  public static io.github.thexykril.reizo.core.timeline.SpeedCurve.HoldAt holdNow() {
    if (io.github.thexykril.reizo.fabric.export.ExportSession.isExporting()) {
      return io.github.thexykril.reizo.fabric.export.ExportControls.holdNow();
    }
    var p = holding;
    if (p != null) {
      ReplayServer server = ReplayPlayback.current();
      double speed = server == null ? 1 : Math.max(0.05, server.userSpeed());
      double into = (System.nanoTime() - holdingSince) / 1e6 * speed;
      return new io.github.thexykril.reizo.core.timeline.SpeedCurve.HoldAt(
          p, Math.min(1, into / p.holdMs()));
    }
    return parkedHold;
  }

  /**
   * Holds the preview on a freeze frame the playhead just passed, for its length, then plays on.
   * Called every frame from {@link #applyClipSpeed}.
   */
  private static void followHolds(ReplayServer server) {
    long now = server.replayTimeMs();
    int seeks = server.seeksDone();
    boolean seeked = seeks != lastSeeks;
    lastSeeks = seeks;
    if (holding != null) {
      var h = holdNow();
      if (!server.isHeld() || seeked || h == null || h.progress() >= 1) {
        holding = null;
        server.setHeld(false);
      }
      lastReplayMs = now;
      return;
    }
    long last = lastReplayMs;
    lastReplayMs = now;
    if (seeked || server.isManual() || !server.clock().isRunning() || sequence.isEmpty()) {
      return;
    }
    if (last >= 0 && now > last) {
      parkedHold = null;
    }
    int clip = sequence.clipOfReplay(now);
    if (clip < 0 || last < 0 || now <= last || now - last > 1000) {
      return;
    }
    for (var p : sequence.clip(clip).speed().holds()) {
      if (p.replayMs() > last && p.replayMs() <= now) {
        holding = p;
        holdingSince = System.nanoTime();
        server.setHeld(true);
        return;
      }
    }
  }

  /** Remembers a freeze frame the playhead was put into at {@code videoMs}, for the preview. */
  private static void parkInHold(long videoMs) {
    parkedHold = null;
    if (sequence.isEmpty()) {
      return;
    }
    int i = sequence.indexAt(videoMs);
    if (i < 0) {
      return;
    }
    var c = sequence.clip(i);
    parkedHold = c.speed().holdAt(c.inMs(), videoMs - sequence.startOf(i));
  }

  /**
   * Adds (or replaces) a freeze frame at a replay time, undoable. Clips are made from the In/Out
   * range when there are none.
   */
  public static boolean setFreeze(
      long replayMs, io.github.thexykril.reizo.core.timeline.SpeedCurve.Hold hold) {
    int index = sequence.isEmpty() ? 0 : sequence.clipOfReplay(replayMs);
    if (index < 0) {
      return false;
    }
    // Freeze frames sit on the shared speed curve (ADR 0043).
    return setSpeed(speed().withHold(replayMs, hold), true);
  }

  /** The freeze frame at a replay time (within {@code reachMs}), or null. */
  public static io.github.thexykril.reizo.core.timeline.SpeedCurve.Point freezeNear(
      long replayMs, long reachMs) {
    if (sequence.isEmpty()) {
      return null;
    }
    int i = sequence.clipOfReplay(replayMs);
    if (i < 0) {
      return null;
    }
    io.github.thexykril.reizo.core.timeline.SpeedCurve.Point best = null;
    for (var p : sequence.clip(i).speed().holds()) {
      if (Math.abs(p.replayMs() - replayMs) <= reachMs
          && (best == null
              || Math.abs(p.replayMs() - replayMs) < Math.abs(best.replayMs() - replayMs))) {
        best = p;
      }
    }
    return best;
  }

  /**
   * The beats of all music on the video, in video time, ascending (ADR 0033); empty while files
   * are read or without music.
   */
  public static long[] musicBeats() {
    java.util.List<Long> all = new java.util.ArrayList<>();
    for (var m : music()) {
      var info = io.github.thexykril.reizo.fabric.export.MusicFiles.info(m.path());
      if (info == null || info.lengthMs() <= 0 || info.beats().isEmpty()) {
        continue;
      }
      for (long b :
          io.github.thexykril.reizo.core.timeline.BeatCuts.inVideo(
              info.beats().beatsMs(), m.startMs(), m.trimMs(), m.playedMs(info.lengthMs()))) {
        all.add(b);
      }
    }
    return all.stream().mapToLong(Long::longValue).sorted().distinct().toArray();
  }

  /**
   * The tempo of the first music item with a beat, in beats per minute; 0 for none.
   */
  public static double musicBpm() {
    for (var m : music()) {
      var info = io.github.thexykril.reizo.fabric.export.MusicFiles.info(m.path());
      if (info != null && info.beats().bpm() > 0) {
        return info.beats().bpm();
      }
    }
    return 0;
  }

  /**
   * Moves the cuts between clips onto the music's beats (within half a beat), as one undo step.
   * Returns whether anything moved.
   */
  public static boolean cutToBeat() {
    long[] beats = musicBeats();
    ReplayServer server = ReplayPlayback.current();
    if (beats.length == 0 || server == null || sequence.size() < 2) {
      return false;
    }
    double bpm = musicBpm();
    long reach = bpm > 0 ? Math.round(30_000 / bpm) : 250;
    long duration = server.script().durationMs();
    return editClips(
        s -> io.github.thexykril.reizo.core.timeline.BeatCuts.snapCuts(s, beats, reach, duration));
  }

  /**
   * Replaces the clips with a first cut of the recording's highlights, about {@code targetMs} of
   * video, with its cuts on the music's beat when there is music (ADR 0034). One undo step.
   * Returns the number of clips, or 0 when nothing changed.
   */
  public static int autoEdit(long targetMs) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || project == null) {
      return 0;
    }
    long start = server.script().startMs();
    long duration = server.script().durationMs();
    var clips =
        io.github.thexykril.reizo.core.timeline.AutoEdit.plan(
            ReplayPlayback.highlights(), start, duration, targetMs);
    if (clips.isEmpty()) {
      return 0;
    }
    long[] beats = musicBeats();
    double bpm = musicBpm();
    long reach = bpm > 0 ? Math.round(30_000 / bpm) : 250;
    boolean changed =
        editClips(
            s -> {
              var cut = io.github.thexykril.reizo.core.timeline.Sequence.of(clips);
              return beats.length == 0
                  ? cut
                  : io.github.thexykril.reizo.core.timeline.BeatCuts.snapCuts(
                      cut, beats, reach, duration);
            });
    return changed ? clips.size() : 0;
  }

  /** Removes all clips: the project plays its In/Out range again. */
  public static void clearClips() {
    if (!sequence.isEmpty()) {
      var kept = speed();
      if (!kept.isNormal()) {
        // Speed keyframes (ADR 0043) live on the clips: keep them on one clip over In/Out.
        editClips(s -> io.github.thexykril.reizo.core.timeline.Sequence.empty());
        return;
      }
      recordUndo();
      sequence = io.github.thexykril.reizo.core.timeline.Sequence.empty();
      changed();
    }
  }

  /** Seeks to a video time (a replay time when there are no clips). */
  public static void seekVideo(long videoMs) {
    if (sequence.isEmpty()) {
      ReplayPlayback.seekTo(videoMs);
      return;
    }
    playingClip = sequence.indexAt(videoMs);
    seekClip(sequence.toReplay(videoMs));
    parkInHold(videoMs);
  }

  /**
   * Keeps playback in clip order: at the end of a clip it jumps to the next clip's start, and it
   * stops at the end of the last clip. Called every client tick.
   */
  /**
   * Plays the clip under the playhead at its speed (ADR 0029), every frame so ramps stay smooth
   * even while slow motion makes ticks rare. Exports step time themselves.
   */
  static void applyClipSpeed(ReplayServer server) {
    followHolds(server);
    int speedClip = sequence.isEmpty() ? -1 : sequence.clipOfReplay(server.replayTimeMs());
    server.setRamp(
        speedClip < 0 || server.isManual()
            ? 1
            : sequence.clip(speedClip).speed().speedAt(server.replayTimeMs()));
  }

  static void followClips(ReplayServer server) {
    applyClipSpeed(server);
    if (sequence.isEmpty() || server.isManual() || server.isReconfiguring()) {
      return;
    }
    if (seeksBefore >= 0) {
      if (server.seeksDone() <= seeksBefore) {
        return;
      }
      seeksBefore = -1;
    }
    long now = server.replayTimeMs();
    int at = sequence.clipOfReplay(now);
    if (playingClip < 0 || playingClip >= sequence.size()) {
      playingClip = at >= 0 ? at : 0;
      if (at < 0) {
        seekClip(sequence.clip(0).inMs());
        return;
      }
    }
    var clip = sequence.clip(playingClip);
    if (now < clip.inMs() - 250 || now > clip.outMs() + 1000) {
      // Seeked elsewhere (keys, markers): follow the clip that shows that moment, if any.
      if (at >= 0) {
        playingClip = at;
        return;
      }
      int next = firstClipAfter(now);
      playingClip = next;
      seekClip(sequence.clip(next).inMs());
      return;
    }
    if (now >= clip.outMs() && server.clock().isRunning()) {
      if (playingClip + 1 < sequence.size()) {
        playingClip++;
        var next = sequence.clip(playingClip);
        // A clip that starts where the last one ended (a split) plays straight on: seeking a few
        // ms back would rebuild the world and the picture would jump, then race to catch up.
        if (next.inMs() <= now && now < next.outMs() && now - next.inMs() <= 1000) {
          return;
        }
        if (next.inMs() > now && next.inMs() - now <= 50) {
          return; // a hair later: playback reaches it on its own
        }
        seekClip(next.inMs());
      } else {
        server.setPaused(true);
        seekClip(clip.outMs());
      }
    }
  }

  private static void seekClip(long replayMs) {
    ReplayServer server = ReplayPlayback.current();
    if (server != null) {
      seeksBefore = server.seeksDone();
    }
    ReplayPlayback.seekTo(replayMs);
  }

  /** The clip (in play order) whose replay range starts first after {@code replayMs}. */
  private static int firstClipAfter(long replayMs) {
    int best = 0;
    long bestIn = Long.MAX_VALUE;
    for (int i = 0; i < sequence.size(); i++) {
      long in = sequence.clip(i).inMs();
      if (in >= replayMs && in < bestIn) {
        bestIn = in;
        best = i;
      }
    }
    return best;
  }

  /** Sets the style of the live follow camera and of new follow shots (ADR 0028), and saves. */
  public static void setDefaultFollow(io.github.thexykril.reizo.core.camera.FollowStyle style) {
    if (project != null) {
      project.setDefaultFollow(style);
      save();
    }
  }

  private static void save() {
    if (project == null || store == null) {
      return;
    }
    project.setCameraPath(path);
    project.setSequence(sequence);
    project.setMusic(music);
    project.setTitles(titles);
    project.setCameraShots(shots);
    project.setShakes(shakes);
    try {
      store.save(project, System.currentTimeMillis());
    } catch (IOException e) {
      LOGGER.warn("Could not save project {}", project.id, e);
    }
  }
}
