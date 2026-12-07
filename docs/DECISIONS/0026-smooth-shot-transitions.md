# 0026: Smooth transitions into camera shots

Status: Proposed (2026-12-02; keyframes added the same day after the owner's test). The owner asked for the feature and for PRs to be merged once CI is
green; this records the calls made without them.

## Context

The owner asked (2026-12-02) for camera mode changes (follow, POV, path) to move the camera
smoothly into the new view instead of jumping, "like going from follow to pov it would smoothly
move the camera to players head and what are they looking", and for this to be an option that is
not on for the whole replay, only for the selected part.

Since ADR 0025 the camera track decides which camera films each moment while it plays (preview and
export). A change of camera is the start of a shot.

## Decision

- **Per shot.** `CameraShot` gains `smoothOutMs` (0 = cut, at most 5 s, never longer than the shot):
  how long the camera glides from the view before the shot into the shot's own. The selected part
  is the shot: the inspector of a selected shot has "Smooth transition in" (Cut, 0.5, 1, 2 s), and
  the track draws a ramp over the glide. Saved as the shot's `smoothOut` in the project (schema
  stays 1: older projects read 0). Splitting a shot, or what is left of one after placing another
  over its middle, cuts straight in: only the shot it was set on glides.
- **The glide.** `core.camera.ShotBlend` takes, every frame, the shot filming and the pose the camera
  has without the glide. When playback runs into a shot with a smooth-in, it eases (cubic in and
  out) from the last pose shown before the shot to the shot's live pose, in replay time, so exports
  are the same at any frame rate. Yaw turns the short way round. The field of view glides too. The
  old view is held still where it was; the target keeps moving with its player.
- **Onto the camera path.** Where no shot films, the camera path does (ADR 0025). Its keyframes
  carry `smoothOutMs` too ("Smooth transition onto the path" in the keyframe's motion settings,
  saved as the keyframe's `smoothOut`): when a shot ends and the path takes over, the camera glides
  onto the path by the smooth-in of the keyframe whose stretch the hand-over falls in (the last
  keyframe at or before it, else the first).
- **Only on playback.** A seek, or replay time jumping by more than a second between frames, shows
  the shot as it is. The live camera (no shot) never glides.
- **Into a player's eyes.** While the camera glides into a POV shot it is still outside the player,
  so the game shows them in third person, aimed at their eyes, and switches to first person when the
  glide ends.
- **Applied last.** `CameraMixin` applies the glide after every other placement (path, follow,
  exact POV), and the FOV hooks after the path's and the recorded FOV.

## Consequences

- One more field per shot; old projects and old builds keep working (an old build ignores it).
- The live camera's mode switches (the player menu, Shift) still cut. Gliding them too would need
  another setting; the owner asked for it per part.

## Amendment (2026-12-02, after the owner's second test)

The owner asked for the transition to take no extra time: it "should end at the same spot that
mode ends". The glide now happens at the **end** of the part it is set on:

- `CameraShot.smoothOutMs` and `CameraKeyframe.smoothOutMs` (saved as `smoothOut`) replace the
  smooth-in. Over the shot's last part the camera moves from the shot's own view to the live view
  of whatever films next (the next shot, the camera path in a gap, or the live camera after the
  track) and is there exactly when the shot ends. For the path between shots, the keyframe whose
  stretch the gap ends in sets the glide into the next shot.
- `ShotBlend` is now a pure function of the replay time (no remembered pose), so seeks, previews
  and exports show the same frames.
- The player whose eyes the camera leaves or reaches fades with the camera's distance from their
  eyes (`PovFadeMixin`: drawn see-through, as the game draws invisible players to spectators, at
  the fade's opacity; armour and held items go below 70 %). Leaving a POV shot shows the player in
  third person meanwhile.
