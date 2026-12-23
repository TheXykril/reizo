# Changelog

All notable changes are documented here. Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
Versioning: [Semantic Versioning](https://semver.org/). Before 1.0.0, minor versions may break
compatibility.

## [Unreleased]

- Minecraft 26.4.1 support (a separate jar, like the other versions). Recordings made in 26.4 play
  in it too.
- Reizo now needs OneConfig 1.12.1 and PolyCompose 3.2.2 or newer, the versions OneClient ships.
- Minecraft 1.21.10 is no longer supported: OneClient and OneConfig dropped it. 0.1.0-alpha.1 stays
  available for it.
- Reizo's screens keep in step with OneConfig's menu at low GUI scales, where it now gets smaller.
- Slow motion and time-lapse are now speed keyframes on their own Speed lane: set a speed at any
  moment and it ramps smoothly to the next keyframe, across clips. Older projects keep their
  speeds.
- Playing from one clip into the next no longer jumps when the second starts where the first ended.
- Time-lapses and fast replay speeds now really speed the world up: mobs, animations, particles
  and the sky no longer lag behind.
- The free camera flies at the same speed in slow motion and time-lapse as at normal speed.
- Game sounds follow the speed: lower in slow motion, higher when sped up, and silent in fast
  time-lapses. The Speed panel has a choice for this (Auto, Follow, Keep, Mute).
- Titles can use any colour and opacity: the colour swatch opens OneConfig's colour picker, and
  the quick colours stay beside it.

- The editor's right panel is tidier: each group is a card, every setting sits on one row with its
  label, control and keyframe diamond in line, long button grids became drop-down lists, help text
  moved into hover tips, and settings few edits need wait behind "More".

## [0.1.0-alpha.1] - 2026-12-07

The first public alpha. Expect bugs, and keep backups of recordings you care about: the recording
format may still change before 1.0.

- Record from the pause menu or a key, with auto-record on join, a rolling buffer to save the last
  few minutes, markers, and crash recovery.
- Replay library on the title screen and in the pause menu.
- Free camera, follow any player, or watch through their eyes with their hotbar and inventory.
- Editor with clips, camera paths and shots, titles, transitions, color and depth of field, time
  of day and weather, and speed ramps.
- Frame-by-frame video export through FFmpeg, with presets for YouTube, Shorts, TikTok and Reels.
- Settings in OneConfig and a recording indicator in the HUD editor.

Please report bugs on the issue tracker.

## [Pre-release development]

### Added

- A live preview in the export settings: the replay framed at the chosen size, with where the
  hotbar sits and what phone apps cover, and a slider to pick the frame (ADR 0041).
- Upload presets for YouTube, YouTube 4K, Shorts, TikTok and Instagram Reels, and an adjustable
  shutter angle for motion blur (ADR 0037).
- Camera shake presets (impact, explosion, footsteps), shakes from the recording player's hits
  and damage, and an automatic shake for explosions near the camera (ADR 0038).
- Freeze frames that hold the picture, zoom in on the recording player and highlight them
  (ADR 0039).
- Caption styles (outline, glow, pill), text animations (word by word, karaoke, bounce, slide,
  wave, slam), a short-video caption preset and captions made from the recording's chat
  (ADR 0040).
- Vertical (9:16) video: the HUD is sized for a phone-wide picture and the hotbar, bars and chat
  sit above the band phone apps cover with captions (export setting, on by default) (ADR 0036).

- Drag camera path keyframes in the editor's viewer: along the ground, or up and down with Shift
  (ADR 0035).

- Auto-edit: one click builds a first cut from the recording's best moments (hits, damage, deaths,
  level-ups, speed, big drops, markers), cut to the music's beat; highlights show on the markers
  lane (ADR 0034).

- Cut to the beat: music shows its tempo and a tick per beat, drags snap to beats, and "Cut to the
  beat" moves every cut between clips onto the nearest beat (ADR 0033).

- Name tags that follow a player over their head and lower-third cards with an accent stripe,
  from the player's right-click menu or the titles lane (ADR 0032).

