/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.core.format.SystemState;
import io.github.thexykril.reizo.fabric.capture.SystemCapture;
import io.github.thexykril.reizo.fabric.playback.HudSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * OneClient's battery widget showed the battery of the computer playing the replay. In a replay of
 * a recording made on a battery it shows that battery as it was then. The widget's battery type
 * is EvergreenHUD's own, so it is taken as {@code Object} ({@link Coerce}) and read reflectively
 * outside replays.
 */
@Pseudo
@Mixin(targets = "org.polyfrost.evergreenhud.client.hud.battery.BatteryHud", remap = false)
abstract class EvergreenBatteryMixin {
  private static final String BATTERY = "Lorg/polyfrost/evergreenhud/client/utils/battery/Battery;";

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = BATTERY + "getPercentage()I"))
  private static int reizo$percent(@Coerce Object battery) {
    SystemState s = HudSystem.battery();
    return s != null ? s.batteryPercent() : (int) reizo$live(battery, "getPercentage", 0);
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = BATTERY + "isCharging()Z"))
  private static boolean reizo$charging(@Coerce Object battery) {
    SystemState s = HudSystem.battery();
    return s != null
        ? (s.batteryFlags() & SystemState.CHARGING) != 0
        : (boolean) reizo$live(battery, "isCharging", false);
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = BATTERY + "isBatterySaverEnabled()Z"))
  private static boolean reizo$saver(@Coerce Object battery) {
    SystemState s = HudSystem.battery();
    return s != null
        ? (s.batteryFlags() & SystemState.SAVER) != 0
        : (boolean) reizo$live(battery, "isBatterySaverEnabled", false);
  }

  @Redirect(
      method = "*",
      require = 0,
      at = @At(value = "INVOKE", target = BATTERY + "getLifetimeRemaining()I"))
  private static int reizo$remaining(@Coerce Object battery) {
    SystemState s = HudSystem.battery();
    return s != null ? s.batteryRemaining() : (int) reizo$live(battery, "getLifetimeRemaining", -1);
  }

  private static Object reizo$live(Object battery, String name, Object fallback) {
    try {
      return SystemCapture.call(battery, name);
    } catch (ReflectiveOperationException | RuntimeException e) {
      return fallback;
    }
  }
}
