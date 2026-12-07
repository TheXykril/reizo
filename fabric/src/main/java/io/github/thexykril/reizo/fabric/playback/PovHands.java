/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.fabric.mixin.LivingEntityDataAccessors;
import io.github.thexykril.reizo.fabric.mixin.LocalPlayerUseAccessor;
import io.github.thexykril.reizo.fabric.mixin.PovHandAccessors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The first-person hand in the recorded player's view (POV). Minecraft draws the hand and held items
 * from the local player only, and not at all for a spectator. In a replay the local player is the
 * spectator camera, so in POV it takes on the recorded player's place, look, held items, arm swing
 * and item use every tick, and {@code GameRendererMixin} lets the hand be drawn although the camera
 * is a spectator. Leaving POV empties the camera's hands again.
 */
public final class PovHands {
  private static LocalPlayer mirroring;

  private PovHands() {}

  /** Whether the hand is shown now: a replay in POV, looking through another player. */
  public static boolean showing() {
    Minecraft mc = Minecraft.getInstance();
    return mirroring != null
        && mirroring == mc.player
        && io.github.thexykril.reizo.fabric.RecorderClient.get().config().povHand
        && ReplayPlayback.isActive()
        && ReplayCamera.mode() == ReplayCamera.Mode.POV
        && mc.getCameraEntity() instanceof Player target
        && target != mc.player;
  }

  /** Whether an export in POV is running: it hides the HUD, but the hand stays. */
  public static boolean inExport() {
    return io.github.thexykril.reizo.fabric.export.ExportSession.isExporting()
        && io.github.thexykril.reizo.fabric.RecorderClient.get().config().showPlayerHud
        && showing();
  }

  /**
   * Whether the hand stays although the HUD is hidden: in POV in the editor (its viewer hides the
   * HUD, but the hand is part of the shot) and in a POV export with the recorded player's HUD on.
   */
  public static boolean keepsHand() {
    return showing()
        && (Minecraft.getInstance().screen instanceof io.github.thexykril.reizo.fabric.ui.EditorView
            || inExport());
  }

