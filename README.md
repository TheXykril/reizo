<p align="center">
  <img src="fabric/src/main/resources/assets/reizo/icon.png" width="96" alt="Reizo icon">
</p>

<h1 align="center">Reizo</h1>

<p align="center">
  Record Minecraft, replay it with a free camera, and edit it into a video without leaving the game.
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: GPL-3.0-or-later" src="https://img.shields.io/badge/license-GPL--3.0--or--later-blue"></a>
  <img alt="Minecraft 1.21.10 to 26.3" src="https://img.shields.io/badge/minecraft-1.21.10%20%E2%80%93%2026.3-3c8527">
  <img alt="Fabric" src="https://img.shields.io/badge/loader-Fabric-dbd0b4">
  <img alt="Status: pre-alpha" src="https://img.shields.io/badge/status-pre--alpha-orange">
</p>

<p align="center">
  <img src="docs/media/editor.png" alt="The Reizo editor: framed preview, properties panel and multi-lane timeline">
</p>

Reizo is an open-source recording studio for [OneClient](https://modrinth.com/modpack/oneclient-modpack).
It records what your client receives instead of what your screen shows, so a recording can be
opened later and filmed from anywhere: fly a free camera through it, follow any player, step into
their view, then cut the result on a timeline and export it through FFmpeg.

> [!NOTE]
> Reizo is **pre-alpha**. There are no releases yet, and file formats may still change. It is an
> independent project, not affiliated with or endorsed by Lunar Client, Polyfrost, OneClient or
> Mojang.

## Features

### Recording

- **Shift+R** starts and stops recording, or use the buttons in the pause menu. Pause, resume and
  markers have their own keys.
- **Shadow recording** keeps a rolling buffer, so you can save the last few minutes after
  something happens.
- **Auto-record** when you join a world or a server, in singleplayer and multiplayer.
- **Crash-safe**: a recording interrupted by a crash is recovered on the next launch, losing at
  most about a second.
- Starting mid-session captures the loaded world, entities, tab list, time and weather, and server
  switches behind a proxy stay in one recording.

### Replay

- A **replay library** on the title screen and pause menu: browse, play, rename and delete
  recordings, with length, place, version and markers at a glance.
- **Free camera** with speed, roll and field of view. **Right-click a player** to follow them or
  see through their eyes, and press **Shift** to let go.
- **Player view** shows their hand, hotbar, health, hunger, armor and open inventories exactly as
  they saw them.
- **Pause, speed (1/8x to 8x), seek and markers**, with rewinding in place instead of reloading
  the world.

### Editor

- A **studio editor** with a framed preview, an inspector and a multi-lane timeline: clips,
  titles, camera, look, world and music.
- **Clips**: split, trim, reorder and delete, with picture strips and full undo and redo.
- **Camera track**: choose, per stretch of time, whether a camera path, a follow shot or a
  player's view is filming, with smooth transitions between shots.
- **Camera paths** from keyframes with smooth or linear curves and per-keyframe easing, drawn in
  the world while you edit.
- **Transitions** (dip, crossfade, wipe, slide, circle) and **titles** (title, lower third,
  subtitle, caption) with styles and animations.
- **Look**: exposure, contrast, saturation, temperature, vignette, letterbox, bloom and depth of
  field, all keyframeable.
- **World**: keyframe the time of day, rain and thunder, hide any entity, and keyframe Minecraft's
  and OneClient's own settings over time.

### Export

- **Frame-exact rendering** through your installed FFmpeg, at any size and frame rate, independent
  of how fast your computer plays the replay.
- H.264, H.265, VP9 and AV1 in MP4, MKV or WebM, with hardware encoders (NVENC, VAAPI, QSV) when
  your FFmpeg has them.
- **Game sound and music** mixed from the camera's position, with their own volume levels.
- Export a range with In and Out points, several clips with transitions in one video, and optional
  motion blur.

### OneClient

- Settings live on Reizo's page in OneConfig, every Reizo screen follows OneConfig's UI scale, and
  messages show as OneConfig notifications.
- The recording indicator is a OneConfig HUD element you can place anywhere, and a **Replays**
  button sits in OneClient's main menu.

The full list, with what each feature has been tested against, is in
[docs/FEATURES.md](docs/FEATURES.md).

## Requirements

| | |
| --- | --- |
| Minecraft | 1.21.10, 1.21.11, 26.1.2, 26.2 or 26.3. Each version has its own jar. |
| Java | 21 for 1.21.x, 25 for 26.x |
| Mods | Fabric Loader, Fabric API, OneConfig 1.9.3+ and PolyCompose 3.0.6+ (OneClient ships all of them) |
| Export | [FFmpeg](https://ffmpeg.org) on your `PATH`, or its path set in Reizo's settings |

Recordings are saved to `.minecraft/reizo/recordings/` as `.reizo` files. Editing projects are
kept separately in `.minecraft/reizo/projects/`, so a recording is never changed by editing it.

## Building from source

Gradle needs JDK 25. The build fetches everything else, including a Java 21 toolchain for the
1.21.x jars.

```sh
./gradlew build                                           # compile, format check, unit tests, all jars
./gradlew :fabric:26.3:runClient                          # development client for one version
xvfb-run -a ./gradlew :fabric:26.3:runClientGameTest      # in-game tests, headless
```

Jars land in `fabric/versions/<version>/build/libs/`. One source tree builds every version with
[Stonecutter](https://stonecutter.kikugie.dev). See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for
details.

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) and [AGENTS.md](AGENTS.md) first. Changes land through pull
requests, and a feature counts as done only with a test or a recorded manual check.

| Document | Contents |
| --- | --- |
| [docs/PROJECT.md](docs/PROJECT.md) | Vision, principles and scope |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Modules and how they fit together |
| [docs/FORMAT.md](docs/FORMAT.md) | The `.reizo` recording format |
| [docs/FEATURES.md](docs/FEATURES.md) | Every feature, its status and its evidence |
| [docs/ROADMAP.md](docs/ROADMAP.md) | Milestones |
| [docs/DECISIONS/](docs/DECISIONS) | Architecture decision records |

Reizo is written from scratch. It contains no code or assets from Lunar Client, Flashback,
Hindsight or Replay Mod.

## License

Reizo is licensed under [GPL-3.0-or-later](LICENSE).

The editor's font, [Inter](https://github.com/rsms/inter), is bundled under the SIL Open Font
License 1.1 (`fabric/src/main/resources/licenses/Inter-OFL.txt`) and is not covered by Reizo's
license.