- Lens settings: lens distortion and chromatic aberration in Look, focal length (mm) with 14-135
  mm presets for keyframes, automatic focus that follows the player the camera path aims at, and
  framing guides (Z: thirds and safe areas, 9:16, 1:1, 2.39:1) over the editor's viewer (ADR 0031).

- Camera takes: press X in the editor, fly the camera while the replay plays, and the flight is
  kept as a smooth camera path. Multicam: press M, then 1 (camera path) or 2-9 (players, Shift for
  their view) to cut live; the cuts land on the camera track (ADR 0030).

- Clip speed: slow motion (down to 0.05x), time-lapse (up to 50x) and smooth speed ramps, with
  a "Slow-mo here" preset, in the editor preview and in exports (ADR 0029).

- Follow camera framings per shot: Behind, Shoulder left/right, Side, Front, High and Orbit, with
  distance, height, smoothness, angle and hand-held shake. The follow camera pulls back at speed,
  keeps jumps from bobbing the picture, cuts after teleports, keeps a fight partner in the picture
  and eases back out after walls (ADR 0028).
- Camera path: keyframes can keep the camera looking at a player, the path can run at an even
  speed, hand-held shake per keyframe, and ready-made moves (Orbit, Dolly in/out, Dolly zoom,
  Crane up, Fly-by) from the player menu or the inspector.
- With nothing selected, the inspector shows the camera shot under the playhead.
- In replays and videos OneClient's "now playing" widget shows the music added in the editor's
  Media panel at that point of the timeline: the song title, artist and cover from the file's tags
  (the file name when it has no title), with its progress following the timeline. Before the first
  track it waits paused at the start; between and after tracks it shows the last one paused at its
  end.
- Recordings keep the game's memory use and the battery (while OneClient's battery widget is in
  use), once a second. In replays and videos the memory and battery widgets show them as they
  were.
- Recordings keep the player's attacks and how far they reached. In replays and videos OneClient's
  reach widget shows the recorded player's hits, and the combo widget counts their combos (from
  the recorded damage events), both timed by replay time.
- Recordings keep which movement and mouse keys the player held and their clicks. In replays and
  videos OneClient's keystrokes and clicks-per-second widgets show the recorded player's keys and
  clicks (counted over the last second of replay time, so pausing, seeking and exports show what
  they did then), and the mouse strokes widget's raw mode follows how they turned. The viewer's
  own keys no longer light up the keystrokes widget. Older recordings leave these widgets live.
- OneClient's HUD widgets show the recorded player in replays and videos instead of the camera:
  position, facing, direction, speed, biome, block above, armor, inventory, item counter, held
  item lore, potion effects, saturation, player head, player preview, ping and mouse strokes'
  turning. Recordings now also keep the main inventory for the inventory and item counter
  widgets (older recordings show the hotbar only). Shader pack and resource pack widgets keep
  showing the packs in use now, so they can be switched in the editor.
- Exports start straight from the editor and show a render screen: a live picture of the frames,
  the phase, a progress bar with percent, time left, frames done, elapsed time, render speed and
  file size, with Cancel (press twice) and, at the end, Open folder and Back to editor
  (ADR 0027).
- World changes in a replay show a loading screen before the old world is dropped and keep it
  up until the player the camera is on has loaded, so the view does not jump; the editor comes
  back afterwards.
- Smooth camera transitions now happen at the end of the selected shot (or keyframe stretch) and
  finish exactly where it ends; the player's body fades as the camera nears their head.
- The editor's single-key shortcuts are key bindings (Controls, "Replay editor"); buttons and the
  shortcut sheet show the keys as bound.
- Camera path keyframes have a "Smooth transition onto the path" setting too: when a shot ends
  and the path takes over in that keyframe's stretch, the camera glides onto the path (ADR 0026).
