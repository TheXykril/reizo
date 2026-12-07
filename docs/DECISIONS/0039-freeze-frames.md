# 0039: Freeze frames with zoom and highlight

Status: Proposed (2026-12-07). The owner asked for a freeze frame with zoom and highlight.

## Decision

- A freeze frame is a **hold** on a clip's speed curve (ADR 0029): `SpeedCurve.Point.hold`
  (length up to 30 s, zoom 1 to 4, highlight, subject). The video stops on the point's moment for
  the hold's length and then plays on. A point's own time maps to the start of the hold, so the
  hold counts in a clip when the point is inside it. Every mapping between video and replay time
  (clip lengths, titles, music, exports, the timeline) goes through the curve, so holds need no
  other changes. Speed edits keep a hold at their point; removing a hold drops a point that only
  held. Saved as `ClipRange.freezes`.
- **Export:** frames of a hold all show the same replay time (`ExportPlan` already maps video to
  replay time). The video time of a render, not the replay time, says how far into the hold it is
  (`ExportSession.videoMsOfRender`, `ExportControls.holdNow`).
- **Preview:** when playback passes a hold, the replay clock stops (`ReplayServer.setHeld`, not
  a pause: the play button still shows playing; a pause or seek ends it) for the hold's length at
  the viewer's speed. Seeking the video into a hold while paused shows that point of it.
- **Look** (`fabric/playback/FreezeFx`): over the first 22 % the camera zooms in (narrower field of
  view) and turns toward the subject, and back over the last 14 %. With highlight on, the image
  effect (`grade_body.glsl`, new `Spot` uniform) dims and greys everything outside a circle
  around the subject and draws a thin ring. The subject is the recording player (or the middle
  of the picture when they are not in it, or the camera is their eyes).
- UI: P (rebindable) or the video lane menu adds a 2 s freeze, zoomed 1.5x on the recording
  player with highlight; its menu sets length, zoom, highlight, subject, or removes it. Holds draw
  as icy blocks over the video lane.
