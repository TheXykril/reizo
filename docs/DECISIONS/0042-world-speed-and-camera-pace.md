# 0042: The world follows the replay's speed; the camera and sounds keep up

Status: Proposed (2026-12-07).

## Context

Slow motion and time-lapse (ADR 0029) and the replay speed keys set the client's tick rate to the
replay's speed. The owner found that slow motion and time-lapse "don't work as expected". Three
causes:

- Vanilla follows a slower tick rate but never ticks the client faster than 20 times a second
  (`Minecraft.getTickTargetMillis` takes the larger of 50 ms and the rate's length). In a
  time-lapse the replay's packets arrived fast while entities, animations, particles and the sky
  ran at normal speed and fell behind.
- The free camera is the client's own player, ticked with the world: at 0.25x it flew a quarter as
  fast, and with the first fix a time-lapse would make it race.
- Game sounds kept their pitch and length, so slow motion had crisp normal-speed sounds and a
  time-lapse piled dozens of sounds a second on top of each other.

## Decision

- **World speed.** In a replay the client follows the tick rate both ways
  (`fabric/playback/WorldSpeed`, `MinecraftMixin.getTickTargetMillis`), and a frame may run up to
  60 ticks instead of 10, so a 50x time-lapse exported at 30 fps keeps up.
- **Camera pace.** The camera player owes itself `msPerTick / 50` ticks per world tick
  (`fabric/playback/CameraPlayerTicks`, `CameraPlayerTickMixin` on `ClientLevel.tickNonPassenger`):
  in slow motion it runs several at once (its old position stays at the first, so rendering glides
  across them); in a time-lapse it skips world ticks until one is owed, and the camera is placed
  with its own partial tick (`CameraMixin`). Counting world ticks instead of the wall clock keeps
  exports and tests exact. Input that vanilla reads per tick (other key bindings) still follows the
  world's ticks.
- **Sound.** `core.timeline.SpeedSound`, a project setting shown in the Speed group: AUTO (default:
  pitch follows the speed, two octaves each way at most; time-lapses faster than 4x are silent),
  FOLLOW (pitch follows at every speed), KEEP (the old behavior), MUTE (no game sounds while the
  speed is not normal). Music and interface sounds are not touched. The preview changes the game's
  own pitch (`SoundEngineMixin.calculatePitch`, past vanilla's 0.5 to 2); the export's sound track
  applies the same rule (`SoundCapture`, `AudioMixer` now resamples 0.25 to 4).
- Saved as the project's `speedSound` name; absent means AUTO, so older projects change only in
  sound, which is the point.

## Consequences

- Fast time-lapses cost more client work per frame (up to 60 ticks); that is the price of a world
  that actually runs faster.
- Key bindings vanilla handles per tick, and Reizo's replay keys, answer up to one world tick late
  in slow motion (0.5 s at 0.1x). The editor's own keys are not affected.