- Camera track: a shot can glide in smoothly from the view before it ("Smooth transition in" in
  the shot's settings: 0.5, 1 or 2 s). Going from follow into a player's view, the camera moves
  to their head and turns to where they look instead of jumping (ADR 0026).
- Server switches and transfers start the loading screen as soon as the old server lets go,
  instead of leaving the old world frozen while the next server was being joined. The loading
  screen stays up until the next world arrives at its recorded time.
- Editor: changing a setting of a selected shot, title, clip or keyframe shows at once, also while
  paused (it waited for the item to be selected again).
- After a backwards seek the recorded player keeps their second skin layer (hat, jacket, sleeves).
- Seeking back inside a later world (after a portal or a server switch) plays in place without
  the loading screen, as in the first world (ADR 0021 amendment).
- Camera paths keep to the world their keyframes were set in; in another world the live camera
  films instead, and the path is drawn only in its own world.
- Player view after a world change: until the recorded player's entity arrives, the camera waits
  at their recorded eye position, look and field of view, so nothing jumps when they appear.
- Player view: a recorded inventory is drawn where the game draws open screens, so menu blur mods
  (Blur+, as OneClient sets it up) blur and shade behind it exactly as for a real screen. Blur+
  no longer blurs and shades it a second time on top, which flickered. The replay bar stays above.
- Player view: the recorded mouse pointer uses the desktop's own cursor theme on Linux
  (XCURSOR_THEME, its inherited themes and XCURSOR_SIZE); elsewhere the classic arrow.
- Player view: the recorded field of view holds across a world change instead of dropping to the
  viewer's for a moment.
- Player view: Custom Block Highlight's outlines show on every block and entity the viewed player
  looked at (it asked the spectator camera's game mode and outlined only containers).
- Player view: the hand's sway trails the look and springs back to rest like the game's, instead
  of drifting and snapping back.
- Player view: sprint and speed widen the view by the viewer's own FOV effects setting; view
  bobbing already follows the viewer's setting.
- Player view: recorded inventories use the game's own in-game background (no extra blur or
  second shade), and the mouse pointer and hovered slot glide between samples instead of stepping
  each tick.
- A replay pauses at its end; playing it there starts it again from the beginning, and jumping
  elsewhere plays from there.
- Player view: the recorded mouse pointer shows over inventories, as a system-style arrow.
- Player view: the hand sways from the recorded look, dips after an attack like the game's, and
  shows the skin's second layer. Outlines show on every block and entity, not only containers.
- The editor's title bar shows Reizo's icon; Reizo's OneConfig entry has a monochrome icon.
- Player view (POV): block and entity outlines (the game's and client mods' own styles) and
  "looking at" displays show what the viewed player looked at, picked from the recorded view.
- Player view: a villager's trading screen shows the trades the player saw.
- Player view: the hand zooms with the recorded player's zoom instead of staying put.
- Player view: the recorded inventory and container screens no longer flicker.
- The World lane shows every keyframed setting (brightness, shadows and the rest), not only time
  and weather. Look and World keyframes can be dragged, deleted with Delete once selected, and
  deleted from their right-click menu, like camera keyframes.
- Camera track (ADR 0025): a "Camera" lane on the timeline says which camera films each part of
  the video: the camera path, following a player, or a player's own view. Shots can be added from
  the lane's + (it films what the viewer shows), its right-click menu or the player menu, then
  moved, trimmed, split and changed. Exports use it; the editor's Preview button (B) plays it.
- Right-click a player in a replay or in the editor's viewer for their menu: Follow, First-person
  view, Hide, and "add a Follow/First-person shot from here". Any player can be followed or viewed,
  not only the recorded one.
- Shift leaves a followed or viewed player for the free camera, as in spectator mode.
- The editor's viewer fills the width: the timeline takes the height left over, its top edge can
  be dragged (double-click to fit again), and the properties panel can be hidden.

### Removed

- The editor's Free/POV/Follow/Path buttons (replaced by the player menu and the Preview button).

### Changed

- The hand in player view (POV) wears the recorded player's skin and arm model (wide or slim)
  instead of the replay camera's, and sits where a normal first-person hand does: it no longer
  swings round to the middle of the screen when the player has turned around.
- Exact movement in player view (POV) moves only the camera, not the viewed player's body in the
  middle of drawing the world, which with shaders lost shadows and cost frame rate. It applies to
  the recording player only: POV on another player no longer jumps to the recording player.
- The crosshair shows all the time in player view (POV), as it did for the player; before, it only
  showed over entities and containers, as for a spectator. The hand and the crosshair in POV each
  have a setting ("Hand in POV", "Crosshair in POV").
- Player view (POV) moves and looks exactly as the recorded player did, frame by frame, instead of
  smoothed like other players. Recordings now keep the view of every frame, with the field of view
  (sprinting, zoom) and F5 perspective, and POV follows those too. Each has a setting ("Exact
  movement in POV", "Recorded FOV in POV", "Recorded F5 view in POV"), all on by default.
  Older recordings get the exact movement from their per-tick samples.
- Going back in a replay is much quicker in long recordings: seeks leave out chunk and entity data
  that a later packet replaces or removes, and old stop-sound packets (ADR 0024).
- Recordings carry a small picture of every second, taken while recording, so a recording opens
  in the editor with its clip filmstrips already there. Older recordings still get theirs from the
  editor's background fill and the disk cache.
- Clip pictures are kept on disk per recording (reizo/cache/thumbnails), so a replay opened again
  shows its filmstrips at once.
- Replays open paused at their start (setting "Start replays paused", on by default). The replay
  bar shows the pause key (K, rebindable in Controls) so playback can be paused and played without
  the editor.
- While the editor fills clip pictures in the background, the playhead and time bars stay at the
  real playback time instead of sweeping from start to end.

- The camera path in the world is drawn as camera gizmos: each keyframe is a small camera whose
  frame shows where it looks, its FOV and its roll; the curve shades from the theme accent and
  ticks each second; the keyframe under the playhead is highlighted; the live camera is hidden
  when the view is looking through it.
- Reizo has a mod icon, an R monogram with a play button (mod lists and OneConfig's mod card), and
  the same mark in the editor's title bar.
- Only the new editor remains: the classic editor, its setting, and the old replay browser,
  export and settings screens are gone. OneConfig and PolyCompose (as in OneClient) are now
  required (ADR 0023).
- Every Reizo screen follows OneConfig's (OneClient's) UI scale and fits the window the way
  OneConfig's own menu does, instead of drawing at one unit per window pixel.
- A studio look throughout: icon tools with tooltips and OneConfig's hover and press, a title bar
  with the project name, a transport with real play, pause and step buttons and a steady timecode,
  coloured lane headers with icons, clips and titles with depth (shadow, sheen, coloured edge,
  name pill, grip handles), outlined keyframes, a playhead with a pointed head, a hover time on the
  ruler, and a framed program monitor.
- The replay browser is a library: tiles for each recording, and a details pane with length,
  place, size, markers and Play, Rename and Delete.
- The export dialog has sections, one-click presets (1080p 60, 4K 60, Vertical, Cinematic 24) and
  an output summary showing the frame's shape, size, frame rate, format and length.

### Added

- The editor's timeline is now a full studio timeline: lanes for markers, clips (with pictures of
  the clip), titles, camera, look, world and music; a toolbar with +Keyframe, Split, Transition,
  +Text, Delete, In/Out, Snap and a zoom slider; snapping; right-click menus on every lane; a hover
  line and a time label on the playhead (ADR 0022).
- Transitions between clips: dip to black or white, crossfade, wipe, slide and circle, with a
  length. Click the badge between two clips or use the clip inspector. Exports blend them with
  FFmpeg; the editor previews dips and plays blends as a cut.
- Titles over the video: presets (Title, Lower third, Subtitle, Caption), colour, size, style
  (plain, shadow, box), alignment, place and animations (fade, rise, type, pop). Press T or
  +Text; drag them on the timeline; edit them in the inspector. They show in exports.
- Per-keyframe motion: each camera keyframe picks its curve (smooth, linear, hold for a cut) and
  easing (none, in, out, in-out), with a timing graph in the inspector. Keyframe position, angles
  and FOV can be typed in.
- Editor keys: T adds a title, Ctrl+D duplicates the selected title, J/K/L shuttle.
- The editor previews blend transitions (fade, wipe, slide, circle): the outgoing clip's last
  picture is mixed over the incoming clip while the blend lasts.
- Clip pictures for parts nobody has played yet: while the editor sits paused and untouched, it
  makes them in the background and puts the playhead back. Any click, key or scroll stops it.
- Empty lanes say how to fill them, and "?", F1 or the Shortcuts button shows every shortcut.

### Fixed (editor studio)

- Typing in a title or number field no longer triggers editor shortcuts (T, Space, Delete...).
- Double-clicking a title on the timeline puts the cursor in its text, ready to type.
- An export could wait forever after a recorded server switch while the new world loaded.

### Changed

- Seeking backwards keeps the world on screen: no loading screen, the editor stays open and the
  camera stays where it is (ADR 0021). Jumping ahead no longer plays every sound on the way.
- In the editor, hold right-click over the world to fly the camera with WASD, Space and Shift;
  the mouse wheel changes the speed.
- More editor keys: Home and End jump to the video's start and end, `,` and `.` step one game
  tick (Shift: previous and next marker), Up and Down jump to the previous and next camera
  keyframe.
- Replays open in memory, like a singleplayer world, instead of joining a local server: no
  connecting screen and no network port (ADR 0020). The game's terrain loading screen shows while
  the replay loads.

### Fixed

- Exports looking through the recorded player's eyes show the game's HUD as they saw it:
  crosshair, block and entity outlines (also from outline mods), hotbar and open inventory (on
  26.3 the inventory was left out while the render screen was up). Other
  camera views stay clean, and the replay's own bar never shows.
- World and server switches during an export keep the render screen in the window (the game's
  loading screen took its place). The video shows the loading screen in the recorded player's
  view, for as long as the recording took to get into the new world; other views hold their last
  picture. Until the camera's player is in the new world the video holds too: the camera looked
  at the world from below before.
- Frames read back from the graphics card out of order are kept; they were replaced with copies of
  the frame before, which made videos stutter.
- The HUD, screens and text in an export take the same share of the picture as in the window with
  your GUI scale setting, whatever the output resolution; a different resolution made them bigger
  or smaller.
- After a frame was taken without the client's answer (a stuck moment), later frames wait for it
  again as soon as it answers; the replay ran ahead of the picture for the rest of the export.
- In the recorded player's view the video shows a loading screen (the portal's look for the Nether
  and the End) while their player is not in the new world yet, even when the game showed none
  (also for first-person shots on the camera track), and
  waits up to 15 s of the replay for them instead of 3 s.
