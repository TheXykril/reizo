# 0023: One editor on OneConfig's UI, sized by OneConfig's UI scale

Status: Proposed (2026-12-01). The owner asked for the old editor to be removed and for Reizo's
screens to follow the OneConfig/OneClient UI scale; this records how.

## Context

Since ADR 0017 Reizo had two sets of screens: the Compose screens on OneConfig's components, used
when OneConfig is installed, and Reizo's own "kit" screens (the classic editor, replay browser,
export and settings screens), used without OneConfig or when "Classic replay editor" was switched
on. The project now targets OneClient only (team memory, 2026-11-23), which always ships OneConfig
and PolyCompose. The owner tried the build, still found the old editor, and wants it gone.

The Compose screens drew at the window's own pixel density with no scale on top: one layout unit
per window pixel. On a 1080p window everything was small, it did not change with OneConfig's "UI
scale" setting, and it did not match OneConfig's own menu, which fits its layout to the window and
then applies that setting.

## Decision

- **OneConfig and PolyCompose are required** (`depends` in `fabric.mod.json`, OneConfig 1.9.3 and
  PolyCompose 3.0.6 or newer, the versions Reizo builds against).
- **One set of screens.** The classic editor (`TimelineScreen`), its effects and settings panels,
  the kit replay browser, export, rename and settings screens and the unused kit widgets are
  deleted, as are the "Classic replay editor" setting and the `-Dreizo.kitScreens` switch. What
  other code used from them moved to small helpers: `Editor` (open the editor, view mode),
  `Replays` (open the browser, recording text, open settings) and `ExportOptions` (choices offered,
  FFmpeg formats). Reizo's settings are only on its OneConfig page. The kit `Draw` and `Theme`
  stay for the in-game replay HUD, which is not a screen.
- **Sizing follows OneConfig's menu.** `UiScale.factor()` is what each Compose screen returns as
  its `uiScale`: the layout is fitted into 90% of the window as OneConfig fits its 1391×700 menu,
  multiplied by `OneConfigPrefs.uiScale` (the player's setting), and snapped to 5% steps of a pixel
  per unit (never below 0.5). Reizo's screens and OneConfig's menu therefore grow and shrink
  together, with the window and with the setting.

## Consequences

- Without OneConfig, Fabric refuses to load Reizo and names the missing mod, instead of Reizo
  falling back to screens that looked different from OneClient's.
- Old `config/reizo.json` files with `classicEditor` still load; the field is ignored.
- The in-game tests drive only the studio editor. Tests that opened the classic editor (keyframe
  drag, undo, In/Out, ruler seek, clip select and delete) now do the same on the studio, and a new
  check sets the scale to 75%, 100% and 150% and expects the timeline to grow with it.
- A future 1.8.9 (Ornithe) build needs OneConfig's legacy UI there, or its own screens again; that
  is a decision for when it is built.
