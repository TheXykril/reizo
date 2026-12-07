# 0034: Auto-edit first cut

Status: Proposed (2026-12-06). The owner accepted "auto-edit first cut".

## Decision

- **Highlights** (`core.timeline.Highlights`) are found once when a replay opens, from the
  recording's own frames: hits landed (attack frames; attack clicks in older recordings, for
  less), damage taken (by amount), deaths, level-ups, moving faster than sprint-jumping, drops of
  more than 8 blocks, and the markers set while recording (counted most). Packets are not parsed.
- **Auto-edit** (`core.timeline.AutoEdit.plan`) spreads the highlights' weights over time, then
  takes the busiest stretch, grows it while the action goes on (2-9 s, with 2 s of lead-in and
  1.8 s of run-out), keeps 1 s clear of stretches already taken, and repeats until the wanted
  length is reached or nothing stands out. Clips are kept in recording order. A recording with no
  highlights gets even clips spread over it; one shorter than the wanted length is kept whole.
- When there is music with a beat, the cuts are moved onto it (ADR 0033) in the same step.
- It replaces the clips as one undo step. Toolbar button (about one minute) and clip-lane menu
  (30 s, 1 min, 2 min). Highlights show as small dots on the markers lane.

## Consequences

- No format change; highlights are found again on each open.
- Camera choices stay the user's: the first cut sets clips only.