- Shader pack animations (swaying leaves, water) in an export move at the video's pace; they ran
  as fast as the export rendered, several times too fast.
- OneClient's HUD clocks show the time of day the recording was made at during a replay and in
  its videos, and FPS counters show the frame rate the player had while recording. Recordings now
  keep that frame rate (`PLAYER_HUD` gains an optional `fps`); older ones show the live one.
- On 26.3 the window shows the export scaled to fit and centred, render screen included; a picture
  smaller than the window sat in its corner.
- Replays no longer open the End's credits when the recorded player leaves the End; they covered
  the replay and stopped an export there.
- An export no longer hangs when a frame never comes back from the graphics card (seen after
  leaving the End with many mods): the last picture stands in for it. When the game stops
  confirming that it applied a frame's part of the replay, the export goes on after 6 s without
  the confirmation instead of waiting for good. An export that stops moving now logs what it
  waits on.
- The render screen comes back after a world or server switch during an export; it stayed
  gone once the game's loading screen closed.
- An export no longer stays stuck on the loading screen when the next world takes more than two
  seconds to arrive after a server switch.
- An export started from the editor no longer waits for the editor to be closed.
- On 26.x a cut between camera shots no longer shows one frame of the previous view, in the
  editor and in exports.
- Exports larger than the window: the screen, HUD and titles cover the whole video frame, and the
  window goes back to its own size afterwards.
