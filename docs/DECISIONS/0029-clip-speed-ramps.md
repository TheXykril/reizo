# 0029: Clip speed: slow motion, time-lapse and speed ramps

Status: Proposed (2026-12-06). The owner asked for slow-motion and time-lapse modes and accepted
speed ramps; PRs are merged once CI is green.

## Context

A clip (ADR 0016) played its replay range at normal speed: one replay millisecond was one video
millisecond everywhere (preview, export frame times, video time of titles, music and sounds).

## Decision

- **Speed curve per clip.** `core.timeline.SpeedCurve`: points of (replay ms, speed), speed from
  0.05x to 50x, straight lines between points, held before the first and after the last. No points
  is normal speed. Points are in replay time, not clip time, so trimming or splitting a clip keeps a
  ramp on its moment; a split gives both halves the same curve.
- **Exact mapping.** Video time is the integral of 1 / speed over replay time. A straight-line
  speed integrates to a logarithm and inverts with an exponential, so both directions are exact
  (no sampled tables, no drift over long clips). `Sequence` uses `Clip.videoMs()` for everything in
  video time (durations, starts, `toReplay`, `toVideo`, split points, transition room).
- **Preview.** `ReplayServer` keeps the viewer's speed apart from the clip's (`userSpeed`,
  `setRamp`); every frame `ReplayEditor.applyClipSpeed` sets the clock to their product, so ramps
  are smooth even when slow motion makes ticks rare. The transport shows the viewer's speed.
- **Export.** `ExportPlan` takes the clip's curve: frames are spread evenly over video time and each
  shows the replay time it maps to. Sound cues are placed at video time. The run-on for a blend
  into the next clip is the blend's video length at the clip's end speed.
- **Saved** as the clip's `speed` list of `[replayMs, speed]` pairs; absent for normal speed.
- **Editor.** A Speed group in Properties for the clip under the playhead: presets 0.1x to 30x, a
  speed slider on a doubling scale, "Slow-mo here" (a ramp to 0.2x round the playhead), speed points
  with sliders, and the header diamond adds or removes a point at the playhead. Clips show their
  speed on the timeline.

## Consequences

- Game sounds keep their pitch and length: in slow motion they are spread out, in a time-lapse
  they crowd. Pitch-shifting or muting by speed can be added later.
- The world simulation at very low speeds runs few ticks a second; entities are interpolated
  between them as in any slowed replay.