  /** At the end of every client tick of a replay, after entities have moved. */
  public static void tick(Minecraft mc) {
    LocalPlayer me = mc.player;
    if (me == null) {
      mirroring = null;
      return;
    }
    if (ReplayCamera.mode() != ReplayCamera.Mode.POV
        || !io.github.thexykril.reizo.fabric.RecorderClient.get().config().povHand
        || !(mc.getCameraEntity() instanceof Player target)
        || target == me) {
      if (mirroring == me) {
        clear(me);
      }
      mirroring = null;
      return;
    }
    mirroring = me;
    // Stand where the recorded player's eyes are: the hand is lit from here, and leaving the view
    // later keeps the camera at the same spot.
    // Other players' yaw is wrapped to -180..180; the hand sways by the gap between the yaw and
    // the trailing yBob, so a jump of 360 swung it to the middle. Keep the yaw continuous.
    // The hand sways by how far the look moved since the last ticks (yBob trails the look). Use the
    // recorded look when there is one: the entity's is smoothed and late, which made the hand drift
    // and lag unlike the game's.
    float[] look = PovView.exactLook(target);
    float yaw = PovView.near(me.getYRot(), look != null ? look[0] : target.getYRot());
    float pitch = look != null ? look[1] : target.getXRot();
    me.snapTo(target.getX(), target.getEyeY() - me.getEyeHeight(), target.getZ(), yaw, pitch);
    me.setYRot(yaw); // snapTo may wrap it
    if (look == null) {
      me.yRotO = PovView.near(yaw, target.yRotO);
      me.xRotO = target.xRotO;
    }
    // The hand trails the look and springs back to rest, as the game does for the player it
    // controls. The game skips this for a player that is not the camera, which left yBob where it
    // was: the hand drifted with every turn and only snapped back when the gap wrapped around.
    me.yBobO = PovView.near(yaw, me.yBob);
    me.xBobO = me.xBob;
    me.yBob = me.yBobO + (yaw - me.yBobO) * 0.5f;
    me.xBob = me.xBob + (pitch - me.xBob) * 0.5f;
    copy(me, target, EquipmentSlot.MAINHAND);
    copy(me, target, EquipmentSlot.OFFHAND);
    boolean newSwing = swingStarted(target);
    copySwing(me, target);
    if (newSwing && !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b
        && b.getType() != net.minecraft.world.phys.HitResult.Type.MISS)) {
      // An attack or a swing at the air: the game lowers the hand and lets it come back up as the
      // attack recharges. Mining a block swings without that.
      me.resetAttackStrengthTicker();
    }
    // The skin's second layer (the sleeve) shows as the viewed player chose.
    var layers = io.github.thexykril.reizo.fabric.mixin.AvatarDataAccessors.reizo$skinLayers();
    Byte shown = target.getEntityData().get(layers);
    if (!shown.equals(me.getEntityData().get(layers))) {
      me.getEntityData().set(layers, shown);
    }
    // Eating, drinking, drawing a bow, blocking: the flags carry the hand in use.
    me.getEntityData()
        .set(
            LivingEntityDataAccessors.reizo$livingFlags(),
            target.getEntityData().get(LivingEntityDataAccessors.reizo$livingFlags()));
    ((PovHandAccessors) me).reizo$setUseItem(target.getUseItem());
    ((PovHandAccessors) me).reizo$setUseItemRemaining(target.getUseItemRemainingTicks());
    ((LocalPlayerUseAccessor) me).reizo$setStartedUsingItem(target.isUsingItem());
  }

  private static void copy(LocalPlayer me, Player target, EquipmentSlot slot) {
    ItemStack want = target.getItemBySlot(slot);
    if (!ItemStack.matches(me.getItemBySlot(slot), want)) {
      me.setItemSlot(slot, want.copy());
    }
  }

  private static Object lastSwing;
  private static int lastSwingTime = Integer.MAX_VALUE;

  /** Whether the viewed player started a new arm swing since the last tick. */
  private static boolean swingStarted(Player target) {
    //? if >=26.3 {
    /*Object swing = target.getCurrentSwing();
    boolean started = swing != null && swing != lastSwing;
    lastSwing = swing;
    return started;
    *///?} else {
    int time = target.swinging ? target.swingTime : Integer.MAX_VALUE;
    boolean started = time < lastSwingTime;
    lastSwingTime = time;
    return started;
    //?}
  }

  private static void copySwing(LocalPlayer me, Player target) {
    //? if >=26.3 {
    /*// 26.3 keeps the swing in a private state object; the game is unobfuscated, so its fields
    // keep these names at run time.
    try {
      java.lang.reflect.Field state =
          net.minecraft.world.entity.LivingEntity.class.getDeclaredField("swingState");
      state.setAccessible(true);
      Object from = state.get(target);
      Object to = state.get(me);
      for (java.lang.reflect.Field f : from.getClass().getDeclaredFields()) {
        if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
          f.setAccessible(true);
          f.set(to, f.get(from));
        }
      }
    } catch (ReflectiveOperationException | RuntimeException e) {
      // No swing then; the hand and items still show.
    }
    *///?} else {
    me.swinging = target.swinging;
    me.swingingArm = target.swingingArm;
    me.swingTime = target.swingTime;
    me.attackAnim = target.attackAnim;
    me.oAttackAnim = target.oAttackAnim;
    //?}
  }

  /** Empties the camera's hands when POV ends. */
  private static void clear(LocalPlayer me) {
    me.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    me.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
    me.getEntityData().set(LivingEntityDataAccessors.reizo$livingFlags(), (byte) 0);
    ((PovHandAccessors) me).reizo$setUseItem(ItemStack.EMPTY);
    ((PovHandAccessors) me).reizo$setUseItemRemaining(0);
    ((LocalPlayerUseAccessor) me).reizo$setStartedUsingItem(false);
  }

  /** The replay ended. */
  public static void reset() {
    Minecraft mc = Minecraft.getInstance();
    if (mirroring != null && mirroring == mc.player) {
      clear(mirroring);
    }
    mirroring = null;
  }
}
