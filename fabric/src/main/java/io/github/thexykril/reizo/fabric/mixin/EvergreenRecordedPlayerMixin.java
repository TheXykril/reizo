/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.HudSubject;
import java.util.Collection;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * OneClient's HUD widgets (EvergreenHUD) read the game's own player, which in a replay is the
 * camera, so position, facing, speed, armor, inventory, potions, saturation and the player's head
 * showed the camera (Xykril, 2026-12-06). In a replay these widgets now describe the recorded
 * player through {@link HudSubject}; outside one, or while the recorded player is not there, each
 * call goes to the game's player as before. Shader pack and resource pack widgets are left alone on
 * purpose: they show the packs in use now, which can be switched in the replay editor.
 *
 * <p>Every handler is static because some targets are static (Kotlin top-level functions) and
 * {@code require = 0} because widgets come and go between EvergreenHUD versions.
 */
@Pseudo
@Mixin(
    targets = {
      "org.polyfrost.evergreenhud.client.EvergreenHudClient$BlockPositionChangedEvent$$inlined$eventHandler$1",
      "org.polyfrost.evergreenhud.client.hud.ArmorHud",
      "org.polyfrost.evergreenhud.client.hud.BlockAboveHud$setup$$inlined$eventHandler$2",
      "org.polyfrost.evergreenhud.client.hud.InventoryHud",
      "org.polyfrost.evergreenhud.client.hud.ItemCounterHud",
      "org.polyfrost.evergreenhud.client.hud.ItemTrackerHud",
      "org.polyfrost.evergreenhud.client.hud.LoreHud$setup$$inlined$eventHandler$1",
      "org.polyfrost.evergreenhud.client.hud.PingHud",
      "org.polyfrost.evergreenhud.client.hud.PlayerHeadHud",
      "org.polyfrost.evergreenhud.client.hud.PlayerPreviewHud",
      "org.polyfrost.evergreenhud.client.hud.PositionHud",
      "org.polyfrost.evergreenhud.client.hud.SpeedHud",
      "org.polyfrost.evergreenhud.client.hud.mouse.MouseStrokesHud",
      "org.polyfrost.evergreenhud.client.hud.potion.PotionEffectsHud",
      "org.polyfrost.evergreenhud.client.hooks.PlayerPreviewOffscreen",
      "org.polyfrost.evergreenhud.client.utils.SaturationTracker",
      "org.polyfrost.evergreenhud.client.utils.UtilsKt"
    },
    remap = false)
abstract class EvergreenRecordedPlayerMixin {
  private static final String PLAYER = "Lnet/minecraft/client/player/LocalPlayer;";

  // Position, facing and movement.

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", remap = true, target = PLAYER + "getX()D"))
  private static double reizo$x(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getX();
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", remap = true, target = PLAYER + "getY()D"))
  private static double reizo$y(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getY();
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", remap = true, target = PLAYER + "getZ()D"))
  private static double reizo$z(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getZ();
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "FIELD", opcode = 180, remap = true, target = PLAYER + "xo:D"))
  private static double reizo$xo(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).xo;
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "FIELD", opcode = 180, remap = true, target = PLAYER + "yo:D"))
  private static double reizo$yo(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).yo;
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "FIELD", opcode = 180, remap = true, target = PLAYER + "zo:D"))
  private static double reizo$zo(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).zo;
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", remap = true, target = PLAYER + "getYRot()F"))
  private static float reizo$yRot(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getYRot();
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", remap = true, target = PLAYER + "getXRot()F"))
  private static float reizo$xRot(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getXRot();
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "FIELD", opcode = 180, remap = true, target = PLAYER + "yBodyRot:F"))
  private static float reizo$bodyRot(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).yBodyRot;
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "FIELD", opcode = 180, remap = true, target = PLAYER + "yBodyRotO:F"))
  private static float reizo$bodyRotO(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).yBodyRotO;
  }

  @Redirect(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target = PLAYER + "blockPosition()Lnet/minecraft/core/BlockPos;"))
  private static BlockPos reizo$blockPos(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).blockPosition();
  }

  /** Facing widgets ask for the camera entity, which in free camera is the camera player. */
  @Redirect(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target =
                  "Lnet/minecraft/client/Minecraft;getCameraEntity()Lnet/minecraft/world/entity/Entity;"))
  private static Entity reizo$cameraEntity(Minecraft mc) {
    return HudSubject.swap(mc.getCameraEntity());
  }

  // Who they are.

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", remap = true, target = PLAYER + "getUUID()Ljava/util/UUID;"))
  private static UUID reizo$uuid(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getUUID();
  }

  /** The player preview draws the recorded player's model, not the camera's. */
  @ModifyArg(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target =
                  "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"),
      index = 0)
  private static Entity reizo$previewed(Entity entity) {
    return HudSubject.swap(entity);
  }

  // What they carry and how they are.

  @Redirect(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target = PLAYER + "getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
  private static ItemStack reizo$mainHand(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getMainHandItem();
  }

  @Redirect(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target =
                  PLAYER
                      + "getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"))
  private static ItemStack reizo$slot(LocalPlayer self, EquipmentSlot slot) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getItemBySlot(slot);
  }

  @Redirect(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target = PLAYER + "getInventory()Lnet/minecraft/world/entity/player/Inventory;"))
  private static Inventory reizo$inventory(LocalPlayer self) {
    Inventory recorded = HudSubject.inventory();
    return recorded != null ? recorded : self.getInventory();
  }

  @Redirect(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target = PLAYER + "getActiveEffects()Ljava/util/Collection;"))
  private static Collection<MobEffectInstance> reizo$effects(LocalPlayer self) {
    Player p = HudSubject.player();
    return (p != null ? p : self).getActiveEffects();
  }

  @Redirect(
      method = "*",
      require = 0,
      at =
          @At(
              value = "INVOKE",
              remap = true,
              target = PLAYER + "getFoodData()Lnet/minecraft/world/food/FoodData;"))
  private static FoodData reizo$food(LocalPlayer self) {
    FoodData recorded = HudSubject.food();
    return recorded != null ? recorded : self.getFoodData();
  }
}
