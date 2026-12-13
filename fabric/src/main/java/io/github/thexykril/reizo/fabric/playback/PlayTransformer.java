/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.format.FormatException;
import io.github.thexykril.reizo.core.format.LocalPlayerState;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundTickingStatePacket;
import net.minecraft.network.protocol.game.CommonPlayerSpawnInfo;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns the recorded play stream into what the replay client should see (ADR 0008, "recorded
 * player").
 *
 * <p>When recording, the client's own player was the recorded player. In a replay the client's
 * player becomes a spectator camera with its own entity id, and the recorded player is shown as a
 * separate player entity that follows the recorded {@code LOCAL_PLAYER} samples:
 *
 * <ul>
 *   <li>The login packet is rewritten: a camera entity id and the spectator game mode.
 *   <li>Respawn packets keep their dimension but get the spectator game mode.
 *   <li>Packets that would move, rotate, hurt or kill the camera, or change its game mode or
 *       abilities, are dropped. The first position packet is kept so the camera starts where the
 *       recorded player started.
 *   <li>Each local player sample becomes position, head rotation, swing and pose packets for the
 *       recorded player entity, which is added on the first sample.
 * </ul>
 *
 * Everything else passes through as the captured bytes. Not thread-safe; used by the replay thread.
 */
final class PlayTransformer {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Replay");

  /** Entity id for the camera; far from the ids a server hands out. */
  static final int CAMERA_ENTITY_ID = Integer.MAX_VALUE - 7;

  private static final int ANIMATE_SWING_MAIN_HAND = 0;
  private static final int ANIMATE_SWING_OFF_HAND = 3;

  private final ProtocolInfo<ClientGamePacketListener> protocol;
  private final RegistryAccess registryAccess;
  private final UUID recordedPlayerUuid;
  private final String recordedPlayerName;
  private final int playerInfoId;
  private boolean recordedPlayerInfoSeen;
  private final com.mojang.authlib.GameProfile camera;
  private final int playerPositionId;
  private final int playerRotationId;
  private final int setHealthId;
  private final int combatKillId;
  private final int abilitiesId;
  private final int gameEventId;
  private final int respawnId;
  private final int tickingStateId;
  private final int startConfigurationId;
  private final int setEntityDataId;

  /**
   * The recorded player's latest entity data, by accessor id. The server sends a player's own data
   * (skin layers, main hand, shared flags) before the first local player sample adds the entity,
   * and the client drops data for an entity it does not have; it is sent again after each add.
   */
  private final java.util.Map<Integer, SynchedEntityData.DataValue<?>> recordedPlayerData =
      new java.util.LinkedHashMap<>();

  /**
   * Screen and container packets meant for the recorded player. The camera must not open the
   * recorded player's chests or books (they would take over the viewer's input and never close,
   * since closing was the recorded client's own action); recorded screens are drawn from {@code
   * PLAYER_SCREEN} frames instead.
   */
  private final java.util.Set<Integer> screenPacketIds = new java.util.HashSet<>();

  private int merchantOffersId = -1;

  /**
   * The trades the server last sent the recorded player. Trading screens get their offers only from
   * this packet, which is kept from the camera like the other screen packets; the recorded trading
   * screen ({@code PlayerScreenOverlay}) shows them.
   */
  private volatile net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket
      merchantOffers;
  private volatile float recordedTickRate = 20f;
  private volatile boolean recordedFrozen;
  private final java.util.concurrent.atomic.AtomicBoolean recordedTickStateChanged =
      new java.util.concurrent.atomic.AtomicBoolean();

  private boolean loginSeen;
  private boolean cameraPlaced;

  /**
   * Play packets recorded before the login (plugin messages a proxy sends first). The client needs
   * the login before anything else, so they wait for it.
   */
  private final List<byte[]> beforeLogin = new ArrayList<>();

  private static final int MAX_BEFORE_LOGIN = 256;

  /**
   * The recording has no login packet, so one was made from its first respawn packet. Mid-session
   * recordings made on servers that send a plugin message before the login lost the login (the
   * recorder kept the first play packet instead, before 2026-12-01).
   */
  private boolean loginRebuilt;
  /** Entities the recording added; without a login, the recorded player is the one never added. */
  private final java.util.Set<Integer> addedEntityIds = new java.util.HashSet<>();

  private final int addEntityId;

  /** What the client has been given so far, for rewinding in place. */
  private final ReplayWorldState world = new ReplayWorldState(this::encode);

  /** Set once the client left the login's level (another dimension or a second login). */
  private boolean worldChanged;

  /** During a rewind in place: the recording's login is not sent again (the level stays). */
  private boolean skipLogin;

  /** Packet ids that only show a moment (sounds, particles...), dropped when long past. */
  private final java.util.Set<Integer> momentIds = new java.util.HashSet<>();

  /** Chat and title packet ids, dropped when well past. */
  private final java.util.Set<Integer> messageIds = new java.util.HashSet<>();
  private final int loginId;

  /** The dimension the client is in, from the last login or respawn; null before the login. */
  private net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;
  private int recordedEntityId = -1;
  private boolean recordedPlayerAdded;
  private int lastSwingTime = Integer.MAX_VALUE;
  private int lastPose = -1;
  private int lastLivingFlags = -1;

  PlayTransformer(
      RegistryAccess access,
      com.mojang.authlib.GameProfile camera,
      UUID recordedPlayerUuid,
      String recordedPlayerName) {
    this.recordedPlayerName = recordedPlayerName;
    this.camera = camera;
    this.registryAccess = access;
    this.protocol =
        GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(access));
    this.recordedPlayerUuid = recordedPlayerUuid;
    PositionMoveRotation zero = new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, 0, 0);
    this.playerPositionId = idOf(new ClientboundPlayerPositionPacket(0, zero, Set.of()));
    this.playerRotationId = idOf(new ClientboundPlayerRotationPacket(0, false, 0, false));
    this.setHealthId = idOf(new ClientboundSetHealthPacket(20, 20, 5));
    this.combatKillId = idOf(new ClientboundPlayerCombatKillPacket(0, Component.empty()));
    this.abilitiesId = idOf(new ClientboundPlayerAbilitiesPacket(new Abilities()));
    this.playerInfoId = peekId(playerInfo(new UUID(0, 0), "x", GameType.SURVIVAL, false));
    this.tickingStateId = idOf(new ClientboundTickingStatePacket(20f, false));
    this.setEntityDataId = idOf(new ClientboundSetEntityDataPacket(0, List.of()));
    this.addEntityId =
        idOf(
            new ClientboundAddEntityPacket(
                0, new UUID(0, 0), 0, 0, 0, 0, 0, EntityType.PIG, 0, Vec3.ZERO, 0));
    this.startConfigurationId =
        idOf(net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket.INSTANCE);
    this.gameEventId =
        idOf(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE, 0));
    java.util.Set<net.minecraft.network.protocol.PacketType<?>> screenTypes =
        java.util.Set.of(
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_OPEN_SCREEN,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_MOUNT_SCREEN_OPEN,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_OPEN_SIGN_EDITOR,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_OPEN_BOOK,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_MERCHANT_OFFERS,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_CONTAINER_CLOSE,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_CONTAINER_SET_CONTENT,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_CONTAINER_SET_SLOT,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_CONTAINER_SET_DATA,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_SET_CURSOR_ITEM,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_SET_PLAYER_INVENTORY,
            net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_PLACE_GHOST_RECIPE);
    int[] login = {-1};
    GameProtocols.CLIENTBOUND_TEMPLATE
        .details()
        .listPackets(
            (type, networkId) -> {
              if (screenTypes.contains(type)) {
                screenPacketIds.add(networkId);
              }
              if (type
                  == net.minecraft.network.protocol.game.GamePacketTypes
                      .CLIENTBOUND_MERCHANT_OFFERS) {
                merchantOffersId = networkId;
              }
              if (type == net.minecraft.network.protocol.game.GamePacketTypes.CLIENTBOUND_LOGIN) {
                login[0] = networkId;
              }
              String name = type.id().getPath();
              if (MOMENT_PACKETS.contains(name)) {
                momentIds.add(networkId);
              } else if (MESSAGE_PACKETS.contains(name)) {
                messageIds.add(networkId);
              }
            });
    this.loginId = login[0];
    Holder<net.minecraft.world.level.dimension.DimensionType> overworld =
        access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);
    this.respawnId =
        idOf(
            new ClientboundRespawnPacket(
                new CommonPlayerSpawnInfo(
                    overworld,
                    net.minecraft.world.level.Level.OVERWORLD,
                    //? if <26.4 {
                    0,
                    //?}
                    GameType.SPECTATOR,
                    //? if >=26.3 {
                    /*java.util.Optional.empty(),
                    *///?} else {
                    null,
                    //?}
                    //? if <26.4 {
                    false,
                    //?}
                    false,
                    java.util.Optional.empty(),
                    0,
                    63),
                (byte) 0));
  }

  /** Entity id of the recorded player, or -1 before the login packet. */
  /** The trades last sent to the recorded player, or null. */
  net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket merchantOffers() {
    return merchantOffers;
  }

  int recordedEntityId() {
    return recordedEntityId;
  }

  /** The tick rate the recorded server last announced (20 unless it was changed). */
  float recordedTickRate() {
    return recordedTickRate;
  }

  /** Whether the recorded server had frozen its ticking (the tick freeze command). */
  boolean recordedFrozen() {
    return recordedFrozen;
  }

  /** True once after a recorded tick state packet was dropped. */
  boolean takeRecordedTickStateChanged() {
    return recordedTickStateChanged.getAndSet(false);
  }

  boolean recordedPlayerAdded() {
    return recordedPlayerAdded;
  }

  /** Sounds, particles and other effects of a moment: worth nothing a second later. */
  private static final java.util.Set<String> MOMENT_PACKETS =
      java.util.Set.of(
          "sound",
          "sound_entity",
          "stop_sound",
          "level_particles",
          "level_event",
          "explode",
          "hurt_animation",
          "damage_event",
          "animate",
          "swing_animation");

  /** Chat and titles: shown for a few seconds. */
  private static final java.util.Set<String> MESSAGE_PACKETS =
      java.util.Set.of(
          "system_chat",
          "player_chat",
          "disguised_chat",
          "set_title_text",
          "set_subtitle_text",
          "set_action_bar_text",
          "set_titles_animation");

  /**
   * Transforms one recorded play packet, due {@code ageMs} ago (a seek jumped over it), into zero or
   * more packets for the client. Effects long past are left out, so a seek does not play every
   * sound and chat message in between at once.
   */
  List<byte[]> packet(byte[] bytes, long ageMs) {
    if (ageMs > 1000) {
      int id = peekId(bytes);
      if (momentIds.contains(id) || (ageMs > 10_000 && messageIds.contains(id))) {
        return List.of();
      }
    }
    return packet(bytes);
  }

  /** True until the recording's login (or what stands in for it) was played. */
  boolean awaitingLogin() {
    return !loginSeen;
  }

  /** Notes a packet the client is about to receive (see {@link ReplayWorldState}). */
  void track(byte[] packet) {
    world.track(packet);
  }

  /**
   * Whether a backwards seek can take the world back in place: the client is still in the level
   * the recording's login made (no world change since), so playing from the start again needs no
   * new level.
   */
  /** Whether the recording's login has been played (the client is in a world). */
  boolean loginDone() {
    return loginSeen;
  }

  boolean canRewindInPlace() {
    return loginSeen && !worldChanged;
  }

  /**
   * Starts a rewind in place: packets that empty what the client was given; the recording is then
   * played again from the start, without its login.
   */
  List<byte[]> beginRewind() {
    // A login made from the first respawn is not in the recording, so there is none to skip.
    skipLogin = !loginRebuilt;
    recordedPlayerAdded = false;
    recordedPlayerInfoSeen = false;
    // The skin layers are sent once, when the player joins: a rewind into a later world does not
    // play that again (and a world change can make it superseded), so they are kept; the rest
    // (pose, flags) comes again with the replayed packets.
    int skinLayers =
        io.github.thexykril.reizo.fabric.mixin.AvatarDataAccessors.reizo$skinLayers().id();
    recordedPlayerData.keySet().removeIf(k -> k != skinLayers);
    lastPose = -1;
    lastLivingFlags = -1;
    lastSwingTime = Integer.MAX_VALUE;
    return world.beginRewind(camera.id());
  }

  /** Ends a rewind in place: unloads chunks only the later time had. */
  List<byte[]> finishRewind() {
    return world.finishRewind();
  }

  /** Transforms one recorded play packet into zero or more packets for the client. */
  List<byte[]> packet(byte[] bytes) {
    if (!loginSeen) {
      int first = peekId(bytes);
      byte[] login;
      if (first == loginId) {
        login = rewriteLogin(bytes);
      } else if (first == respawnId) {
        login = loginFromRespawn(bytes);
      } else {
        // A plugin message or the like, recorded before the login: it waits for the login.
        if (beforeLogin.size() < MAX_BEFORE_LOGIN) {
          beforeLogin.add(bytes);
        }
        return List.of();
      }
      loginSeen = true;
      world.tabEntryAdded(camera.id());
      // Like a server's own entry for the joining player: the camera needs one to be a spectator.
      // The client's loading screen waits for the chunks-start event, which a server sends only
      // after the first chunks; a replay paused at its first packet would wait forever, so it
      // comes right away (a spectator does not wait for its own chunk).
      List<byte[]> out = new ArrayList<>();
      out.add(login);
      out.add(cameraPlayerInfo());
      out.add(
          encode(
              new ClientboundGameEventPacket(
                  ClientboundGameEventPacket.LEVEL_CHUNKS_LOAD_START, 0)));
      for (byte[] held : beforeLogin) {
        out.addAll(packet(held));
      }
      beforeLogin.clear();
      if (loginRebuilt) {
        out.addAll(packet(bytes)); // the respawn itself, which the login was made from
      }
      return out;
    }
    if (ReplayPacketFilter.dropPlay(bytes)) {
      return List.of();
    }
    int id = peekId(bytes);
    if (id == loginId && skipLogin) {
      skipLogin = false;
      return List.of();
    }
    if (id == loginId) {
      worldChanged = true;
      // Another login in the same play phase: some networks move players between servers or worlds
      // this way. The client's player must stay the spectator camera, and the camera goes to where
      // the recorded player arrives, since the old position means nothing in the new world.
      recordedPlayerAdded = false;
      lastPose = -1;
      lastLivingFlags = -1;
      lastSwingTime = Integer.MAX_VALUE;
      cameraPlaced = false;
      return List.of(rewriteLogin(bytes));
    }
    if (id == playerPositionId) {
      if (cameraPlaced) {
        return List.of();
      }
      cameraPlaced = true;
      return List.of(bytes);
    }
    if (id == startConfigurationId) {
      // The replay server plays a recorded server switch itself (ReplayScript.Kind.RECONFIGURE).
      return List.of();
    }
    if (id == playerRotationId
        || id == setHealthId
        || id == combatKillId
        || id == abilitiesId
        || screenPacketIds.contains(id)) {
      if (id == merchantOffersId) {
        try {
          merchantOffers =
              (net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket) decode(bytes);
        } catch (RuntimeException e) {
          merchantOffers = null; // a trade the client cannot read: the screen shows none
        }
      }
      return List.of();
    }
    if (id == playerInfoId) {
      ClientboundPlayerInfoUpdatePacket p = (ClientboundPlayerInfoUpdatePacket) decode(bytes);
      if (p.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) {
        for (var e : p.entries()) {
          world.tabEntryAdded(e.profileId());
          if (recordedPlayerUuid.equals(e.profileId())) {
            recordedPlayerInfoSeen = true;
          }
        }
      }
      return List.of(bytes);
    }
    if (id == addEntityId) {
      ClientboundAddEntityPacket p = (ClientboundAddEntityPacket) decode(bytes);
      // Older start snapshots sent paintings facing down, which disconnects the client.
      ClientboundAddEntityPacket fixed =
          io.github.thexykril.reizo.fabric.capture.SpawnPackets.repairHanging(p);
      if (fixed == null) {
        return List.of();
      }
      if (loginRebuilt) {
        addedEntityIds.add(p.getId());
      }
      return List.of(fixed == p ? bytes : encode(fixed));
    }
    if (id == setEntityDataId && recordedEntityId < 0 && loginRebuilt) {
      // No login names the recorded player's entity. The start snapshot sends the recorded
      // player's own data without adding it (playback adds it from the samples), so the first
      // entity given data that was never added is the recorded player.
      ClientboundSetEntityDataPacket p = (ClientboundSetEntityDataPacket) decode(bytes);
      if (!addedEntityIds.contains(p.id())) {
        recordedEntityId = p.id();
        LOGGER.info("No login in this recording; the recorded player is entity {}", p.id());
      }
    }
    if (id == setEntityDataId && recordedEntityId >= 0) {
      ClientboundSetEntityDataPacket p = (ClientboundSetEntityDataPacket) decode(bytes);
      if (p.id() == recordedEntityId) {
        for (SynchedEntityData.DataValue<?> value : p.packedItems()) {
          recordedPlayerData.put(value.id(), value);
        }
        return recordedPlayerAdded ? List.of(bytes) : List.of();
      }
      return List.of(bytes);
    }
    if (id == tickingStateId) {
      // The replay server sends the tick state itself, so the replay speed and pause apply on top
      // of the recorded rate (see ReplayServer).
      ClientboundTickingStatePacket p = (ClientboundTickingStatePacket) decode(bytes);
      recordedTickRate = p.tickRate();
      recordedFrozen = p.isFrozen();
      recordedTickStateChanged.set(true);
      return List.of();
    }
    if (id == gameEventId) {
      ClientboundGameEventPacket p = (ClientboundGameEventPacket) decode(bytes);
      return p.getEvent() == ClientboundGameEventPacket.CHANGE_GAME_MODE
          ? List.of()
          : List.of(bytes);
    }
    if (id == respawnId) {
      ClientboundRespawnPacket p = (ClientboundRespawnPacket) decode(bytes);
      var to = p.commonPlayerSpawnInfo().dimension();
      if (to.equals(dimension)) {
        // A respawn into the level the client is already in: the start snapshot's own respawn
        // (played again by every rewind in place), a death, or a network resetting the player.
        // The level stays, so it shows nothing for a spectator camera, but the client would still
        // open its level loading screen (closing the editor) and replace the camera player at the
        // origin (dropping the camera into the ground).
        return List.of();
      }
      recordedPlayerAdded = false; // the new level does not have the recorded player yet
      lastPose = -1;
      lastLivingFlags = -1;
      worldChanged = true;
      // Another world (a portal, or a network moving the player between servers by respawning
      // them): the camera's coordinates belong to the old world, so the next teleport of the
      // recorded player places it again.
      cameraPlaced = false;
      dimension = to;
      return List.of(
          encode(
              new ClientboundRespawnPacket(spectator(p.commonPlayerSpawnInfo()), p.dataToKeep())));
    }
    return List.of(bytes);
  }

  /** Packets that show one recorded local player sample on the recorded player entity. */
  List<byte[]> localPlayer(byte[] payload) {
    LocalPlayerState s;
    try {
      s = LocalPlayerState.decode(payload);
    } catch (FormatException e) {
      LOGGER.debug("Skipping unreadable local player sample: {}", e.getMessage());
      return List.of();
    }
    if (recordedEntityId < 0) {
      return List.of();
    }
    List<byte[]> out = new ArrayList<>(4);
    Vec3 pos = new Vec3(s.x(), s.y(), s.z());
    if (!recordedPlayerAdded) {
      recordedPlayerAdded = true;
      if (!recordedPlayerInfoSeen) {
        // Started mid-session: the server sent the player's tab entry before the recording began.
        // The client only adds a player entity it has an entry for.
        recordedPlayerInfoSeen = true;
        world.tabEntryAdded(recordedPlayerUuid);
        out.add(playerInfo(recordedPlayerUuid, recordedPlayerName, GameType.SURVIVAL, true));
      }
      out.add(
          encode(
              new ClientboundAddEntityPacket(
                  recordedEntityId,
                  recordedPlayerUuid,
                  s.x(),
                  s.y(),
                  s.z(),
                  s.xRot(),
                  s.yRot(),
                  EntityType.PLAYER,
                  0,
                  Vec3.ZERO,
                  s.headYRot())));
      if (!recordedPlayerData.isEmpty()) {
        out.add(
            encode(
                new ClientboundSetEntityDataPacket(
                    recordedEntityId, List.copyOf(recordedPlayerData.values()))));
      }
    }
    out.add(
        encode(
            new ClientboundEntityPositionSyncPacket(
                recordedEntityId,
                //? if >=26.3 {
                /*net.minecraft.world.entity.PositionPath.of(pos),
                s.yRot(),
                s.xRot(),
                *///?}
                //? if >=26.4 {
                /*s.headYRot(),
                *///?} else if <26.3 {
                new PositionMoveRotation(pos, Vec3.ZERO, s.yRot(), s.xRot()),
                //?}
                s.has(LocalPlayerState.FLAG_ON_GROUND))));
    out.add(rotateHead(recordedEntityId, s.headYRot()));
    boolean swinging = s.has(LocalPlayerState.FLAG_SWINGING);
    if (swinging && s.swingTime() < lastSwingTime) {
      //? if >=26.3 {
      /*// 26.3 moved swings out of the animate packet into their own packet.
      out.add(
          encode(
              new net.minecraft.network.protocol.game.ClientboundSwingAnimationPacket(
                  recordedEntityId,
                  s.has(LocalPlayerState.FLAG_SWING_OFFHAND)
                      ? net.minecraft.world.InteractionHand.OFF_HAND
                      : net.minecraft.world.InteractionHand.MAIN_HAND,
                  net.minecraft.world.item.component.SwingAnimation.DEFAULT)));
      *///?} else {
      int action =
          s.has(LocalPlayerState.FLAG_SWING_OFFHAND)
              ? ANIMATE_SWING_OFF_HAND
              : ANIMATE_SWING_MAIN_HAND;
      out.add(animate(recordedEntityId, action));
      //?}
    }
    lastSwingTime = swinging ? s.swingTime() : Integer.MAX_VALUE;
    byte[] data = poseData(s);
    if (data != null) {
      out.add(data);
    }
    return out;
  }

  private byte[] rewriteLogin(byte[] bytes) {
    Packet<?> decoded = decode(bytes);
    if (!(decoded instanceof ClientboundLoginPacket p)) {
      throw new IllegalStateException(
          "first play packet is " + decoded.type() + ", not the login packet");
    }
    recordedEntityId = p.playerId();
    dimension = p.commonPlayerSpawnInfo().dimension();
    return encode(
        new ClientboundLoginPacket(
            CAMERA_ENTITY_ID,
            p.hardcore(),
            p.levels(),
            p.maxPlayers(),
            p.chunkRadius(),
            p.simulationDistance(),
            p.reducedDebugInfo(),
            p.showDeathScreen(),
            p.doLimitedCrafting(),
            spectator(p.commonPlayerSpawnInfo()),
            //? if >=26.2 {
            /*p.onlineMode(),
            *///?}
            p.enforcesSecureChat()));
  }

  /**
   * A login packet for a recording that has none, from its first respawn packet (the start snapshot
   * begins with one naming the dimension). What only the login carries gets a server's usual
   * values; the snapshot's own packets set the view distance and the rest.
   */
  private byte[] loginFromRespawn(byte[] bytes) {
    ClientboundRespawnPacket p = (ClientboundRespawnPacket) decode(bytes);
    loginRebuilt = true;
    LOGGER.warn("This recording has no login packet; starting it from its first respawn");
    CommonPlayerSpawnInfo info = p.commonPlayerSpawnInfo();
    dimension = info.dimension();
    java.util.Set<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>> levels =
        new java.util.LinkedHashSet<>();
    levels.add(net.minecraft.world.level.Level.OVERWORLD);
    levels.add(net.minecraft.world.level.Level.NETHER);
    levels.add(net.minecraft.world.level.Level.END);
    levels.add(info.dimension());
    return encode(
        new ClientboundLoginPacket(
            CAMERA_ENTITY_ID,
            false,
            levels,
            20,
            12,
            12,
            false,
            true,
            false,
            spectator(info),
            //? if >=26.2 {
            /*true,
            *///?}
            false));
  }

  private static CommonPlayerSpawnInfo spectator(CommonPlayerSpawnInfo info) {
    return new CommonPlayerSpawnInfo(
        info.dimensionType(),
        info.dimension(),
        //? if <26.4 {
        info.seed(),
        //?}
        GameType.SPECTATOR,
        //? if >=26.3 {
        /*java.util.Optional.of(info.gameType()),
        *///?} else {
        info.gameType(),
        //?}
        //? if <26.4 {
        info.isDebug(),
        //?}
        info.isFlat(),
        info.lastDeathLocation(),
        info.portalCooldown(),
        info.seaLevel());
  }

  // ---- packets that have no plain constructor (they take an Entity or a ServerPlayer) ----

  /** Unlisted tab entry for the camera, in spectator mode. */
  private byte[] cameraPlayerInfo() {
    return playerInfo(camera.id(), camera.name(), GameType.SPECTATOR, false);
  }

  /** A tab entry without skin properties (for a player the recording has no entry for). */
  private byte[] playerInfo(UUID id, String name, GameType mode, boolean listed) {
    RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registryAccess);
    try {
      buf.writeEnumSet(
          java.util.EnumSet.of(
              ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER,
              ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE,
              ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED),
          ClientboundPlayerInfoUpdatePacket.Action.class);
      buf.writeVarInt(1);
      buf.writeUUID(id);
      buf.writeUtf(name, 16); // ADD_PLAYER: name
      buf.writeVarInt(0); // ADD_PLAYER: no profile properties
      buf.writeVarInt(mode.getId()); // UPDATE_GAME_MODE
      buf.writeBoolean(listed); // UPDATE_LISTED
      return encode(ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buf));
    } finally {
      buf.release();
    }
  }

  /**
   * Entity data for the sample's pose (crouching, swimming, sleeping...) and item use, when they
   * changed. The shared flags byte is left alone: it also holds bits only the server knows
   * (burning, invisible, glowing), which the recorded server packets set.
   */
  private byte[] poseData(LocalPlayerState s) {
    Pose[] poses = Pose.values();
    int pose = s.pose() < poses.length ? s.pose() : Pose.STANDING.ordinal();
    // LivingEntity's flags byte: 1 = using an item, 2 = with the off hand (eating, drinking,
    // blocking, drawing a bow show on the right arm and spawn the item's particles).
    int living = 0;
    if (s.has(LocalPlayerState.FLAG_USING_ITEM)) {
      living = s.has(LocalPlayerState.FLAG_USING_OFFHAND) ? 3 : 1;
    }
    if (pose == lastPose && living == lastLivingFlags) {
      return null;
    }
    lastPose = pose;
    lastLivingFlags = living;
    return encode(
        new ClientboundSetEntityDataPacket(
            recordedEntityId,
            List.of(
                SynchedEntityData.DataValue.create(
                    io.github.thexykril.reizo.fabric.mixin.EntityDataAccessors.reizo$pose(),
                    poses[pose]),
                SynchedEntityData.DataValue.create(
                    io.github.thexykril.reizo.fabric.mixin.LivingEntityDataAccessors
                        .reizo$livingFlags(),
                    (byte) living))));
  }

  private byte[] rotateHead(int entityId, float headYRot) {
    FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
    try {
      buf.writeVarInt(entityId);
      buf.writeByte((byte) net.minecraft.util.Mth.floor(headYRot * 256.0F / 360.0F));
      return encode(ClientboundRotateHeadPacket.STREAM_CODEC.decode(buf));
    } finally {
      buf.release();
    }
  }

  private byte[] animate(int entityId, int action) {
    FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
    try {
      buf.writeVarInt(entityId);
      buf.writeByte(action);
      return encode(ClientboundAnimatePacket.STREAM_CODEC.decode(buf));
    } finally {
      buf.release();
    }
  }

  // ---- codec helpers ----

  private int idOf(Packet<? super ClientGamePacketListener> packet) {
    return peekId(encode(packet));
  }

  private Packet<? super ClientGamePacketListener> decode(byte[] bytes) {
    return protocol.codec().decode(Unpooled.wrappedBuffer(bytes));
  }

  private byte[] encode(Packet<? super ClientGamePacketListener> packet) {
    ByteBuf buf = Unpooled.buffer();
    try {
      protocol.codec().encode(buf, packet);
      byte[] out = new byte[buf.readableBytes()];
      buf.readBytes(out);
      return out;
    } finally {
      buf.release();
    }
  }

  private static int peekId(byte[] bytes) {
    int value = 0;
    for (int i = 0, shift = 0; i < bytes.length && shift < 35; i++, shift += 7) {
      value |= (bytes[i] & 0x7F) << shift;
      if ((bytes[i] & 0x80) == 0) {
        return value;
      }
    }
    return -1;
  }
}
