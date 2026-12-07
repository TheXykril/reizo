# 0027: Render screen during exports

Status: Proposed (2026-12-06). The owner asked for a render screen and for PRs to be merged once CI
is green; this records the calls made without them.

## Context

The owner reported (2026-12-02) that an export started from the editor did not start until the
editor was closed, and asked for a dedicated render screen: a progress bar with a percentage, other
useful facts, and a Cancel button.

Two things held the export back:

- `ExportSession` waited for `mc.screen == null` before its first frame and cancelled the export
  when any screen opened, because a screen drawn into the main render target would be captured into
  the video.
- The export seeks to its start. A seek can rebuild the world, and the code that brings a Reizo
  screen back after a world change (`ReplayPlayback.reopenScreen`, `WorldChangeCover`) reopened the
  editor, which then held the export in its preparing state until the user closed it.

## Decision

- **Frames are captured before the screen is drawn.** Vanilla's GUI renderer draws the HUD layers,
  then calls `GameRenderer.processBlurEffect` once at the "blur" stratum, then draws everything
  after it. The render screen asks for that stratum on every frame (`blurBeforeThisStratum` in its
  background pass), so the call falls exactly between the world plus HUD (titles, dips, the POV HUD,
  which belong in the video) and the screen. A mixin at the head of `processBlurEffect` captures the
  export frame there and skips the blur, which the opaque screen would hide anyway. The read-back is
  queued at that point, so the screen drawn after it never reaches the video. The call exists with
  the same name in every supported version (1.21.10 to 26.3).
- **The render screen** (`ui/RenderScreen.kt`, OneConfig Compose, follows OneClient's theme and UI
  scale) opens as soon as Export is pressed, in place of the export settings and the editor. It
  covers the whole window and shows: a live preview (a 480 px copy of the latest frame, taken about
  four times a second from the read-back), the phase (preparing, rendering, clip n of m, finishing,
  joining clips, adding music), a percentage and progress bar, time left (from the last four seconds
  of render speed), frames done of total, elapsed time, render speed in frames per second and as a
  multiple of real time, and the file size so far. Cancel asks for a second press within three
  seconds; Esc does the same. When the export ends the screen stays with the result and offers Open
  folder and Back to editor.
- **One job for the whole export.** `export/RenderJob` follows every clip part, the sound mix, the
  join and the music pass, so the bar runs once from 0 to 100 % across clips. Frame counts of all
  parts are worked out before the first one starts.
- **World changes bring the render screen back**, not the editor: `ReplayPlayback.rememberScreen`
  makes it the screen to restore, and `ExportSession` replaces any other Reizo screen that a world
  change reopened while it runs.
- **Fallback.** If the capture point is not reached for 30 frames in a row while the screen is open
  (another mod changing the GUI renderer, say), the screen closes and frames are captured at the end
  of each frame as before. If the screen cannot be made at all, the export runs without it, with the
  old toast.

## Consequences

- Exports start straight from the editor, and the window shows the render screen instead of part of
  each frame.
- With an output size different from the window, the game still renders at the output size; the
  screen is drawn into that render target, and the GUI's scaled size follows the output size
  during the export (`WindowMixin`), so screens, the HUD and titles cover the whole frame instead
  of being cut where the window ends.
- On the Vulkan backend the window shows a render target larger than itself cropped to its
  bottom-left part (OpenGL scales it to fit). The render screen then keeps to that part
  (`ExportSession.visibleFraction`, `Compat.presentCrops`). After the export the window's own
  framebuffer size, which 26.x can leave at the output size, is put back.
- `ExportControls.exportCurrent(mc, onEnd, back)` takes the screen to return to.
