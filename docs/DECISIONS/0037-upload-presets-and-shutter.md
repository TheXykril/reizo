# 0037: Upload presets and shutter angle

Status: Proposed (2026-12-07). The owner asked for one-click presets "for youtube videos, tiktok
videos and instagram reels" and for motion blur with a shutter angle.

## Decision

- **Presets** (`core.export.UploadPreset`): YouTube (1920x1080, 60 fps), YouTube 4K (3840x2160,
  60 fps; the site gives 4K uploads a better encode), Shorts and TikTok (1080x1920, 60 fps),
  Instagram Reels (1080x1920, 30 fps, the rate Reels play at, with light motion blur) and
  Cinematic 24 (1920x1080, 24 fps, 8 blur samples at 180°). A preset sets size, frame rate,
  quality, motion blur and shutter. Vertical presets also turn on the phone-safe HUD (ADR 0036).
  The sites re-encode every upload, so the presets keep a high quality (CRF 16 to 18) rather than
  aiming at a file size.
- **Shutter angle** (`Render.shutterAngle`, default 180): with motion blur, the renders of a
  frame spread over angle / 360 of the frame interval (`ExportPlan.shutter`). The export screen
  offers 45, 90, 180, 270 and 360° next to the blur samples. Old projects keep 180°, which was the
  fixed value before.
- The former "1080p 60", "4K 60" and "Vertical (Shorts)" buttons are replaced by these presets.

## Consequences

- Upload limits (length, file size) change often and are not enforced.
