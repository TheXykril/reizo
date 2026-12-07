# 0031: Lens settings, focus pull and framing guides

Status: Proposed (2026-12-06). The owner accepted "lens settings", "focus pull" and "framing
guides".

## Decision

- **Lens distortion and chromatic aberration** are two more values of the effects grade
  (`core.effects.Grade.distortion`, -1..1, barrel for positive, pincushion for negative;
  `aberration`, 0..1), keyframed and blended like the others and saved as `distortion` and
  `aberration` on effect keyframes (missing in older projects: 0). They fill the two unused
  slots of the effects shader's uniform block (`Frame.w`, `Lens.w`), so no new pass or texture.
  Distortion remaps the picture radially and scales it so a barrel's corners stay inside; the
  aberration pulls red outward and blue inward, growing towards the edges, and keeps depth of
  field (it adds the per-channel difference). The vignette stays on the undistorted frame.
- **Focal length.** `core.camera.Lens` converts Minecraft's vertical field of view to a
  full-frame focal length (24 mm sensor height) and back. The keyframe inspector shows an "mm"
  field next to FOV and presets 14, 24, 35, 50, 85 and 135 mm; the live camera values show both.
  The keyframe still stores FOV, so nothing in the format changes.
- **Focus pull.** With automatic focus, depth of field focuses on the followed player (as
  before) or, when the camera path aims at a player (ADR 0028), on that player's distance, so the
  focus follows the aim from keyframe to keyframe.
- **Framing guides** (`core.camera.FramingGuide`): Z in the editor (or the grid toolbar button)
  steps through off, rule of thirds with a centre cross and action/title-safe areas (93 % / 90 %),
  the 9:16 vertical crop, the 1:1 square and the 2.39:1 band; outside a crop is dimmed. Drawn
  by the editor UI over the viewer only: never in the world picture, never exported. The choice
  is kept while the game runs.

## Consequences

- Grade gained two components; every `with*` keeps them. Older project files load unchanged.
- Z is a new editor key; it is not a movement key.
- The 9:16 guide previews the crop a vertical export will make; the export itself and the HUD
  reflow are a later decision.
