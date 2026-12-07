![Reizo: replays and video editing for OneClient](https://raw.githubusercontent.com/TheXykril/reizo/main/docs/media/banner.png)

Reizo is a replay mod for [OneClient](https://modrinth.com/modpack/oneclient-modpack). You record while you play, and later you can open the
recording, move the camera wherever you like, edit it on a timeline and export it as a video. You
never have to leave the game for any of it.

A recording isn't a video file. It stores what happened in the game, so when you play it back you
can look at it from any angle, not just from where you were standing.

![The Reizo editor](https://raw.githubusercontent.com/TheXykril/reizo/main/docs/media/timeline.png)

## Recording

You can start a recording from the pause menu or with a keybind. If you always forget, turn on
auto-record and it starts by itself when you join a world or server.

There's also a rolling buffer. Leave it on and Reizo keeps the last few minutes in the background,
so if something cool happens you can still save it afterwards.

If the game crashes mid-recording, you don't lose it. Reizo picks it back up next time you launch.

![The replay library](https://raw.githubusercontent.com/TheXykril/reizo/main/docs/media/library.png)

## Watching replays

All your recordings are in the Replays library, on the title screen and in the pause menu.

Once a replay is open you get a free camera you can fly around with. Right-click a player to
follow them, or switch to their first-person view to see exactly what they saw, hotbar and
inventory included. You can pause, slow things down or skip ahead whenever you want.

![First-person view of the recorded player](https://raw.githubusercontent.com/TheXykril/reizo/main/docs/media/player-view.png)

## Editing

The editor sits on top of the replay, so you're editing the real world, not a flat video. Some of
what you can do:

- cut the recording into clips and move them around
- set camera keyframes and have the camera fly smoothly between them
- add titles and transitions
- tweak colors, lighting and depth of field, and change them over time
- make it night, add rain, or hide mobs and players you don't want in the shot

![Editing clips and titles](https://raw.githubusercontent.com/TheXykril/reizo/main/docs/media/editing.png)

## Exporting

Videos render one frame at a time, so they come out smooth even if your PC lags while watching the
replay. Pick a preset for YouTube, Shorts or similar, or set your own resolution and frame rate.
Game sound is included.

![Export settings](https://raw.githubusercontent.com/TheXykril/reizo/main/docs/media/export.png)

## Installing

Download the version that matches your Minecraft and drop it in your mods folder. It needs Fabric,
and OneClient already comes with everything else. To export videos you also need
[FFmpeg](https://ffmpeg.org) installed.

Recordings are saved in `.minecraft/reizo/recordings`. Editing never changes the original
recording.

---

Reizo is free and open source under GPL-3.0-or-later. It's not affiliated with Polyfrost, OneClient
or Mojang.
