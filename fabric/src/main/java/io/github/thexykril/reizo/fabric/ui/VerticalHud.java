/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import io.github.thexykril.reizo.fabric.export.ExportSession;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.resources.Identifier;

/**
 * In a portrait export that keeps the bottom band clear (ADR 0036), the bottom of the HUD (hotbar,
 * health, food, air, armour, experience, the bar over the hotbar, item names, the action bar and
 * chat) is drawn higher, above the band phone apps cover with captions and buttons. Everything
 * else stays where it is.
 */
public final class VerticalHud {
  private static final List<Identifier> BOTTOM =
      List.of(
          VanillaHudElements.HOTBAR,
          VanillaHudElements.ARMOR_BAR,
          VanillaHudElements.HEALTH_BAR,
          VanillaHudElements.FOOD_BAR,
          VanillaHudElements.AIR_BAR,
          VanillaHudElements.MOUNT_HEALTH,
          VanillaHudElements.INFO_BAR,
          VanillaHudElements.EXPERIENCE_LEVEL,
          VanillaHudElements.HELD_ITEM_TOOLTIP,
          VanillaHudElements.SPECTATOR_TOOLTIP,
          VanillaHudElements.OVERLAY_MESSAGE,
          VanillaHudElements.CHAT);

  private VerticalHud() {}

  public static void register() {
    for (Identifier id : BOTTOM) {
      HudElementRegistry.replaceElement(id, VerticalHud::lifted);
    }
  }

  private static HudElement lifted(HudElement element) {
    //? if >=26.4 {
    /*// 26.4's HUD elements take the frame's timing in update(), then draw without it.
    return new HudElement() {
      @Override
      public void update(net.minecraft.client.DeltaTracker tick) {
        element.update(tick);
      }

      @Override
      public void extractRenderState(net.minecraft.client.gui.GuiGraphics graphics) {
        int lift = ExportSession.hudLift(graphics.guiHeight());
        if (lift <= 0) {
          element.extractRenderState(graphics);
          return;
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(0, -lift);
        try {
          element.extractRenderState(graphics);
        } finally {
          graphics.pose().popMatrix();
        }
      }
    };
    *///?} else {
    return (graphics, tick) -> {
      int lift = ExportSession.hudLift(graphics.guiHeight());
      if (lift <= 0) {
        //? if >=26.1 {
        /*element.extractRenderState(graphics, tick);
        *///?} else {
        element.render(graphics, tick);
        //?}
        return;
      }
      graphics.pose().pushMatrix();
      graphics.pose().translate(0, -lift);
      try {
        //? if >=26.1 {
        /*element.extractRenderState(graphics, tick);
        *///?} else {
        element.render(graphics, tick);
        //?}
      } finally {
        graphics.pose().popMatrix();
      }
    };
    //?}
  }

  /** How far the bottom HUD is lifted now, in GUI units; for Reizo's own recorded HUD too. */
  public static int lift(int guiHeight) {
    return ExportSession.hudLift(guiHeight);
  }
}
