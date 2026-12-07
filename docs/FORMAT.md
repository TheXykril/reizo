# Recording format

Version: **stream v1**, **metadata schema 1**. Source of truth in code:
`core/.../format/StreamFormat.java`, `RecordingMetadata.java`, `LocalPlayerState.java`.

## Archive (`*.reizo`)

A ZIP file:

| Entry | Contents |
| --- | --- |
| `meta.json` | `RecordingMetadata` (UTF-8 JSON) |
| `stream.bin` | frame stream (below) |
| `thumbnail.png` | optional preview for the recordings list (480 px wide) |
| `filmstrip/<second>.png` | optional small pictures (160 px wide), one per second of recording time, taken while recording; the editor's clip filmstrips start from them |

Readers must ignore unknown entries. Planned entries: `snapshots/`, `audio/`,
`index.bin` (seek index).

## Working directory (while recording)

`<recordings>/working/<uuid>/` with `stream.bin`, `meta.json` (atomically replaced) and
`owner.lock` (OS lock held by the live session).

## Stream (`stream.bin`)

All integers big-endian unless noted; varints are unsigned LEB128 (Minecraft VarInt layout).

```
file    := header block*
header  := "REISTRM\0" (8 bytes) version:int32
block   := 0x5254424B:int32 payloadLength:int32 crc32(payload):int32 frameCount:int32
           firstTimeMs:int32 lastTimeMs:int32 payload
payload := frame{frameCount}
frame   := varint(timeMs - firstTimeMs) varint(typeId) varint(length) bytes[length]
```

Limits: block payload ≤ 16 MiB, frame payload ≤ 8 MiB. Frame times are non-decreasing across the
whole stream. A block is valid only if fully present with matching magic and CRC.

### Frame types

| Id | Name | Payload |
| --- | --- | --- |
| 1 | `PACKET` | `phase:u8` (1 = configuration, 2 = play) then the packet exactly as received: VarInt packet id + body, after decompression/decryption |
| 2 | `LOCAL_PLAYER` | see below |
| 3 | `MARKER` | UTF-8 label |
| 4 | `LIVE_START` | empty. Frames before it are a prelude replayed from cache at time 0 |
| 5 | `PLAYER_HUD` | see below |
| 6 | `PLAYER_SCREEN` | see below |
| 7 | `PLAYER_VIEW` | see below |
| 8 | `PLAYER_INPUT` | see below |
| 9 | `PLAYER_ATTACK` | see below |
| 10 | `PLAYER_SYSTEM` | see below |

Unknown ids must be skipped by readers.

### Packet ids

Packet ids are those of the recording's protocol version (`meta.protocolVersion`, 774 for
1.21.11). Decoding requires that version's codecs; play packets also need the registries from the
recorded configuration phase.

Not every play packet came from the server. The recorder adds vanilla packets the server never
sends to the recording player: the start snapshot (`meta.startSnapshot`) and the local player's
equipment (`ClientboundSetEquipmentPacket` for the local player's entity id, written after that
tick's `LOCAL_PLAYER` frame whenever a held or worn item changes, and in full after a respawn or
dimension change), and the effects of the local player's own actions that the server only sends
to other players: block breaking stages (`ClientboundBlockDestructionPacket` with the local
player's entity id), level events the local player caused (`ClientboundLevelEventPacket`, such as
block break particles and sound), sounds the client played ahead of the server or for the local
player only (`ClientboundSoundPacket`, such as placing blocks and footsteps), and the particles
mining knocks off a block (`ClientboundLevelParticlesPacket` with a block particle). Readers treat
them like any other play packet.

### `LOCAL_PLAYER` layout 1

```
layout:u8(=1) entityId:int32 x:f64 y:f64 z:f64 yRot:f32 xRot:f32 headYRot:f32 bodyYRot:f32
pose:u8 flags:u8 swingTime:u8
flags: 1 onGround, 2 sprinting, 4 sneaking, 8 usingItem, 16 swinging, 32 swing is off-hand, 64 item used from the off hand (added later; older files leave it 0)
```

`pose` is the `Pose` enum ordinal of the recording's Minecraft version. Written only on ticks where
the state changed.

### `PLAYER_HUD` layout 1

