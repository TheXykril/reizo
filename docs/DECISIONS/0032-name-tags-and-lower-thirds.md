# 0032: Name tags and lower-third cards

Status: Proposed (2026-12-06). The owner accepted "name tags / lower thirds".

## Decision

- A title can be **pinned to a player** (`Title.pin`: a UUID, or `recorded` for the recording
  player; saved as `pin` on the title, missing for ordinary titles). A pinned title is drawn just
  over the player's head wherever they are in the picture, from the camera's pose, roll and field
  of view (`core.camera.ScreenPoint`), and hidden while the player is absent, behind the camera,
  off the picture or the camera looks out of their eyes. Its place values are not used.
- New preset **Name tag** (small, boxed, centred, fade) for pinned titles, and a new title style
  **Card** (dark box, accent stripe in the title's colour, name line in white and further lines
  smaller and dimmer, sliding in from the stripe's side). The Lower third preset now uses Card
  with an accent colour.
- The right-click player menu gains "Name tag over them" and "Lower third with their name"; both
  add a title at the playhead with the player's name (6 s and 4 s), as one undo step. The titles
  lane's menu gains "Add name tag", pinned to the recording player.
- Drawn by the same overlay as other titles, so they show in the editor, the replay and exports.

## Consequences

- `Title` gained a component; old projects load with no pins. Name tags follow players in screen
  space, so they never hide behind blocks (a choice for readability).
