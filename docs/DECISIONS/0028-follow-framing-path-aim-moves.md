# 0028: Follow framing, path aim, even speed, shake and camera moves

Status: Proposed (2026-12-06). The owner asked for more control over the path camera, a smarter
follow camera and an easier editing flow, accepted the proposed list, and asked for PRs to be
merged once CI is green; this records the calls made without them.

## Context

The follow camera (ADR 0025/0026) had one fixed framing: 4.5 blocks behind, 0.8 above, a fixed
spring. The camera path could only turn by its keyframes' angles, so keeping a moving player in
the picture took many keyframes; its timing followed the keyframe spacing only.

## Decision

- **Follow styles.** `core.camera.FollowStyle`: framing (Behind, Shoulder left/right, Side, Front,
  High, Orbit), distance, height, smoothness, angle (orbit speed for Orbit) and hand-held shake.
  Each follow shot carries one (`CameraShot.follow`, saved as the shot's `follow` object, absent for
  the default). The live follow camera and new follow shots use the project's `followStyle`. Edited
  in the shot's inspector; with nothing selected the inspector shows the shot under the playhead,
  or the live follow camera's style.
- **Smarter rig.** `FollowRig` pulls back up to 1.7x at speed (sprint, elytra, riding), springs
  more slowly vertically so jumps do not bob the picture, cuts after a teleport (>16 blocks in one
  update), and looks between the subject and a fight partner (a living thing near them that was
  just hurt, or that faces them when they were hurt; kept 3 s after the last hit). `FollowCamera`
  snaps in front of walls at once but eases back out over half a second.
- **Aim.** A keyframe may aim at a player (`aim`: `recorded` or a UUID, plus `aimName`) until the
  next keyframe: the camera's yaw and pitch look at the player (a little below the eyes) instead of
  following the keyframes' angles. Position, roll and FOV still come from the path. A stretch whose
  aim differs from the one before turns over its first 30%.
- **Even speed.** `CameraPath.Easing` gains `EVEN` and `EVEN_IN_OUT`: the camera moves at one speed
  along the whole path (arc length, 24 samples per segment), passing every keyframe's pose but not
  at its time. Keyframe easing and Hold are not used then. Stored in the existing `easing` field;
  older builds read an unknown value as the first (`LINEAR`).
- **Shake.** `core.camera.CameraShake`: a smooth wander of yaw, pitch and roll from replay time
  only, so preview and exports match. Per keyframe (`shake`, eased to the next) and per follow
  style.
- **Camera moves.** `core.camera.CameraMoves` makes ordinary keyframes, aimed at a player, for
  Orbit, Dolly in/out, Dolly zoom, Crane up and Fly-by from the current camera. Started from the
  player menu or the inspector; they replace the keyframes in their time, put a path shot over it
  when the camera track has shots, and turn the preview on. One undo step.

## Consequences

- New optional fields only; projects stay schema 1. Old builds ignore aim, shake and follow styles.
- Moves are a starting point, not live rigs: an orbit circles where the player was when it was
  made. A follow shot in Orbit framing circles a moving player instead.