What the recorded player's own HUD showed, sampled from the client because the server does not
send all of it (the selected slot and creative inventories are the client's own). Written after
that tick's `LOCAL_PLAYER` frame, only on ticks where something changed. Big-endian.

```
layout:u8(=1) selectedSlot:u8 gameMode:u8 flags:u8 health:f32 maxHealth:f32 absorption:f32
food:u8 saturation:f32 armor:u8 experienceLevel:int32 experienceProgress:f32
air:int16 maxAir:int16 itemsLength:int32 items:bytes [fps:u16 [inventoryLength:int32 inventory:bytes]]
flags: 1 hardcore
fps: the frame rate the player's FPS counter showed, 0 when unknown; added later, older files end
     after items, and readers that do not know it ignore it
inventory: the main inventory (27 stacks, slots 9 to 35), encoded like items; added after fps for
     HUD widgets that count or show the inventory. Older files end after fps (or items); readers
     that do not know it ignore it
items: VarInt count (10: hotbar slots 0 to 8, then the offhand), then each stack with
       ItemStack.OPTIONAL_STREAM_CODEC against the recording's registries
```

`gameMode` is the `GameType` id (0 survival, 1 creative, 2 adventure, 3 spectator). `air` can be
negative while drowning.

### `PLAYER_SCREEN` layout 1

The inventory or container screen the recorded player had open, sampled from the client (the
player's own inventory screen never reaches the server). Written after that tick's
`LOCAL_PLAYER` frame when the screen, its slots or the mouse changed. Big-endian.

```
layout:u8(=1) kind:u8 menuTypeLength:u16 menuType:utf8 titleLength:int32 title:bytes
mouseX:f32 mouseY:f32 itemsLength:int32 items:bytes
kind: 0 none, 1 player inventory, 2 creative inventory, 3 container
menuType: registry id of the menu type for kind 3 (for example minecraft:generic_9x3), else empty
title: kind 3 only, ComponentSerialization.TRUSTED_STREAM_CODEC against the recording's registries
mouseX, mouseY: mouse position as a fraction of the window, 0 to 1
items: itemsLength -1 means unchanged since the previous PLAYER_SCREEN frame; otherwise a VarInt
       count, then every slot of the menu in order and last the stack on the cursor, each with
       ItemStack.OPTIONAL_STREAM_CODEC
```

For kind 2 the slots are those of the player's inventory menu: the creative tabs are not
recorded.

### `PLAYER_VIEW` layout 1

Where the recording player's camera looked on a rendered frame, with the field of view it was drawn
with (after sprinting, zoom and other effects) and the perspective (F5). Ticks are too coarse for
the look: mouse turns happen between them. Written on frames where it changed, at most one every
8 ms, and at once when the perspective changes. Big-endian. Older recordings have none; playback
then takes the look from `LOCAL_PLAYER`.

```
layout:u8(=1) yRot:f32 xRot:f32 fov:f32 perspective:u8
perspective: 0 first person, 1 third person behind, 2 third person in front
```

### `PLAYER_INPUT` layout 1

Which movement and mouse keys the recording player held, written on rendered frames where that
changed (and on the first frame of a recording or shadow segment). A key going down on attack or
use between two frames is a click. HUD widgets (keystrokes, clicks per second) show these in
replays. Big-endian. Older recordings have none; the widgets then stay live.

```
layout:u8(=1) held:u16 clicks:u16
held: 1 forward, 2 left, 4 back, 8 right, 16 jump, 32 sprint, 64 sneak, 128 attack, 256 use
clicks: 128 attack, 256 use (pressed since the previous frame; none on a first frame)
```

### `PLAYER_ATTACK` layout 1

The recording player attacked an entity, written when the attack is made. The reach is measured
from the camera's eyes to the point the crosshair hit, as the reach HUD widget measures it; 0 when
the crosshair was not on the target. Big-endian. Older recordings have none.

```
layout:u8(=1) targetId:int32 reach:f32
```

### `PLAYER_SYSTEM` layout 1

What the memory and battery HUD widgets showed while recording, written at most once a second when
the memory (in whole megabytes) or the battery changed. The battery is read from the battery
widget's own reading, so it is only known while that widget is in use. Big-endian. Older
recordings have none; the widgets then show the computer playing the replay.

```
layout:u8(=1) usedMemory:int64 maxMemory:int64 batteryPercent:int8 batteryFlags:u8 batteryRemaining:int32
batteryPercent: 0 to 100, -1 when there is no battery or it was not known
batteryFlags: 1 charging, 2 battery saver
batteryRemaining: time left as the battery widget reads it, -1 when unknown
```

## Time

Recording time in milliseconds, starting at 0, excluding paused periods. Pausing freezes time but
packets keep being recorded, so state changes during a pause apply instantly at the resume point.

## Compatibility rules

- Adding a frame type, metadata field or archive entry: compatible, no version bump.
- Changing an existing layout: bump the relevant version and keep a reader for the old one, or
  write an ADR explaining why old recordings are dropped.