- Camera mode switches no longer flicker: each frame reads the replay time once, so a cut between
  shots can no longer fall halfway through a frame and draw it with the shot before. A glide into
  a follow shot hands over to the follow camera where it arrived instead of placing it again.
- Leaving POV with a smooth transition hides the player's HUD as the camera starts moving out.
- The loading screen of a world change in a replay looks like the game's own again (it showed a
  small "Loading world…" box over the old world).
- Gliding into or out of POV starts and ends on the exact recorded view and field of view, so the
  camera no longer jumps where the player's HUD appears or goes.
- Replays open at 0:00: the time spent loading the first world is played again once it shows.
- After a world change the loading screen no longer stays up for several seconds when the camera's
  player is already there (it was held until a timeout); the wait for that player is at most 3 s.
- The player's body fades over a longer distance going into and out of POV.
- HiDPI windows: Reizo's screens fitted OneConfig's layout to the framebuffer instead of the
  window, so the editor drew up to twice its size (huge top bar, small viewer, clipped transport).
  The replay bar now follows OneConfig's UI scale like the editor's transport instead of looking
  tiny. The timeline takes at most half the height; the fly hint fades out after a few seconds.
- Opening Properties > Settings in the editor no longer closes it with "The UI hit a rendering
  error": mod settings without a usable range are left out, and sliders never get a value that
  is not a number.
