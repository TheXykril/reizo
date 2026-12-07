# 0033: Cut to the beat

Status: Proposed (2026-12-06). The owner accepted "cut to the beat".

## Decision

- **Beat detection** (`core.audio.Beats`) runs once per music file, with its waveform, off the
  game thread: loudness rise per 10 ms (low frequencies weighted), a moving average removed,
  tempo from the strongest autocorrelation between 70 and 180 BPM (leaning towards 120 BPM, so a
  fast track may read at half tempo), the phase from a comb over the onsets, and each beat moved
  to the strongest onset within 30 ms. Nothing is stored in the project: beats are found again
  from the file.
- **On the timeline** the music block shows a tick per beat (taller every fourth), and beats are
  snap targets for drags, like cuts and titles.
- **Cut to the beat** (`core.timeline.BeatCuts.snapCuts`; clip menu, and the music item's panel
  next to its tempo): every cut between clips moves onto the nearest beat within half a beat, by
  lengthening or shortening the clip before it (later clips move along, their recording ranges
  stay). A cut that cannot reach a beat stays. One undo step.

## Consequences

- No format change. Music without a steady beat shows "No steady beat found" and offers no cut.
- Auto-edit (a later decision) can use the same beats to place its cuts.
