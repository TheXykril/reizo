# 0041: Live preview in the export settings

Status: Proposed (2026-12-07). The owner asked for a preview of the export selection, shown in
the box that already showed the format.

## Decision

- While the export settings are open, the world is pictured about six times a second right after
  it is drawn (before the HUD and the settings), scaled down to 480 pixels wide and kept as PNG
  (`fabric/playback/ExportPreview`, called from `EffectRenderer.afterWorld`).
- The format box draws that picture cropped to the chosen size. The game keeps its vertical
  field of view at any size, so a narrower video (9:16) is exactly the middle slice of the
  window's picture. A wider video would show more at the sides than the window has; the box
  crops top and bottom instead, which is close but not exact.
- Over it: the hotbar's place and size at the export's GUI scale (lifted for the phone-safe
  band, ADR 0036), and for vertical videos the bottom band and the right-hand buttons phone apps
  cover. Thirds as before.
- A "Preview frame" slider under the box picks the moment (seeks when let go).

## Consequences

- The preview shows the picture without the image effects' grade and without titles; the HUD
  is shown as an outline, not drawn.