- The recorded player's hand shows in POV with a shader pack on (Iris drew no hand for the
  spectator camera) and inside the editor's viewer.
- The editor's background clip-picture fill is out of sight and silent: the viewer holds its
  picture from the first step (it could stay uncovered before), small windows are covered too,
  and world sounds are muted until the playhead is back.
- Replays of recordings started mid-session no longer drop with "Network Protocol Error" when a
  painting was nearby. The start snapshot sent paintings and item frames facing down; it now
  builds every spawn packet the way the server does, and playback repairs older recordings.
- In a Reizo replay, Esc opens OneClient's own pause menu (with Reizo's replay buttons in it)
  instead of the vanilla one, so Settings opens at its usual size too.

- Moving the editor's playhead back (or opening the editor) no longer closes the editor and drops
  the camera into the ground. Rewinding played the recording's start respawn again, which the
  game answered with its loading screen and a new camera at the world origin. The editor also
  comes back by itself after a recorded change of world.

- Replays recorded on server networks no longer end at once with "Connection Lost /
  Disconnected". Such servers send a plugin message before the world's login packet, and the
  recorder kept that message instead of the login. Recordings already made this way open again.

- Clicking keyframes on the look and world lanes, and keyframes added while the editor was open,
  could miss: the timeline's mouse handling kept the lists and size from when it opened.
- The recorded player's hand and held item show in player view (POV), with arm swings, eating,
  drinking and bows, and in POV exports.
- Recorded inventories and containers in player view now have the game's blurred, darkened
  background, like the real screen, instead of sitting flat on the world.
- Recordings from networks that move you between servers or worlds play back: the replay no
  longer shows an error pop-up at the switch, the camera follows into the new world, and follow
  and POV views stay on. A server transfer no longer ends the recording.
- The recorded player now shows the second skin layer (hat, jacket, sleeves, trousers) in replays.
  The server sends it before the player appears in the replay, and it was dropped.
- Breaking blocks shows in replays: the cracks, the block's break particles and sound, and the
  particles mining knocks off. Placing sounds and the recorded player's footsteps are heard too.
  The server sends these to other players only, so they are now recorded from your own client.
- Eating, drinking or blocking with the off hand shows on the right arm in replays.
- The recorded player's arm swings again in 26.3 replays (26.3 sends swings in a new packet).

- A chest or other container the recorded player opened no longer opens on the viewer's screen
  during a replay (where it stayed open and took over the controls).
- The settings screen fits at GUI scale 3 on a 720p window again.
- Exporting a multiplayer recording from its very first moment waited forever on the loading
  screen.
- Silent sounds no longer count as the start of an export's audio (seen on 26.1.2 and once on
  1.21.10, where a test then measured the wrong sound).
- Exporting across a recorded server switch could wait forever on the loading screen (seen on
  26.2).
- A backwards seek no longer moves the free camera to the world origin.
- Seeking a paused replay to before its world had loaded left the client on the "reconfiguring"
  screen. Seeks now start no earlier than the recording's first world packet.
- Seeking backwards in the editor (or with a Reizo panel open) closed it, because the replay world
  is rebuilt. The editor now comes back once the world has loaded.

### Added

