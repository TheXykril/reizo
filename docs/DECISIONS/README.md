# Architecture Decision Records

One file per decision: `NNNN-short-title.md` with Status, Context, Decision, Consequences.
Superseded ADRs stay and link to their replacement. Any change to the architecture rules needs an
ADR.

| ADR | Title | Status |
| --- | --- | --- |
| [0001](0001-core-and-adapter-modules.md) | Minecraft-independent core plus thin Fabric adapter | Accepted |
| [0002](0002-initial-minecraft-version.md) | Minecraft 1.21.11, Fabric, Mojang mappings, Java 21 | Accepted |
| [0003](0003-license.md) | GPL-3.0-or-later | Accepted |
| [0004](0004-capture-at-packet-decoder.md) | Capture packets at the client decoder | Accepted |
| [0005](0005-clean-room-policy.md) | Clean-room policy for proprietary references | Accepted |
| [0006](0006-recording-storage-and-recovery.md) | Block stream, working directories, lock-based recovery | Accepted |
| [0007](0007-multi-version-strategy.md) | Multi-version strategy: modern Fabric family + 1.8.9 Ornithe | Accepted |
| [0008](0008-playback-loopback-replay-server.md) | Playback through a loopback replay server | Accepted |
| [0009](0009-frame-exact-export.md) | Frame-exact video export with a virtual clock and FFmpeg | Accepted |
| [0010](0010-optional-oneconfig-page.md) | Optional OneConfig page through a compile-only entrypoint | Accepted |
| [0011](0011-shadow-recording-buffer.md) | Shadow recording with snapshot segments in memory | Accepted |
| [0012](0012-effects-pass.md) | Effects as one full-screen pass after the world | Accepted |
| [0013](0013-export-sound-offline-mix.md) | Export sound mixed offline from the sounds that play | Accepted |
| [0014](0014-keyframed-settings.md) | Keyframed game and mod settings | Accepted |
| [0015](0015-editor-ui-kit.md) | A docked editor built on a small Reizo UI kit | Accepted |
| [0016](0016-clip-track.md) | A clip track that maps video time to replay time | Accepted |
| [0017](0017-compose-screens.md) | Reizo screens on OneConfig's Compose components | Accepted |
| [0018](0018-imported-music-track.md) | Imported music on its own track, mixed into the export | Accepted |
| [0019](0019-oneclient-replays-page.md) | Reizo recordings in OneClient's Replays page and Record card | Accepted |
| [0020](0020-in-memory-replay-join.md) | Replays join in memory | Accepted |
| [0021](0021-rewind-in-place.md) | Backwards seeks rewind the world in place | Proposed |
| [0022](0022-titles-transitions-motion.md) | Titles, clip transitions and per-keyframe motion | Proposed |
| [0023](0023-oneconfig-only-ui-and-scale.md) | One editor on OneConfig's UI, sized by OneConfig's UI scale | Proposed |
| [0024](0024-seek-skips-superseded-packets.md) | Seeks leave out packets a later packet makes pointless | Proposed |
| [0025](0025-camera-track-and-player-menu.md) | Camera track, right-click player menu and camera preview | Proposed |
| [0026](0026-smooth-shot-transitions.md) | Smooth transitions into camera shots | Proposed |
| [0028](0028-follow-framing-path-aim-moves.md) | Follow framing, path aim, even speed, shake and camera moves | Proposed |
| [0029](0029-clip-speed-ramps.md) | Clip speed: slow motion, time-lapse and speed ramps | Proposed |
| [0030](0030-camera-takes-and-multicam.md) | Camera takes and live multicam | Proposed |
| [0031](0031-lens-focus-pull-framing-guides.md) | Lens distortion and aberration, focal length, focus pull, framing guides | Proposed |
| [0032](0032-name-tags-and-lower-thirds.md) | Name tags that follow players, lower-third cards | Proposed |
| [0033](0033-cut-to-the-beat.md) | Beat detection on music and cut to the beat | Proposed |
| [0034](0034-auto-edit-first-cut.md) | Highlights and the auto-edit first cut | Proposed |
| [0035](0035-drag-path-in-3d.md) | Drag camera path keyframes in the viewer | Proposed |
| [0036](0036-vertical-video-hud.md) | HUD in vertical (9:16) video | Proposed |
| [0037](0037-upload-presets-and-shutter.md) | Upload presets and shutter angle | Proposed |
| [0038](0038-camera-shake-presets.md) | Camera shake presets | Proposed |
| [0039](0039-freeze-frames.md) | Freeze frames with zoom and highlight | Proposed |
| [0040](0040-caption-styles-and-chat-captions.md) | Caption styles, text animations, captions from chat | Proposed |
| [0041](0041-live-export-preview.md) | Live preview in the export settings | Proposed |
| [0042](0042-world-speed-and-camera-pace.md) | The world follows the replay speed; camera and sounds keep up | Proposed |
| [0043](0043-speed-keyframes.md) | Speed keyframes on their own lane | Proposed |
