# 0030: Camera takes and live multicam

Status: Proposed (2026-12-06). The owner accepted "record a camera take" and "live multicam".

## Decision

- **Camera take** (`core.camera.CameraTake`, `fabric/playback/LiveDirector`). X (editor key, or
  the toolbar camera button) plays the replay from the playhead and records the camera on screen
  every frame: the free camera as it is flown, or whatever the live camera shows. X again, a pause
  or the end keeps it: samples are averaged over ±150 ms (angles the short way) and one keyframe is
  kept per 300 ms (first and last always), joined by the path's smooth curve. Keyframes in the
  take's time are replaced; a path shot covers it when the camera track has shots. One undo step.
- **Multicam.** M plays from the playhead; 1 cuts to the camera path, 2-9 to the players
  (recorded player first, then by name) following them, Shift+2-9 to their own view. Each cut
  places a shot from the playhead on; the open shot grows every frame to 250 ms past the playhead,
  so the camera shows it at once, and records over what was there. M again, a pause or the end
  closes it. Recorded as one undo step from when multicam was armed.
- Keys avoid movement keys (X, M, digits are hotbar keys, unused in the editor).

## Consequences

- No format change: takes are keyframes, cuts are shots.
- A take of a moving live camera (follow) becomes a fixed path; aim is not set on take keyframes.
