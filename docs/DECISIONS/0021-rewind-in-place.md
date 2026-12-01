# 0021: Backwards seeks rewind the world in place

Status: Proposed (2026-11-30). Amends ADR 0008 ("Seeking").

## Context

Since ADR 0008 a backwards seek sends the client back to the configuration phase, the way a proxy
switches servers, and plays the recording again from the start. The client drops its level, so
every backwards seek:

- shows a configuration screen and then "Loading terrain", and closes the editor (Reizo reopened
  it afterwards);
- throws away every chunk mesh and builds the whole world again;
- resets the camera view (free, POV, follow).

In the editor a backwards seek happens all the time: clicking a keyframe, scrubbing the timeline,
the previous-marker button, the left arrow. Xykril found the editor much worse to use than
Flashback, which keeps the world on screen while it seeks (design only, ADR 0005).

## Decision

When the client is still in the level the recording's login made, a backwards seek rewinds that
level in place:

1. `ReplayWorldState` notes what the replay has given the client so far: entities, loaded chunks,
   scoreboard objectives and teams, boss bars and tab list entries. It reads the few leading
   fields it needs from the packet bytes, so nothing large is decoded.
2. On a backwards seek the replay server sends packets that empty those (remove entities,
   objectives, teams, boss bars and tab entries; clear weather and titles), then plays the recording
   again from its start up to the target in one go, without its login packet. Chunks arrive again
   and replace the old ones, so the level never goes empty.
3. Afterwards it unloads the chunks the later time had and the target time does not.
4. The client clears its chat; chat and titles from more than 10 s before the target are not
   replayed, and sounds, particles and other effects from more than 1 s before it are left out (this
   also applies to forward seeks, so jumping ahead no longer plays every sound in between).

The level, its chunk meshes, the open screen and the camera stay, so the editor stays open and the
view does not jump.

The old rebuild stays in three cases: after a recorded server switch, after a change of dimension or
a second login (the target may be in another level), and when `-Dreizo.hardRewind=true` is set, as
a fallback.

## Consequences

- Backwards seeks in a single world no longer show a loading screen or close the editor.
- Each backwards seek still plays the recording from its start, so it costs as much client work as
  before (minus the new level and its meshes). Long recordings may hitch on a backwards seek;
  periodic snapshots to start from would fix that and are left for later.
- State that the tracker does not know about could survive a rewind: for example a map's pixels,
  a resource pack, or entity state a mod adds. Known vanilla state is listed above; anything found
  later is added to `ReplayWorldState`.
- Tests: `checkSeeking` now checks that the level is the same one after seeking back and that the
  recorded player is there exactly once; `recordOnDedicatedServer` still covers the rebuild across a
  server switch.

## Amendment (2026-12-01): rewinds inside a later world

The rebuild after a world change was too broad: a short seek back inside the nether, or inside the
second server's world, still showed the loading screen. Now the recording's world changes are found
up front (`WorldChanges`: server switches, second logins, respawns into another dimension, read from
the packet bytes), and a backwards seek that crosses none of them is played in place too, from the
start of the world it is in:

- entries before that world's first entry are left out, except play packets that outlive a level
  (tab list, teams, objectives, scores, boss bars and the like), and those only from the last server
  switch on, since a switch starts the server's state afresh;
- the entry that started the world (the respawn, login or switch) is not sent again, since the
  client is in that level already.

The rebuild stays for seeks that cross a world change. Camera paths use the same world boundaries:
a path only uses the keyframes set in the world shown, so it never flies through another level at
the first one's coordinates. `recordOnDedicatedServer` checks a short rewind inside the nether.