- Clips (ADR 0016, proposed): a Video track at the top of the timeline. S (or the scissors tool)
  splits at the playhead; drag a clip's end to trim it; drag a clip to move it; click a clip and
  press Delete to remove it; the right-click menu splits, deletes, moves clips left or right, or
  resets them. The timeline shows the edited video's time, playback in the editor follows the clip
  order, and export renders each clip frame-exact and joins them into one file. Clips are saved in
  the project and covered by undo. Keyframes stay on replay time, so cutting never moves them.
- A new replay editor look (ADR 0015, proposed): docked panels in a dark theme with a blue accent,
  in the spirit of OneClient. A top bar with play controls, the time, speed, the view (Free, POV,
  Follow, Path), undo and Export; a tool rail; a Scene list of the replay's players and entities
  (click to look at one, click its eye to hide it); an Inspector with Keyframe, Look and World tabs
  (time of day, rain and thunder sliders); and a timeline with separate Markers, Camera, Look,
  World, Entities and Settings tracks. Tab folds the side panels; small windows keep only the top
  bar and the timeline. Text uses the Inter font and shapes have smooth corners, so the editor no
  longer looks like a Minecraft menu. The Inspector's Look tab holds the effects. Numbers are drag fields (drag, Shift for fine steps,
  scroll, double-click to reset), Inspector sections fold, and there is a menu bar (File, Edit,
  View, Camera) and right-click menus on scene rows, the ruler and camera keyframes. The Scene and
  Inspector panels can be dragged out by their title bars to float, and docked left or right.
  The replay browser, settings, export, effects, settings-over-time and rename screens, the delete
  question and the replay bar use the same look (switches, value rows, rounded text fields). Reizo's
  screens lower the GUI scale while open when the window is too small for their layout.
  With OneConfig installed (OneClient), Reizo's UI follows the selected OneConfig theme: its
  colours, light or dark, and its flat, glass or pixel style.
- Hide entities in a replay: press H while looking at a mob, item or player to hide it from that
  moment on (press again to show it). Hidden entities are keyframed switches in Timeline →
  Settings, undoable, saved with the project and hidden in exports too.
- Time of day, rain and thunder can be keyframed in a replay (Timeline → Settings), for night shots,
  storms or timelapses. They show in exports; the recording itself is unchanged.
- Minecraft 1.21.10, 26.1.2 and 26.2 support (separate jars), so every OneClient version from
  1.21.10 up is covered. Only tested by the automated in-game tests so far.
- Recordings made in OneClient note it (and its version) in their metadata.
- The inventory and chest screens the recorded player opened now show in player view (POV) replays,
  with the mouse, hovered item and the item on the cursor. They can be turned off in the settings
  or keyframed in the editor.
- The recorded player's HUD in player view (POV): hotbar with the selected slot and offhand,
  health, hunger, armor, experience and air, as they were while recording. It can be turned off in
  the settings or keyframed in the editor, and shows in exports.
- Minecraft 26.3 support (a separate jar, built from the same sources with Stonecutter). Not
  yet tested by hand. Recordings play only on the version that made them.

- Separate "Sound" and "Music" levels in the export settings.
- "Replays" in the top-left corner of OneClient's main menu, and an "Open replays" key (unbound by
  default) that opens the replay browser from any main menu or in game.
- Server switches behind a proxy (Velocity, BungeeCord) no longer split anything: the recording
  carries on, and the replay switches worlds where the recording did, also when seeking or
  exporting across it.
- Exports now include music, looping sounds and moving sounds (minecarts, elytra, bees): sounds
  follow their source and the camera while they play, and loops repeat until they stop.
- With OneConfig (for example in OneClient): Reizo's messages show as OneConfig notifications, and
  exports show their progress in one. Can be turned off on Reizo's OneConfig page.
- Depth of field (strength and focus distance) and bloom in the Effects panel, keyframed like
  the other effects.
- The recorded player in replays now holds its items, wears its armor and shows its pose
  (crouching, swimming, sleeping) and item use.
- Settings over time (timeline → Settings): keyframe Minecraft's
  brightness, distortion effects, entity shadows and view bobbing, and with OneConfig (for example
  in OneClient) every switch and slider of every OneConfig mod. Your own values come back when the
  replay closes.
- Motion blur for exports (export settings): 4, 8 or 16 renders averaged per frame over a 180°
  shutter.
