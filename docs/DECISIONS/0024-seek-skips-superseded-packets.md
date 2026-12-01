# 0024: Seeks leave out packets a later packet makes pointless

Status: Proposed (2026-12-01). Builds on ADR 0021 ("Backwards seeks rewind the world in place").

## Context

A backwards seek plays the recording again from its start up to the target (ADR 0021). Xykril
found going back laggy. In one of his recordings (46 minutes, 22 MB on disk) the play packets
before the end are about 250 MB of chunk data, of which 233 MB is for chunks that were later
unloaded or sent whole again; the client decoded and meshed all of it on every backwards seek. The
same recording also has about a million `stop_sound` packets, which the seek replayed as well.

## Decision

1. When a replay opens, a background thread works out, for every timeline entry, the time from
   which it no longer matters (`Supersession.deadAt`):
   - chunk data and changes to a chunk (blocks, block entities, light) are dead once the chunk is
     unloaded or sent whole again;
   - an entity's spawn and updates are dead once the entity is removed.
   Only the leading fields of each packet are read (`PacketScopes`, per Minecraft version), so this
   takes moments. A server switch starts afresh.
2. `ReplayScript.due(t)` leaves out the entries dead by `t`. Since the packet that makes them dead
   is due by `t` as well, the client ends up with the same world. Normal playback asks for small
   steps of time, so it never leaves anything out; only seeks (backwards, or a jump forwards) do.
3. `stop_sound` is treated like sounds and particles: left out of a seek when more than 1 s before
   the target.

Until the background work is done, seeks send everything, as before.

## Consequences

- A backwards seek in a long recording sends a fraction of the chunk data it did, which is most of
  its cost; the rest is the remaining packets and the client applying them.
- If a packet is wrongly classified, a seek may leave out something the client still needed. The
  classes are kept narrow (packets that only touch one chunk or one entity); anything else is
  always sent.
- Snapshots to start a seek from (mentioned in ADR 0021) are still possible later; this does not
  rule them out.
- Tests: `SupersessionTest` covers chunk and entity supersession and that `due` only leaves out
  what is dead by the time asked for; the in-game seek tests (`checkSeeking`) run with it on.
