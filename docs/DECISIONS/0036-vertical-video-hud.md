# 0036: HUD in vertical (9:16) video

Status: Proposed (2026-12-06). The owner asked that the hotbar, inventory and widgets fit nicely
in vertical video.

## Decision

- **GUI scale.** A portrait export (taller than wide) gets the GUI scale closest to a 360 unit
  wide GUI (`core.export.VerticalLayout`), instead of the window's scale times the size ratio.
  At 1080x1920 that is scale 3: the hotbar takes about half the width, and the inventory screen
  (176 wide) fits with room. Landscape exports keep the old rule.
- **Bottom band.** Phone apps cover the bottom of a vertical video with captions and buttons. With
  "HUD in vertical video: Above phone app captions" (export settings, shown for portrait sizes,
  on by default, `Render.phoneSafeArea`), the bottom HUD (hotbar, health, food, air, armour,
  experience, mount health, the bar over the hotbar, item names, action bar, chat) and Reizo's
  recorded-player HUD are drawn 14 % of the height higher (`fabric/ui/VerticalHud`, wrapping the
  vanilla HUD elements). Top elements, the scoreboard, titles and screens stay where they are.
- OneClient's HUD widgets are laid out by OneConfig against the GUI size, so they follow the new
  width and height; they are not lifted.

## Consequences

- Only exports change; the window and the editor are untouched.
- OneClient widgets in vertical video are not covered by tests (the mod is not in the test
  client) and need a check in OneClient.
