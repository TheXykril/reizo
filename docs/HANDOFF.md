# Handoff

Snapshot of the project state for the next session. **Verify against `git log` and the source
before trusting it** (docs/AGENT_PROTOCOL.md).

Last updated: 2026-12-06 (follow framings, path aim/even speed/shake/moves on `feat/follow-styles`, ADR 0028 Proposed). Older entries below may name deleted classes (`TimelineScreen`, `ReplayBrowserScreen`, `ExportSettingsScreen`, kit widgets): see ADR 0023.

## 1. Current project phase

M1 recording, M2 playback (browser, camera modes, pause/speed, seeking, start snapshots) and the
start of M3 (camera keyframes, projects) are on `main`. M4/M5 export first slice (PR #35) and the
optional OneConfig page (M7 first slice, ADR 0010) are in open PRs. Not started: timeline editor
screen, effects, audio, shadow recording, multi-version.

## 2. Latest completed tasks

- **Live export preview, branch `feat/live-export-preview` (2026-12-07, ADR 0041 Proposed).**
  `fabric/playback/ExportPreview`, `ComposeExportScreen.FramePreview/PreviewScrub`.
- **Wave 3, branch `feat/wave3-shake-freeze-captions` (2026-12-07, ADRs 0037 to 0040 Proposed).**
  Upload presets `core/export/UploadPreset`, `Render.shutterAngle`; shakes `core/camera/ShakeHit`,
  `fabric/playback/ShakeFx`, `ExplosionShakeMixin`, `ReplayEditor.shakes/addShake/autoShakes`,
  `TimelineState.shakes`; freeze frames `SpeedCurve.Hold/holdAt/withHold`,
  `ReplayServer.setHeld`, `ReplayEditor.holdNow/followHolds/setFreeze`, `fabric/playback/FreezeFx`,
  shader `Spot`; captions `Title.Style.OUTLINE/GLOW/PILL`, new `Title.Animation`s,
  `Preset.CAPTION_SHORT`, `core/timeline/ChatCaptions`, `fabric/playback/ChatScan`,
  `ReplayEditor.captionsFromChat`. GT `composeShakeFreezeCaptions`.
- **Vertical video HUD, branch `feat/vertical-hud` (ADR 0036), stacked on `feat/auto-edit-drag`.**
  `core/export/VerticalLayout`, `ExportSession.hudLift`, `fabric/ui/VerticalHud`,
  `Render.phoneSafeArea`.
- **Drag path in 3D, branch `feat/auto-edit-drag` (ADR 0035), stacked on `feat/lens-focus-guides`.**
  `fabric/playback/PathDrag`, `ComposeTimelineScreen.startPathDrag/dragPathTo/mouseDragged`.
- **Auto-edit, branch `feat/auto-edit-drag` (ADR 0034).** `core/timeline/Highlights`, `core/timeline/AutoEdit`,
  `ReplayPlayback.highlights()` (found at open), `ReplayEditor.autoEdit`, toolbar SPARK button.
- **Cut to the beat, same branch (ADR 0033).** `core/audio/Beats`, `core/timeline/BeatCuts`,
  `MusicFiles.Info.beats`, `ReplayEditor.musicBeats/cutToBeat`, beat ticks in the music lane.
- **Name tags and lower thirds, same branch (ADR 0032).** `Title.pin`, `Title.Style.CARD`,
  `Title.Preset.NAME_TAG`, `core/camera/ScreenPoint`, `VideoOverlay.pinPoint`/`card`,
  `PlayerActions.addPlayerTitle`.
- **Lens, focus pull and framing guides, branch `feat/lens-focus-guides` (2026-12-06, ADR 0031
  Proposed, stacked on `feat/takes-multicam`).** `Grade.distortion/aberration` (shader `Frame.w`,
  `Lens.w`), `core/camera/Lens`, `core/camera/FramingGuide`, `ReplayEditor.aimFocusNow` used by
  `EffectRenderer.focusDistance`, `EditorKeys.guides` (Z), `FramingGuides` composable.
- **Camera takes and multicam, branch `feat/takes-multicam` (2026-12-06, ADR 0030 Proposed,
  stacked on `feat/speed-ramps`).** `core/camera/CameraTake`, `fabric/playback/LiveDirector`
  (per frame from `ReplayEditor.applySettings`), `EditorKeys.take` (X) / `multicam` (M), digits
  in `ComposeTimelineScreen.boundKey`, toolbar buttons.

- **Clip speed, branch `feat/speed-ramps` (2026-12-06, ADR 0029 Proposed, stacked on
  `feat/follow-styles`).** `core/timeline/SpeedCurve` (points in replay time, exact log/exp
  mapping), `Sequence.Clip.speed/videoMs/replayAt/videoInto`, `ExportPlan.speed/videoMs/
  videoTimeOfSample`, `ExportControls.partSpeed`, `ReplayServer.userSpeed/setRamp`,
  `ReplayEditor.applyClipSpeed/setClipSpeed`, inspector `SpeedGroup`.

- **Follow framings, path aim, even speed, shake, camera moves, branch `feat/follow-styles`
  (2026-12-06, ADR 0028 Proposed).** Owner: path camera needs more options, follow could be
  smarter, editing should be easier. `core/camera/FollowStyle` per follow shot (`CameraShot.follow`,
  project `followStyle` for live follow and new shots), `FollowRig.style/update(..., focus, dt)`
  (pull-back at speed, lazy vertical spring, teleport cut, focus point), `FollowCamera` wall
  ease-out and fight partner (`hurtTime`). `CameraKeyframe` gained `aim`, `aimName`, `shake`;
  `CameraPath.Easing.EVEN/EVEN_IN_OUT` (arc-length table, invalidated by every mutator),
  `CameraPath.aimAt`; `fabric/playback/PathAim` applies aim and shake in `ReplayEditor.cameraNow`
  and `pathAt`. `CameraMoves` + `ReplayEditor.addMove` (player menu grid and inspector). Inspector
  with nothing selected shows the shot under the playhead (or the live follow style). Next, per the
  owner (all accepted, see project roadmap): speed ramps / slow-mo / time-lapse, camera take
  recording, live multicam, auto-edit, 3D path handles, focus pull, beat cuts, framing guides,
  lens settings, name tags, vertical export with HUD reflow.

- **Render screen across world switches, branch `fix/render-screen-world-change` (2026-12-06).**
  Owner: the render screen vanished after a world switch and the export froze between switches.
  The game's loading screen (`handleConfigurationStart`, `startWaitingForNewLevel`) replaces any
  screen and closes to none; `ExportSession.restoreProgressScreen` now also reopens it over no
  screen. `nudgeWhileLoading` let the replay run at most 2 s past the frame while the next world
  loaded, so chunks recorded later kept the loading screen up for good; now uncapped (real time).
  `exportAcrossServerSwitch` checks the render screen is back after the export.

- **Render screen, branch `feat/render-screen` (2026-12-06, ADR 0027 Proposed).** Owner: an
  export from the editor did not start until the editor closed; wanted a render screen with a bar,
  percent, facts and Cancel. Causes: `ExportSession` waited for `mc.screen == null`, and the export
  clock was clamped to `script.startMs` while the plan started at 0 (stuck in PREPARING), now
  clamped in `ExportControls`. Frames are captured in a mixin at the head of
  `GameRenderer.processBlurEffect` (`ExportSession.beforeScreen`), which the render screen asks for
  with `blurBeforeThisStratum`: world + HUD go into the video, the screen does not. `RenderJob`
  holds progress over all clip parts and passes; `ui/RenderScreen.kt` shows it. Compose skips a
  composable whose arguments are unchanged, and ignores unused parameters for that, so each part
  gets the values it shows. Larger-than-window exports: vanilla's GUI renderer drops elements
  outside the GUI-scaled size, so `WindowMixin` also overrides `getGuiScaledWidth/Height`; Vulkan
  shows the target's bottom-left crop 1:1 (GL scales), so the screen keeps to that part
  (`Compat.presentCrops`); 26.x left the window's framebuffer size at the output size after the
  export, now restored in `ExportSession.end`. On 26.x the camera is placed in
  `GameRenderer.update`, before `extract`, so `applySettings` (frame time, shot sync) now hooks
  `update`; in exports the frame time is also fixed per frame (`ReplayServer.beginFrame/endFrame`).
  Before, the cut frame showed the old POV (91 blocks/s jump, now 12). Gametest `exportShotSwitch` (in
  `composeCameraTrack`) exports a POV-to-follow switch from the editor and checks the screen and
  the camera's fastest move.

- **HiDPI scaling, branch `fix/hidpi-scale` (2026-12-01, PR #111).** Owner: on a HiDPI window the
  editor was huge and the replay bar tiny. Compose lays screens out in screen (GLFW window) units;
  `UiScale.factor()` fitted the framebuffer, so it now uses `screenWidth/Height`.
  `UiScale.density()` = px per dp, `framebufferDensity()` for the HUD. `ReplayHud` draws through
  `Draw.withPixels(unit)` (unit = round(1.5 dp in framebuffer px)); `ReplayHud.height()` replaces
  `HEIGHT` for overlays. Gametests `composeWindowSizes` / `replayBarSizes` (1920x1080, 2420x1512;
  Fabric's resize keeps framebuffer = window, so the HiDPI ratio itself is only seen on Hyperion).

- **Camera track and player menu, branch `feat/camera-shots` (2026-12-01, ADR 0025 Proposed).**
  Owner: right-click players for Follow/POV instead of the Free/POV/Follow/Path buttons; Shift
  leaves a player; the path is only a preview; set per time which camera films (path, follow,
  POV); editor viewer had wide side gaps; replay bar should look like the editor's transport.
  `core/camera/CameraShot(s)` in replay time, saved as `Project.shots`, in `TimelineState`.
  `ReplayEditor.shotNow()` (track playing = `pathPlaying`, now "Preview"; gaps use the path) and
  `ReplayCamera.sync` (each tick and each frame from `applySettings`) apply it; follow/POV take any
  player by UUID (`ReplayCamera.find`, never the camera player). `PlayerPicker` (ray through the
  crosshair or the editor's framed picture), `ui/PlayerActions`, `ui/PlayerMenu.kt` (card, editor
  overlay, `PlayerMenuScreen`). `RecorderKeys.beforeGameKeys` (START_CLIENT_TICK) takes right-click
  and Shift. Editor: Camera lane (`Lane.SHOTS`), ShotGroup inspector, Preview button + camera line,
  fitted viewer height, draggable divider, panel toggle. `ReplayHud` restyled (HEIGHT 34).
  Gametest `composeCameraTrack`; unit `CameraShotsTest`.

- **Editor closes and camera drops on seek (2026-12-01).** On 26.3 every `handleRespawn`, even to
  the same dimension, calls `startWaitingForNewLevel` (level loading screen replaces any screen)
  and recreates the local player. Rewinds in place (ADR 0021) replay the snapshot's respawn, so
  opening the editor or scrubbing back closed it and put the camera at the origin.
  `PlayTransformer` now drops respawns into the current dimension; `ReplayPlayback.reopenScreen`
  reopens a Reizo screen that a level loading screen covered. Gametest
  `editorSurvivesBackwardsSeek` (in `playNetworkShapedRecordings`).

- **Network replays disconnect on open, PR #100 (2026-12-01).** Owner's "Hielke Maps" mid-session
  recording failed with `first play packet is custom_payload, not the login packet`: the server
  sends a play-phase plugin message before the level login, and `CaptureController` cached the
  first play packet as the login. Now it caches the packet `isLevelLogin` accepts
  (`capture/PlayPacketIds`). `PlayTransformer` holds pre-login packets until the login, and a
  recording with no login (older builds) gets one built from the snapshot's first respawn, with
  the recorded player found as the entity given data but never added. Gametest step
  `playNetworkShapedRecordings` rewrites the walk recording both ways and plays it.

- **One editor, OneConfig UI scale, studio polish, branch `feat/studio-polish` (2026-12-01, ADR 0023
  Proposed).** Owner: remove the old editor; screens ignored the OneConfig/OneClient UI scale;
  everything "looks basic". OneConfig and PolyCompose are now `depends`. Deleted the classic
  editor (`TimelineScreen`, `EffectsScreen`, `KeyframedSettingsScreen`), the kit browser, export,
  rename and settings screens, `GuiScaleFit` and unused kit widgets, and the `classicEditor`
  setting. Helpers: `ui/Editor` (open, view mode), `ui/Replays` (browser, text, open folder or
  settings), `ui/ExportOptions` (choices, FFmpeg formats). `ui/UiScale.factor()` is every Compose
  screen's `uiScale`: OneConfig's own fit (layout 1391×700 into 90% of the window) times
  `OneConfigPrefs.uiScale`, snapped to 5%. `ui/StudioUi.kt`: vector `Glyph` icons, `ToolButton`
  (OneConfig `IconButton` with a glyph), `ToolDivider`, `Badge`, `sheen`. Studio: icon top bar,
  transport, toolbar, lane headers with colours and glyphs, richer clip/title/music drawing,
  pointed playhead, ruler hover time, viewer frame. Browser: two-pane library with tiles and a
  details pane. Export: sections, presets, output summary. Timeline hit-testing now reads current
  keyframes and density (the pointer handlers used the lists from the first composition).
  Gametests: `checkTimeline`/`checkClips` drive the studio; `composeUiScale` checks 75/100/150%.

- **Editor studio, branch `feat/editor-studio` (2026-11-30, ADR 0022 Proposed).** Owner: the
  editor felt "way worse" than it should be; wants Adobe-level polish and, above all, ease of use.
  Core: `camera/CameraKeyframe` gains `Curve` (PATH/SMOOTH/LINEAR/HOLD) and `Ease`
  (PATH/NONE/IN/OUT/IN_OUT), resolved in `CameraPath.sample`; `timeline/Transition` (cut, dips,
  crossfade, wipe, slide, circle) on `Sequence.Clip`; `timeline/Title` (presets, style, align,
  animation) in `TimelineState` and `Project` (JSON field `text`). Export: `FfmpegCommand.joinWithTransitions`
  (xfade/acrossfade); `ExportControls` renders the part before a blend past its end by the blend's
  length and falls back to concat copy without blends. Fabric: `ui/VideoOverlay` (HUD layer after
  SLEEP, so it shows in exports) draws titles (font `reizo:title`, Inter) and dips, mapped into the
  framed editor view; `playback/ClipThumbnails` + `ui/Filmstrip` take a 160 px picture per second of
  replay while the editor plays. `ui/ComposeTimelineScreen` rewritten as the mockup's studio
  timeline (lanes, toolbar, snapping, context menus, inspector groups for title/clip/keyframe
  motion and editable keyframe numbers). Gametests `composeStudio` and `exportTransitions`.

- **Network worlds, editor fly and in-place rewind, branch `fix/network-worlds` (2026-11-30).**
  Owner report: replays from a network (server transfers, world changes) showed an error pop-up;
  the editor camera could not move. `playback/ReplayPacketFilter` drops recorded disconnect,
  transfer, cookie, resource pack, dialog, code-of-conduct, keep-alive and ping packets (by packet
  name, so one list for every version). `RecorderClient` keeps recording across a
  `ClientboundTransferPacket` (`mixin/ClientTransferMixin`, 30 s grace). `PlayTransformer` re-places
  the camera after a second login or a respawn into another dimension; `ReplayCamera` keeps the
  wanted view (follow/POV) while the recorded player is missing and reapplies it. Editor:
  `ui/EditorFly` (hold right-click over the world view, WASD/Space/Shift, wheel for speed; mouse via
  `mixin/MouseHandlerMixin`). Backwards seeks rewind in place (ADR 0021, Proposed):
  `playback/ReplayWorldState` tracks entities, chunks, scoreboard, boss bars and tab entries and
  emits the packets that clear them; old sounds/particles (>1 s) and chat/titles (>10 s) are dropped
  while catching up. `-Dreizo.hardRewind=true` restores the old rebuild. Gametests cover a transfer
  and a nether switch (`recordOnDedicatedServer`), `composeFly`, and `checkSeeking` (same level).
- **POV hand and menus, editor keys, branch `fix/pov-hand-menus` (PR #95, stacked on #94).**
  `playback/PovHands` makes the spectator camera mirror the recorded player in POV (place, look,
  held items, swing, item use; 26.3's private `swingState` copied by reflection, 26.x is
  unobfuscated). `GameRendererMixin` redirects `getPlayerMode` and the hidden-HUD read in
  `renderItemInHand` (field differs per version) so the hand draws in POV and POV exports.
  `PlayerScreenOverlay.draw` adds the vanilla blur + gradient behind recorded screens (checked
  against a real inventory at 1280x720 on 26.3). Editor keys: Home/End, `,`/`.` tick step (Shift:
  markers), Up/Down keyframe jumps (`composeNavigationKeys`). Merging #94 was refused by auto mode;
  Xykril has a decision card for it.

- **Clips (ADR 0016, Proposed), branch `feat/clips`, stacked on `feat/editor-ui` (PR #69).**
  `core/timeline/Sequence` (clips are replay ranges in play order; keyframes stay on replay time),
  saved as `Project.clips`, in the editor's undo state. `ReplayEditor.editClips` (the first edit
  seeds one clip from In/Out), `followClips` keeps editor playback in clip order. The timeline's
  Video track and its time axis show video time (`TimelineScreen.toVideo/toReplay`, `xOf` maps
  replay times). Export with more than one clip chains one `ExportSession` per clip into part files
  and joins them with `ffmpeg -f concat -c copy` (`ExportControls.join`). `ReplayPlayback` reopens a
  Reizo screen that a backwards seek closed. 24/24 gametests on 1.21.11; all five versions compile.
  Untested: editor playback across clip boundaries, clips with audio in the joined file.
- **Docked editor UI (ADR 0015, Proposed), PR #69, waiting for the owner's review.** Kit in
  `fabric/ui/kit` (Theme, Draw, Icons, FlatButton, DragField, PopupMenu); `TimelineScreen` is now the whole
  editor (top bar, rail, Scene outliner, Inspector tabs with drag fields and folding sections, menu bar, context menus, floating/docking panels, six timeline tracks). Widgets draw opaque pieces (no stacked translucent fills). Side panels need
  560/440 GUI pixels, so the 320×240 gametests only cover the top bar, rail and timeline; panels
  were checked by screenshots at GUI scale 2 on a 1280×720 window. Next: move Effects, Settings and
  Export into Inspector tabs on the kit, then the M9 clip track. Do not name a kit method `text`,
  `item` or other 26.x render names: Stonecutter's reverse renames rewrite them on 1.21.x.
- **Time/weather keyframes (#66), hidden entities (#67) merged; 26.1.2 in PR #68.**
- **1.21.10 and 26.2 (ADR 0007 notes, 2026-11-23).** Four Stonecutter versions now. Version blocks
  chain with `else if`; 26.2 mixes 26.x render names with 1.21.11 input and GPU APIs. 20/20
  gametests on 1.21.10 and 26.2 locally; CI tests 1.21.11 and 26.3 on PRs and all four on main.
  Next versions: 1.21.1 and 26.1.2.
- **Recorded player's screens in POV, branch `feat/player-screens`.** Frame type `PLAYER_SCREEN`
  (6) from `capture/ScreenSampler`; `ReplayServer.screen()` keeps the latest (slots carried over
  when a frame says unchanged). `ui/PlayerScreenOverlay` builds the vanilla screen
  (`MenuScreensAccessor` for container constructors, `InventoryScreenMixin` to show the recorded
  player's model) and draws it from a HUD layer without opening it. `PlayTransformer` now drops
  screen and container packets for the camera.
- **Recorded player's HUD in POV, PR #60, merged.** New frame type `PLAYER_HUD` (5,
  docs/FORMAT.md) sampled by `capture/HudSampler` each tick it changes (session and shadow buffer).
  `ReplayServer` keeps the latest as `hud()` (not packets); `ui/PlayerHudOverlay` draws it after the
  vanilla sleep layer so it also shows in exports. Setting `showPlayerHud` and keyframed setting
  `reizo:player_hud`. Next slice: inventory/container screens. Also: 26.3 swing progress is now
  scaled by 250 so it fits the byte the format stores.
- **Multi-version merged as PR #57** (with the owner's approval).
- **Multi-version (ADR 0007 step 2), PR #57, merged.** Stonecutter 0.10, Loom 1.19.4, Gradle 9.8.0 (needs a JDK 25 to run Gradle).
  Projects `:fabric:1.21.11` (active) and `:fabric:26.3` share `fabric/src`. Renames are regex
  rules in `fabric/build.gradle.kts`, accessors in `fabric/compat/Compat.java`, the rest `//?`
  blocks (see docs/DEVELOPMENT.md). Gametests: 20/20 OK on both versions (2026-11-23, cloud box).
  26.3 under Xvfb has no usable GLX visual; it runs on Vulkan (Mesa lavapipe), and CI installs
  `mesa-vulkan-drivers`. Switching the active version to 26.3 and back leaves the sources
  unchanged (checked). Untested on 26.3: real GPU, sound by ear, OneConfig, OneClient.

- Research: OneClient, OneConfig (docs/RESEARCH.md).
- Owner decisions: license GPL-3.0-or-later; name **Reizo**; original code only (ADR 0005);
  repository public since 2026-11-22.
- Build: Gradle 9.5.1 wrapper, Loom 1.17.21, Minecraft 1.21.11, Mojang mappings, Spotless, CI.
- `core`: stream format v1, metadata, local player payload, recording session (writer thread,
  pause, markers), storage (locks, packaging, recovery), capture controller (config cache).
- `fabric`: decoder mixin capture, local player sampler, Shift+R toggle + pause/marker keys, HUD
  indicator, toasts, auto-record on join, startup recovery, debug commands (dev only).
- Playback first slice (#7, ADR 0008): `core.playback` (PlaybackClock, ReplayScript) and
  `fabric.playback` (ReplayServer, joined in memory per ADR 0020, ReplayPlayback), `/reizo-debug play [file]`,
  capture suppressed during replays.
- Recorded player in playback (#7 part 2, branch `feat/playback-recorded-player`, stacked on
  #28): `PlayTransformer` rewrites login/respawn for a spectator camera, drops packets aimed at the
  camera, and drives a separate recorded-player entity from `LOCAL_PLAYER` samples.
- Replay camera and controls (#7/#9, branch `feat/replay-camera-controls`, stacked on #29):
  `ReplayCamera` (free / POV / follow on V), pause (K) and speed (`[` `]`) via the replay server's
  `ClientboundTickingStatePacket` (recorded tick rate × speed, frozen when paused).
- Replay browser (#10) and pause-menu recording buttons (#2), branch `feat/replay-browser`:
  `ReplayBrowserScreen`, `RenameScreen`, `MenuButtons` (Fabric screen events, no mixins), and
  `RecordingStorage.listRecordings/rename/delete` (unit tested).
- Seeking (#8 first version), branch `feat/replay-seeking`: forward = clock jump; backward =
  `ClientboundStartConfigurationPacket` restart and fast-forward (`ReplayServer.restart`), with
  `ReplayPlayback.tick` waiting for the new level. `ReplayHud` time bar. Known gap: recordings
  started mid-session have no chunks, so the client stays on the loading screen during playback.
- Mid-session start snapshot, branch `feat/mid-session-snapshot`: `WorldSnapshot` (fabric) builds
  play packets from client state; `CaptureController.start(meta, snapshot)` appends them after the
  cached prelude; `RecordingMetadata.startSnapshot`.
- Camera keyframes and projects (M3 start), branch `feat/camera-keyframes`: `core.camera`
  (`CameraKeyframe`, `CameraPath`), `core.project` (`Project`, `ProjectStore`), fabric
  `ReplayEditor` (project per recording, autosave), `CameraMixin` (per-frame position/rotation/roll
  from the path), `GameRendererMixin` (FOV).
- Video export (#14 first slice, ADR 0009), branch `feat/video-export`: `core.export`
  (`ExportPlan`, `FfmpegCommand`), `ReplayServer` manual mode + ping/pong frame sync,
  `MinecraftMixin` virtual timer, `ExportSession`, `FrameEncoder`, `ExportControls`. CI installs
  ffmpeg for the gametest.
- Multi-version plan accepted (ADR 0007, issues #19, #21–#25).
- CI gametests made reliable on slow runners (320x240 window, cheap render options; #27).
- Tests: 37 unit tests; 5 client gametest scenarios (record from join, play back, record
  mid-session while walking, play back the walk).
- Docs: AGENTS.md, docs/*, 8 ADRs, templates.

## 3. Current branch and commit

- `main`: everything up to the OneConfig page (#28–#36 merged 2026-11-22).
- `main` also has the timeline editor (#37).
- `main` also has the path display and free camera roll/FOV (#38).
- `feat/export-settings`: export settings screen and more encoders; PR open.
  Merge workflow for stacked PRs: squash-merge, then merge `origin/main` into the next branch and
  resolve with `git checkout --ours -- .` after checking `git diff --quiet origin/main <merged head>`.

## 4. Active implementation work

- Main menu entry (`ui/MenuButtons`): OneClient replaces the title screen with
  `org.polyfrost.oneclient.gui.OneClientMenuScreen` (found by GitHub code search; OneClient's
  README lists 26.3 only, so on 1.21.11 the vanilla title screen and its "Replays" button stay).
  Screens with "oneclient" and "menu"/"title" in the class name, outside a world, get "Replays"
  top-left; the "Open replays" key works there too. Check inside OneClient on Hyperion.
- Server switches (`ReplayScript.Kind.RECONFIGURE`, `ReplayServer.switchServer`): a later
  configuration phase in a recording becomes a timeline entry; the replay sends the client to
  configuration, plays the recorded phase and then the new login right away. Done-detection for
  restarts and switches is `ReplayServer.oldWorldGone()` (the client answers the switch only after
  dropping its world), because during an export the client does not tick while it waits. The
  login also brings a chunks-start event so the loading screen never waits on a paused replay.
  Untested on a real proxy (Velocity) on Hyperion.
- Export sound (`fabric/export/SoundCapture`, `core.audio`): every sound is followed while it
  plays (`SoundEngine.stop` hook in `SoundEngineMixin`, per-frame samples for positional and
  tickable sounds, one-shots for at most 30 s). Loops repeat until stopped; music is included and
  decoded only as far as the video needs. Sounds that started before the export range are still
  missing, except loops started while the export prepared (entity sounds after the seek).
- OneConfig page (`fabric/compat/OneConfigIntegration`): builds against the OneConfig 1.9.1 API but
  has never run inside OneConfig. The cloud proxy blocks OneConfig's runtime dependencies
  (repo.hypixel.net, jitpack), so it needs a manual check in OneClient on Hyperion: page shows under
  Utility, buttons work, values match Reizo's settings screen, Reizo's keys appear in OneConfig's
  keybind page, and whether OneClient's main menu hides the title screen "Replays" button. Also
  the "Reizo recording" HUD element (`compat/OneConfigRecordingHud`, a `TextHud` registered with
  `HudManager.register`): listed in the HUD editor, movable, hidden when not recording.
- Timeline editor (`fabric/ui/TimelineScreen`, `core.timeline`): ruler, markers, camera keyframes,
  export region, overview; drag, box-select, copy/paste, undo/redo (`ReplayEditor` history of
  `TimelineState` snapshots). Test-input gotcha: Fabric's `TestInput` sends key events with
  modifiers 0, so screens must also read `Minecraft.hasControlDown()`/`hasShiftDown()`.
- Seeks are clamped to `ReplayScript.startMs()` (the first play packet). Before that there is no
  world, and a paused replay seeked there stayed on the reconfiguration screen.
- Path display (`PathVisualizer`) uses vanilla gizmos from `WorldRenderEvents.END_EXTRACTION`,
  wrapped in `levelRenderer.collectPerFrameGizmos()`: frames rendered outside `runTick` (the
  gametest screenshot path) have no collection open, and per-tick gizmos are not drained while the
  world is frozen (paused replay).
- Export settings (`ExportSettingsScreen`, `core.export.ExportFormat`): formats come from
  `ffmpeg -hide_banner -encoders`, cached per FFmpeg path. Hardware encoders are offered but never
  run here (no GPU); VAAPI uses `/dev/dri/renderD128` and `format=nv12,hwupload`.
- Shadow recording (ADR 0011): `core.recording.ShadowBuffer` holds segments (world snapshot plus
  frames), owned by `CaptureController` (`setShadow`, `prepareShadowSave`). `RecorderClient`
  starts segments in its tick and saves through `saveShadow()` on a background thread. The
  snapshot hitch per segment is unmeasured on real hardware.
- Exports render at the output size: `WindowMixin` makes `Window.getWidth/getHeight` return
  `ExportSession.renderOverride()` and the export calls `mc.resizeDisplay()` at start and end.
  `presentTexture` blits 1:1, so the window shows only the bottom-left of a larger frame.
- Effects (ADR 0012): `core.effects.Grade`/`EffectTrack`, stored as `Project.effects`.
  `EffectRenderer.afterWorld` runs from `GameRendererMixin` after `doEntityOutline`: copies the
  main color texture and draws it back through `reizo:pipeline/grade` (shader
  `assets/reizo/shaders/post/grade.fsh`, UBO `ReizoGrade`). Panel: `ui/EffectsScreen`.
- Export sound (ADR 0013): `SoundManagerMixin` passes every `SoundManager.play` to
  `ExportSession.onSound`; `SoundCapture` stores a `core.audio.SoundCue` with the camera pose at the
  frame being prepared, decodes clips with `JOrbisAudioStream`, `AudioMixer` mixes 48 kHz stereo,
  and `FfmpegCommand.muxAudio` adds it to the picture (written first to `<name>.video.<ext>`).
- Motion blur: `ExportPlan(samples, shutter)`; `ExportSession.frame` counts renders and
  `deliver` averages each frame's renders before encoding.
- Keyframed settings (ADR 0014): `core.effects.PropertyTracks` (project field `settings`, in
  `TimelineState`), `fabric.settings.KeyframedSettings` (sources: `VanillaSettings`,
  `compat.OneConfigSettings`; driver applies per frame from `GameRendererMixin` render HEAD and
  restores originals on the first frame without a replay). Panel `ui/KeyframedSettingsScreen`.
  The OneConfig source is untested at runtime: check in OneClient on Hyperion.
- Recorded player pose and equipment: `capture/EquipmentTracker` writes a vanilla
  `ClientboundSetEquipmentPacket` for the local player when held/worn items change (after the
  tick's sample); `PlayTransformer.poseData` sends pose and living flags from samples
  (accessor mixins `EntityDataAccessors`, `LivingEntityDataAccessors`).
- Multiplayer gametest (#4): `recordOnDedicatedServer` uses `worldBuilder().createServer()` and
  `connect()`; records, checks a server-spawned named pig in the archive and in playback.
- Crash gametest (#5): `recoverAfterCrash` copies a live working directory without its lock,
  appends garbage, and runs `RecorderClient.recoverAbandonedNow()` (the startup recovery, now
  callable synchronously).
- Depth of field and bloom: `Grade.bloom/dof/focus` (project `Effect` fields), same shader
  (`grade.fsh`, UBO now four vec4s, `DepthSampler` = main depth).
- OneConfig notifications: `compat/OneConfigNotifications` (compileOnly `notifications` 1.9.1),
  used by `RecorderClient.toast` when `useOneConfigNotifications()`; export progress notification
  in `ExportControls`. Untested at runtime: check in OneClient.
- Recording cost: `capture/RecorderStats` (packet and tick nanos); gametest
  `measureRecordingCost` logs MB/min and per-tick/per-packet cost; table in docs/TESTING.md. #6 still
  needs numbers from Hyperion.
- Next: music/looping sounds and microphone (#17), effects (#15), performance baseline (#6).

## 5. Files and modules affected

Everything (initial import): `core/`, `fabric/`, `docs/`, `.github/`, root build files.

## 6. Important decisions

ADRs 0001–0010 in docs/DECISIONS/. Most important for the next agent:
- Capture at `PacketDecoder` (ADR 0004): bytes are exact; phase comes from the decoder.
- Pause freezes the clock but keeps capturing packets (FORMAT.md "Time").
- `core` must stay Minecraft-free.
- Clean-room rule (ADR 0005): original code only.

## 7. Known bugs and blockers

- The editor previews blends with the outgoing clip held still (the export blends the moving
  pictures). Without a kept picture (seeking straight into a blend) it uses the filmstrip picture.
- `FilmstripFill` steps the replay while the editor is idle; gametests turn it off with
  `-Dreizo.noFilmstripFill=true` (fabric/build.gradle.kts) and on only in `composeStudio`.
- ComposeScreen calls `handleKeyPressed` before Compose sees a key, so the editor tracks text
  field focus itself (`typing`) to keep shortcuts out of text fields.

- Mid-session recordings: the start snapshot covers chunks, entities, tab list, time, weather and
  border, but not scoreboards, boss bars or map data yet.
- Fabric's play DISCONNECT event fires on the Netty thread and Minecraft drops queued client tasks
  while disconnecting; `stopRecording()` is therefore thread-safe and called directly. Keep it that
  way (a regression made the first gametest hang).
- Default key is Shift+R: the base key R is a vanilla key mapping, the modifier is the
  `toggleModifier` setting (`KeyModifier`), because vanilla key mappings have no modifiers.
- HUD indicator not yet visually checked on real hardware (only rendered under Xvfb).
- Empty private repo `TheXykril/rewind` exists from before the rename; the owner should delete it
  (the session could not rename or delete repositories).
- Cloud environment note: the session's environment needed Fabric/Mojang hosts allow-listed
  (done 2026-11-22). The Mojang session server is not reachable, which only produces harmless
  auth errors in dev logs.

## 8. Test results

2026-12-01, cloud box, editor studio round two (`feat/editor-studio`): spotlessCheck, core tests,
all five versions compile; gametests 26.3 and 1.21.11 **pass, 30 OK lines each** (composeStudio
now also checks the blend preview picture, the background filmstrip fill and the shortcut sheet).

2026-11-30, cloud box, editor studio (branch `feat/editor-studio`, on `fix/pov-hand-menus`):
- spotlessCheck, `:core:test` (adds `KeyframeMotionTest`, `TransitionTitleTest`,
  `TransitionJoinTest` with a real FFmpeg) and compile of all five versions: pass.
- Gametests at 320x240: 26.3 **pass, 30 OK lines**; 1.21.11 **pass, 30 OK lines**, both adding
  `composeStudio` and `exportTransitions`. Screenshots at 1280x720 reviewed (title inspector,
  transitions, ruler).
- Seen once on 1.21.11: after a failed check the client did not exit and ran into the 40 min
  `timeout`. Always wrap gametests in `timeout`.

2026-11-23, cloud box, export levels (branch `feat/export-levels`):
- `./gradlew build`: pass. Gametests: all pass (20 OK lines); `exportVideo` exports at sound 50%.
  The settings screenshot at 320x240 was partly covered by a chat-verification toast, so the
  three-button row (Sound, Music, Motion blur) still needs a look on a real window.

2026-11-23, cloud box, main menu entry (branch `feat/main-menu-entry`):
- `./gradlew build`: pass. Gametests: all pass (20 OK lines), adding `checkMainMenuEntries`;
  screenshot `reizo-replacement-main-menu` checked: "Replays" sits in the top-left corner.

2026-11-23, cloud box, server switches (branch `feat/server-switch`):
- `./gradlew build`: pass (`PlaybackTest.serverSwitchBecomesAReconfigureEntry`). Gametests: 19
  OK lines, all pass. `recordOnDedicatedServer` now switches the player to configuration and back
  (`switchToConfig` and `returnToWorld`, what `/debugconfig` does), checks the recording carried
  on, plays back into the second world (second pig), seeks back before the switch, and
  `exportAcrossServerSwitch` exports the whole replay at 10 fps: 65 of 65 frames.

2026-11-23, cloud box, followed sounds (branch `feat/followed-sounds`):
- `./gradlew build`: pass (`AudioTest` adds looping, stopping, moving and pitch changes).
  Gametests: 18 of 18 pass; `exportVideo` plays a looping click that moves 8 blocks past the
  camera and is stopped after 20 ticks: followed from 2050 to 3050 ms with 20 path points, and
  the click starts again at least 3 times in that second of the MP4's sound track. Without an
  audio device the sound engine does not tick sounds, so the test ticks it; on Hyperion check a
  minecart ride and music in an export by ear.

2026-11-22, cloud box, export settings (branch `feat/export-settings`):
- `./gradlew build`: pass (75 unit tests). Gametests: pass, adding the settings screen from the
  pause menu and `exportRegionVp9` (24 VP9 frames for 1150..3450 ms at 10 fps). By hand: the
  libx265 (with scaling), libsvtav1 and libvpx-vp9 command options encode 30 test frames.

2026-11-22, cloud box, path display and roll/FOV (branch `feat/path-visualization`):
- `./gradlew build`: pass (72 unit tests). Gametests: pass (twice for the camera restore), adding
  `checkFreeCamera` and a camera-position check after a backwards seek. Screenshot
  `reizo-path-display` checked: curve, boxes, arrows and the current-position dot are drawn.

2026-11-22, cloud box, timeline editor (branch `feat/timeline-editor`):
- `./gradlew build`: pass (72 unit tests). Gametests: pass, adding `checkTimeline` (Y opens the
  editor; mouse drag moves a keyframe; Ctrl+Z/Ctrl+Y; I and Shift+I; Space pauses and resumes; a
  ruler click seeks; project saved). Screenshot `reizo-timeline` checked: panel, ruler, keyframes,
  playhead and wrapped buttons look right at 320x240.

2026-11-22, cloud box, OneConfig page (branch `feat/oneconfig`):
- `./gradlew build`: pass (59 unit tests). OneConfig could not be loaded at runtime here (its
  dependencies' repositories are blocked by the cloud proxy), so the page itself is untested.

2026-11-22, cloud box, video export (branch `feat/video-export`):
- `./gradlew build`: pass (59 unit tests). Gametests: pass, adding `exportVideo` (93/93 frames,
  a middle frame shows the recorded player walking, HUD hidden).

2026-11-22, cloud box, camera keyframes (branch `feat/camera-keyframes`):
- `./gradlew build`: pass (55 unit tests). Gametests: pass, adding `checkCameraPath`.

2026-11-22, cloud box, start snapshot (branch `feat/mid-session-snapshot`):
- `./gradlew build`: pass (44 unit tests). Gametests: pass; the walking (mid-session) replay now
  loads chunks and leaves the loading screen.

2026-11-22, cloud box, seeking (branch `feat/replay-seeking`):
- `./gradlew build`: pass (42 unit tests). Gametests: pass, adding seek checks in
  `checkReplayControls` (keys) and `checkSeeking` (positions after back/forward seeks).

2026-11-22, cloud box, replay browser (branch `feat/replay-browser`):
- `./gradlew build`: pass (40 unit tests). Gametests: pass, adding `browseAndPlay` (title screen
  button → browser lists recordings → Play starts the replay) and the pause menu "Start recording"
  button starting the walking recording. Screenshots in `fabric/build/run/clientGameTest/screenshots`.

2026-11-22, cloud box, camera and controls (branch `feat/replay-camera-controls`):
- `./gradlew build`: pass (37 unit tests). Gametests: pass, all scenarios plus
  `checkReplayControls` (V cycles POV/follow/free with matching camera entity and perspective; K
  freezes the client tick manager; `]` sets tick rate 40, `[` back to 20).

2026-11-22, cloud box, recorded player (branch `feat/playback-recorded-player`):
- `./gradlew build`: pass (37 unit tests). Gametests: pass, all 5 scenarios. `playBackWalk`:
  recorded player entity ended at the recorded end position (mid-session recording, synthesized tab
  entry); `playBack`: camera is a spectator with its own UUID, recorded player has the recorded
  UUID; leaving the replay ends it within a tick.

2026-11-22, cloud box, playback slice (branch `feat/playback-replay-server`):
- `./gradlew build`: pass (37 unit tests).
- `xvfb-run -a ./gradlew :fabric:runClientGameTest`: pass. `playBack`: 94/94 play packets delivered
  over 3.7 s, 49 chunks loaded, replay player has the recorded UUID, replay not recorded,
  connection closed cleanly on disconnect.
- Not tested: playback of multiplayer recordings, long recordings, manual visual check.

2026-11-22, cloud box (Ubuntu 24.04, JDK 21.0.13, Mesa llvmpipe under Xvfb):
- `./gradlew build`: pass (34 unit tests, 0 failures).
- `xvfb-run -a ./gradlew :fabric:runClientGameTest`: pass, 2/2
  (`recordFromJoin`: config=34 play=242 packets, all decode; `recordMidSessionWhileWalking`:
  45 local player frames, player moved, incomplete flag correct).
- Recording size sample: 2.2 s mid-session walk = 23 KB archive (158 KB uncompressed stream).
- Not tested: multiplayer server, real crash, real GPU/hardware, Wayland, OneClient pack, performance.

2026-11-22, Hyperion (owner laptop: Arch Linux, Hyprland on Wayland, Intel Arc Meteor Lake-P iGPU,
i915 driver, no NVIDIA), branch `feat/recording-foundation` at c72bb9e:
- Environment: JDK 21.0.13 (Arch `java-21-openjdk`) is present; the default `java` on PATH is
  sdkman Temurin 25, and `java-27-openjdk` is also installed. FFmpeg has libx264, libx265,
  SVT-AV1, VAAPI (h264/hevc/av1/vp9), QSV, Vulkan and NVENC/AMF encoders listed. `glxinfo` and
  `vainfo` are not installed; `nvidia-smi` fails (no NVIDIA hardware).
- Gotcha: `~/.gradle/gradle.properties` sets `org.gradle.java.home` to sdkman Java 25, which
  overrides `JAVA_HOME`. Run Gradle with `-Dorg.gradle.java.home=/usr/lib/jvm/java-21-openjdk`.
- `./gradlew build -x spotlessCheck`: pass (34 unit tests, 0 failures).
- `spotlessJavaCheck` fails locally on every file with `NoSuchMethodError ...
  Log$DeferredDiagnosticHandler.getDiagnostics()` even with the daemon on JDK 21.0.13 (CI passes
  the same check on Temurin 21.0.13). Cause not found yet; likely a local classpath/JDK mix-up.
- `./gradlew :fabric:runClient`: client starts on Wayland, "Recorder ready" logged. Only error is
  the missing `libflite` narrator library (harmless). F9 not tested: nobody at the keyboard.
- `:fabric:runClientGameTest`: first world loaded and "Recording started ... complete from join:
  true" logged, then the run stalled at about 1 FPS in `glfwSwapBuffers` because the laptop
  display was off (DPMS). Rerun with the screen on (2026-11-22, by the Hyperion session): **pass,
  2/2 in 24 s**.

## 9. Uncommitted or unpushed changes

`feat/editor-studio` is pushed; its PR is stacked on #95 (`fix/pov-hand-menus`) and #94.

None at the end of this session (everything pushed).

## 10. Next recommended actions

- Owner: merge #94, #95, then the editor studio PR (#96), and try the editor (titles,
  transitions, keyframe motion, shortcuts sheet). Next ideas: moving blend preview (render the
  outgoing clip into a second target), effect and sound lanes, image overlays.

1. Owner: delete the empty `TheXykril/rewind` repo. (PR #20 is merged.)
2. Owner on Hyperion (Arch/Hyprland): run and paste results of
   `java -version; gh auth status; ffmpeg -hide_banner -encoders | grep -E "264|265|av1|vaapi|nvenc|qsv"; glxinfo -B | head -20; vainfo 2>&1 | head; nvidia-smi 2>&1 | head -5`
   then `./gradlew :fabric:runClient` and walk through docs/TESTING.md manual checklist.
3. Next agent: finish #7 (recorded player reconstruction, spectator-style camera player), then #9,
   #8, #10. M1 leftovers: #4 "Multiplayer recording gametest", #2 "Pause-menu recording controls".

## 11. Relevant GitHub issues and pull requests

- Repository: https://github.com/TheXykril/reizo (public)
- PR #20: initial recording foundation (branch `feat/recording-foundation`); tracks issue #1.
- Milestones M1–M8 with issues #1–#19.


## 12. Warnings for the next agent

- Never name a Reizo method or record field `text` or `item`: Stonecutter's reverse renames turn
  `.text(` into `.drawString(` on 1.21.x (why `Title.words` is not `Title.text`).
- 26.x gametests under Xvfb need `mesa-vulkan-drivers` and `XDG_RUNTIME_DIR`; without them the
  client hangs with no backend. Always run gametests under `timeout`.

- The repository is public (owner-approved). Do not publish releases without approval.
- Loom 1.18+ needs Java 25; staying on 1.17.21 keeps Java 21 working. Upgrade deliberately (ADR).
- When writing mixins, read the generated Minecraft sources first
  (`./gradlew :fabric:genSourcesWithVineflower`); names are Mojang mappings.
- Gametests: never block the test thread waiting on the game; use `context.waitFor(...)`.
- The file magic is `REISTRM\0`; the block magic `RTBK` is unrelated to the name and stays.
