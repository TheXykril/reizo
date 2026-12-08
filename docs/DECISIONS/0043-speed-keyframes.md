# 0043: Speed keyframes on their own lane

Status: Proposed (2026-12-08).

## Context

Clip speed (ADR 0029) was a property of a clip: to slow one moment, the replay had to be split
and the middle clip set to a speed. The owner expected slow motion and time-lapse to work with
keyframes, like the camera, look and world lanes. Playing such a split also jumped: at a clip's
end the editor sought to the next clip's start even when it started where the last one ended,
and that seek, a few milliseconds back, rebuilt the world, so the picture jumped and then raced
to catch up.

## Decision

- **One curve.** The speed keyframes are one `SpeedCurve` (points in replay time, straight-line
  ramps between them, freeze frames on its points) shared by every clip. The format is unchanged:
  every clip saves the same curve, so older builds still read new projects.
  `ReplayEditor.speed()` / `setSpeed(curve, record)`; `editClips` gives every clip the curve, so
  splits, auto-edit and new clips keep it. Freeze frames are set on the shared curve.
- **Old projects.** `Sequence.sharedSpeed()` turns per-clip speeds into one curve that plays the
  same: a keyframe at each speed clip's first and last millisecond, its ramp points between, and
  points that change nothing left out. Applied when a project opens.
- **Speed lane.** Between World and Music. The speed is drawn as a line on a doubling scale
  (0.05x at the bottom, 50x at the top, 1x marked), with keyframes as diamonds on it. Click selects
  (and seeks), drag sideways moves a keyframe in time (through the mapping the drag started with,
  since the video's timing moves with the curve), up and down changes its speed (snaps to round
  speeds; Alt for none), double-click adds one at that height, Delete or the menu removes it. The
  lane's header button adds one at the playhead.
- **Speed group.** Edits the selected keyframe, else the one at the playhead; a preset or the
  slider with neither adds one at the playhead. "Slow-mo here" adds a ramp down and back up round
  the playhead; "Clear speed keyframes" removes them all. Clips no longer show a speed tag.
- **No seek between follow-on clips.** At a clip's end, when the next clip starts within a second
  before the playhead or 50 ms after it, playback goes straight on.

## Consequences

- One moment of the replay has one speed, even if two clips show it.
- Removing a keyframe that also holds a freeze frame keeps the freeze frame.