- Exported videos have the game's sound, rendered in sync from the sounds that play during the
  export ("Sound" in the export settings).
- With OneConfig (for example in OneClient): the recording indicator is also a HUD element
  that can be placed in OneConfig's HUD editor, and the OneConfig page has the shadow recording
  settings.
- Effects for replays and exports (timeline → Effects): exposure, contrast, saturation,
  temperature, vignette and letterbox, keyframed over time.
- Exports are rendered at the chosen size (for example 4K from a smaller window) instead of
  being upscaled from the window.
- Shadow recording (off by default; Settings or OneConfig): keeps the last 30 s to 10 min of
  play in memory without recording, and "Save last …" in the pause menu or the save key writes
  it as a normal recording.
- Export settings screen (pause menu "Export video" or the timeline's Export): size, frame rate,
  quality, format (H.264, H.265, VP9, AV1, and NVIDIA, VAAPI or Intel QSV hardware encoders when
  FFmpeg has them), file name, and the In/Out range.
- Camera path shown in the replay world (G toggles it): the curve, each keyframe with its view
  direction, and where the camera is now.
- Free camera roll (hold U / I) and FOV (hold - / =), reset with 0. New keyframes store both.
- Timeline editor for replays (Y or the pause menu): a panel with a time ruler, markers, camera
  keyframes and the export region. Drag keyframes, box-select, copy and paste, undo and redo,
  zoom and scroll, click to seek, and set the export start and end with I and O.
- Optional OneConfig page (for example in OneClient): open replays, start/stop recording and
  change Reizo's settings from OneConfig. Reizo works the same without OneConfig.
- Basic playback: a recording is played back into the client world through a loopback replay
  server (ADR 0008). Dev-only entry point `/reizo-debug play [file]`.
- Playback shows the recorded player as its own entity, moving as recorded, while you watch as a
  spectator camera.
- Replay browser: list, play, rename and delete recordings, and open the recordings folder.
  Opened with the new "Replays" button on the title screen and in the pause menu.
- Pause menu buttons to start, stop, pause and resume recording.
- Start/stop is now Shift+R by default. The modifier can be changed or removed.
- Reizo settings screen (Replays → Settings): auto-record, indicator, saving the server name,
  start/stop modifier, and a shortcut to key bindings.
- Video export: "Export video" in the pause menu during a replay renders it frame by frame
  (exact timing at any computer speed) and encodes it with your FFmpeg to `reizo/exports/`. The
  camera path plays during the export. Progress shows in the window title; Esc cancels.
- Camera paths in replays: N adds a keyframe at the camera, Delete removes the nearest one, B plays
  the path and J switches smoothing. Keyframes show on the time bar. Each recording gets a project
  that saves the path automatically.
- Recordings started in the middle of a session now include the world as it was at the start
  (chunks, entities, players, time, weather), so they play back with the world visible.
- Seeking in replays: ← and → jump 5 seconds, `,` and `.` jump to markers. A time bar at the
  bottom shows the position, speed, camera mode and markers.
- Replay controls: V switches the camera between free, the recorded player's view and following
  the player; K pauses and resumes; `[` and `]` change the speed (1/8x to 8x).
- Gradle multi-project build: `core` (Minecraft-independent engine) and `fabric` (Minecraft 1.21.11
  client mod), Spotless formatting, GitHub Actions CI.
- Recording stream format v1: CRC-checked blocks, tolerant scanning for crash recovery
  (`docs/FORMAT.md`).
- Recording sessions with a background writer thread, pause (clock freeze), markers, periodic
  metadata refresh and bounded memory use.
- Crash recovery: abandoned recordings are detected with OS file locks and salvaged on startup.
- Packet capture at the client packet decoder (configuration and play phases, byte-exact) plus
  per-tick local player state.
- Configuration cache so recordings started mid-session still contain registries and the login
  packet.
- Start/stop key, optional pause and marker keys, HUD recording indicator, toasts.
- Auto-record on join setting (`config/reizo.json`).
- Unit tests for format, sessions, storage and recovery; in-game client gametests that record a
  singleplayer world and decode every recorded packet with Minecraft's own codecs.
