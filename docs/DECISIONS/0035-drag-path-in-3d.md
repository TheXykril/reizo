# 0035: Drag the camera path in 3D

Status: Proposed (2026-12-06). The owner accepted "drag the path in 3D".

## Decision

- With the camera path shown, a left press on a keyframe's camera gizmo in the editor's viewer
  (within 14 picture pixels of its eye) grabs it and selects it on the timeline. Dragging moves it
  along the ground at its own height; with Shift held at the press, up and down only (on the
  upright plane through it that faces the camera). The grab point keeps its offset, so the
  keyframe does not jump. Only the position changes. One undo step per drag
  (`fabric/playback/PathDrag`, rays from `PlayerPicker.ray`).
- The dragged keyframe's gizmo is drawn in the accent colour.
- Right-press stays fly / player menu; left-press elsewhere in the viewer does what it did.

## Consequences

- No format change. Rotations are still set by flying the camera or typing values.
