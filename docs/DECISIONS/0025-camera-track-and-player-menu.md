# 0025: Camera track, player menu and camera preview

Status: Proposed (2026-12-01). The owner asked for these camera controls and for PRs to be merged
once CI is green; this records the calls made without them.

## Context

The owner asked (2026-12-01) for:

- a right-click menu on players (follow, first-person view and so on) instead of the editor's
  Free/POV/Follow/Path buttons;
- Shift to leave a player's view for the free camera, as in vanilla spectator mode;
- the camera path to stop being a "camera mode": it is only there to check that the camera moves
  well;
- a way to say on the timeline which camera films each moment (path, follow, POV).

Reizo had one live camera mode for the whole replay, only for the recorded player, and "Path" as a
fourth mode. Exports used whatever mode was on when they started.

## Decision

- **Camera track.** `core.camera.CameraShot` (start, end, kind PATH/FOLLOW/POV, player UUID or
  empty for the recorded player, the player's name for labels) and `CameraShots`, an immutable track
  of shots that never overlap. Placing a shot cuts back, splits or drops what it covers; moves and
  trims stop at the neighbours. Shots live in **replay time**, like camera keyframes: a shot films a
  moment of the world, so it stays with that moment when clips are reordered. The timeline draws
  each shot once per clip it overlaps. Saved as the project's `shots` list (schema stays 1: older
  projects have none, unknown kinds read as PATH) and part of the undo state (`TimelineState`).
- **Which camera films a moment.** While the camera track plays (the editor's **Preview** toggle,
  the B key, and always during an export): the shot at that time decides; in a gap the camera path
  films it when it has keyframes, else the live camera. Without the preview, the live camera is what
  the viewer chose. `ReplayCamera.sync` applies this every tick and at the start of every frame, so
  cuts between shots land on the exact frame in exports.
- **Any player.** Follow and POV take a player by UUID (`ReplayCamera.find`), never the camera
  player (which may carry the recorded player's UUID). The recorded player's HUD and screens only
  show in POV of the recorded player.
- **Player menu.** Right-click in a replay (consumed before the game's own use-item handling, at
  the start of the client tick) picks the player under the crosshair with a box that grows with
  distance (`PlayerPicker`), up to 160 blocks; in the editor the cursor over the viewer is turned
  into a ray through the framed picture. The menu (Compose, OneConfig popup surface) offers Follow,
  First-person view, Hide/Show, and "add a Follow/First-person shot from here" (up to 10 s, stopping
  at the next shot). Right-click away from players still flies the editor camera.
- **Shift** (pressed, not held from before) leaves follow or POV for the free camera at the
  camera's current spot, unless the camera track drives the camera.
- **Viewer size.** The editor's timeline takes the height left once the viewer is as tall as its
  picture needs to fill the width beside the panel, within limits; the divider can be dragged
  (double-click to fit again) and the properties panel can be hidden.

## Consequences

- The Free/POV/Follow/Path chips are gone from the editor. `Editor.setView` stays for tests.
- A shot of a player who is not in the world at that moment shows the camera path (or the free
  camera when there is none) until they appear.
- Not done: per-shot transitions, follow distance per shot, a picture of the player's face in the
  menu.
