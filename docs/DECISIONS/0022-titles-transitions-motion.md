# 0022: Titles, clip transitions and per-keyframe motion

Status: Proposed (2026-11-30). The owner asked for the editor to be finished to a "high budget"
standard overnight and to merge when CI is green; this records the calls made without them.

## Context

The approved mockup has a Titles track, transitions between clips and a per-keyframe "Motion"
section (curve and easing). Lunar Rewind has text overlays and per-keyframe interpolation; Flashback
has per-keyframe interpolation types. Reizo had one curve and easing for the whole camera path, hard
cuts only, and no text.

## Decision

- **Per-keyframe motion.** `CameraKeyframe` carries `curve` (PATH, SMOOTH, LINEAR, HOLD) and `ease`
  (PATH, NONE, IN, OUT, IN_OUT) for the move to the next keyframe. PATH uses the path's existing
  settings, so old projects play exactly as before. Saved as optional `curve`/`ease` strings on each
  stored keyframe (schema stays 1).
- **Titles live in video time**, like music (ADR 0018): they belong to the edit, not to a moment
  of the world. `core.timeline.Title` holds the words, timing, an anchor point as fractions of the
  picture, size as a fraction of the picture height, colour, style (plain, soft shadow, box),
  alignment, animation (fade, rise, type, pop) and fade length; four presets cover the usual cases.
  They are drawn by a HUD layer after the sleep overlay (`VideoOverlay`), which the game draws even
  with the HUD hidden, so the same code shows them in the editor's framed view and in exports. Text
  uses the bundled Inter through a second TrueType font definition rasterised large (`reizo:title`).
- **Transitions belong to the clip they lead into** (`Sequence.Clip.transition`). Two families:
  - *Dips* (to black or white) are centred on the cut and drawn by `VideoOverlay`: the editor shows
    exactly what the export gets, and the parts still join without re-encoding.
  - *Blends* (crossfade, wipe, slide, circle) need both clips at once. The export renders the clip
    before the cut on past its end by the blend's length (into the replay that follows it) and joins
    the parts with FFmpeg's `xfade`/`acrossfade`, re-encoding with the chosen encoder. The video keeps
    the clips' total length. The editor still plays a cut there (one world can't show two moments),
    and says so next to the setting.
- **Clip pictures** for the timeline are taken while the editor is open, once per second of replay
  time shown, right after the world is drawn (`ClipThumbnails`), and kept for the session only.

## Consequences

- Exports with a blend re-encode once more (a little slower, one generation of quality); exports
  with only cuts and dips are joined without re-encoding as before.
- A blend at the very end of the replay has nothing to run into and falls back to a cut.
- Filmstrips fill in as the replay is played or scrubbed; a fresh project shows empty clips until then.
- Effects and setting keyframes keep their single smooth interpolation; per-keyframe motion is camera only.

## Addendum (2026-12-01): editor preview of blends and background pictures

- Blends are previewed in the editor with a held frame: just before playback reaches a cut with
  a blend, the outgoing picture is read back once (`BlendPreview`) and the Compose editor mixes it
  over the live world in the framed viewer (alpha, clip rect, offset or an even-odd circle path).
  This needs no second world or render target and costs one read-back per cut. The export keeps
  FFmpeg's blend of both moving clips.
- Clip pictures for unplayed parts are made by stepping the replay while the editor is idle
  (`FilmstripFill`), behind a still of the viewer, and the playhead is put back. Any input stops
  it. Rejected: rendering a second world off screen (no such support in the client).
