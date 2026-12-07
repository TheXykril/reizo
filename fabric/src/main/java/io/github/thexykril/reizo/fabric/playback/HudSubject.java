/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.format.PlayerHudState;
import io.github.thexykril.reizo.fabric.capture.HudSampler;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;

/**
 * The player that other mods' HUD widgets describe during a replay: the recorded player, as they
 * were while recording. In a replay the game's own player is the camera, so widgets that read it
 * (position, facing, speed, armor, inventory, potions, saturation, the player's head) would show
 * the camera. Reizo's widget mixins ask this class instead; outside a replay, or while the recorded
 * player is not in the world (just after a world switch), everything here is null and the widgets
 * read the game's player as usual.
 *
 * <p>Position, facing, equipment and effects come from the recorded player's entity. What a server
 * never sends about other players (food, saturation, the hotbar and the inventory) comes from the
 * recording's {@code PLAYER_HUD} frames, put into an inventory and food data of our own so the
 * recorded entity is never changed. Client thread only.
 */
public final class HudSubject {
  private static PlayerHudState inventoryFrom;
  private static Player inventoryOwner;
  private static long inventoryTick = Long.MIN_VALUE;
  private static Inventory inventory;
  private static PlayerHudState foodFrom;
  private static final FoodData FOOD = new FoodData();

  private HudSubject() {}

  /** The recorded player while a replay shows them, else null. */
  public static Player player() {
    if (!ReplayPlayback.isActive()) {
      return null;
    }
    Minecraft mc = Minecraft.getInstance();
    Entity e = ReplayCamera.find(mc, null);
    return e instanceof Player p && p != mc.player ? p : null;
  }

  /**
   * Where the recorded player looked now as {yaw, pitch} in degrees, not wrapped (the recording's
   * per-frame look when it has one, else their entity's), or null when {@link #player()} is.
   */
  public static float[] look() {
    Player p = player();
    if (p == null) {
      return null;
    }
    var track = PovView.track();
    ReplayServer server = ReplayPlayback.current();
    if (track != null && track.hasView() && server != null) {
      float[] look = track.look(server.replayTimeMs());
      if (look != null) {
        return look;
      }
    }
    return new float[] {p.getYRot(), p.getXRot()};
  }

  /** {@code entity}, or the recorded player when {@code entity} is the camera (game) player. */
  public static Entity swap(Entity entity) {
    Minecraft mc = Minecraft.getInstance();
    if (entity == null || entity != mc.player) {
      return entity;
    }
    Player p = player();
    return p != null ? p : entity;
  }

  /**
   * The recorded player's inventory as it was, or null when unknown. Hotbar, offhand and main
   * inventory come from the recording; armor from the recorded entity's equipment.
   */
  public static Inventory inventory() {
    Player p = player();
    PlayerHudState hud = hud();
    if (p == null || hud == null) {
      return null;
    }
    long tick = p.level().getGameTime();
    if (inventory != null && inventoryOwner == p && inventoryFrom == hud && inventoryTick == tick) {
      return inventory;
    }
    if (inventory == null || inventoryOwner != p) {
      inventory = new Inventory(p, new EntityEquipment());
      inventoryOwner = p;
      inventoryFrom = null;
    }
    var access = p.level().registryAccess();
    if (inventoryFrom != hud) {
      List<ItemStack> bar = decode(hud.items(), access);
      for (int i = 0; i < HudSampler.INVENTORY_FIRST; i++) {
        inventory.setItem(i, i < bar.size() ? bar.get(i) : ItemStack.EMPTY);
      }
      inventory.setItem(
          Inventory.SLOT_OFFHAND,
          bar.size() > HudSampler.INVENTORY_FIRST
              ? bar.get(HudSampler.INVENTORY_FIRST)
              : p.getItemBySlot(EquipmentSlot.OFFHAND));
      List<ItemStack> main = decode(hud.inventory(), access);
      for (int i = 0; i < HudSampler.INVENTORY_COUNT; i++) {
        inventory.setItem(
            HudSampler.INVENTORY_FIRST + i, i < main.size() ? main.get(i) : ItemStack.EMPTY);
      }
      inventory.setSelectedSlot(Math.max(0, Math.min(8, hud.selectedSlot())));
      inventoryFrom = hud;
    }
    // Armor changes come as equipment packets, between HUD frames.
    for (var entry : Inventory.EQUIPMENT_SLOT_MAPPING.int2ObjectEntrySet()) {
      EquipmentSlot slot = entry.getValue();
      if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
        inventory.setItem(entry.getIntKey(), p.getItemBySlot(slot));
      }
    }
    inventoryTick = tick;
    return inventory;
  }

  /** The recorded player's food and saturation, or null when unknown. */
  public static FoodData food() {
    PlayerHudState hud = player() == null ? null : hud();
    if (hud == null) {
      return null;
    }
    if (foodFrom != hud) {
      // Set first: another mod may watch saturation changes and read this back right away.
      foodFrom = hud;
      FOOD.setFoodLevel(hud.food());
      FOOD.setSaturation(hud.saturation());
    }
    return FOOD;
  }

  /** Forgets everything decoded, when a replay ends. */
  public static void reset() {
    inventory = null;
    inventoryOwner = null;
    inventoryFrom = null;
    inventoryTick = Long.MIN_VALUE;
    foodFrom = null;
  }

  private static PlayerHudState hud() {
    ReplayServer server = ReplayPlayback.current();
    return server == null ? null : server.hud();
  }

  private static List<ItemStack> decode(byte[] bytes, net.minecraft.core.RegistryAccess access) {
    if (bytes == null || bytes.length == 0) {
      return List.of();
    }
    try {
      return HudSampler.decodeItems(bytes, access);
    } catch (RuntimeException e) {
      // A recording from other registries (a mod removed since): show nothing rather than fail.
      return List.of();
    }
  }
}
