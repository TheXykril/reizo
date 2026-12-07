# 0038: Camera shake presets

Status: Proposed (2026-12-07). The owner asked for camera shake presets for impacts, explosions
and footsteps.

## Decision

- A shake (`core.camera.ShakeHit`) starts at a replay time and has a preset, a strength (0 to 2)
  and a length. Presets: **impact** (0.45 s jolt), **explosion** (1.6 s rumble that slows as it
  fades, with some camera movement), **footsteps** (a dip of the camera every 560 ms for the
  whole length, 3 s by default). The motion is a function of replay time and the start time
  only, so preview and every export shake alike.
- Shakes are added on top of whatever placed the camera (path, follow, POV, free), in
  `CameraMixin` after the shot blend: yaw, pitch, roll (through the existing roll hook) and a
  small offset in camera space.
- Project: `shakes` (saved), part of the undo state (`TimelineState.shakes`).
- **Auto shakes:** "Shake on hits and damage" turns the highlights (ADR 0034) into impact shakes:
  stronger for damage taken and death, lighter for hits landed. It replaces the impacts already
  there, leaving explosions and footsteps.
- **Explosion shake** (`Project.shakeOnExplosions`, on by default): each explosion packet the
  replay plays (`ExplosionShakeMixin`, at the end of `handleExplosion`, so on the game thread)
  shakes the camera, harder for bigger and nearer explosions, none past 48 blocks. These shakes
  are not saved: playing the replay finds them again, and a seek back forgets them.
- UI: markers lane right-click menu (add a preset at the cursor; on a shake: strength, footsteps
  length, delete; auto shakes; explosion shake on/off). Shakes draw as a fading zigzag over their
  length in the markers lane.
