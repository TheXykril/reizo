/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.capture;

import io.github.thexykril.reizo.core.format.SystemState;
import java.lang.reflect.Method;

/**
 * Reads what OneClient's memory and battery widgets show, for {@link
 * io.github.thexykril.reizo.core.format.FrameType#PLAYER_SYSTEM} frames. The battery comes from
 * EvergreenHUD's own reading (refreshed while its battery widget is in use), found by reflection
 * because Reizo does not depend on it; without it the battery is recorded as unknown.
 */
public final class SystemCapture {
  private static final String BATTERY = "org.polyfrost.evergreenhud.client.utils.battery.Battery";

  private static boolean batteryMissing;
  private static Object companion;
  private static Method latest;

  private SystemCapture() {}

  public static SystemState read() {
    Runtime rt = Runtime.getRuntime();
    long used = Math.max(0, rt.totalMemory() - rt.freeMemory());
    int percent = SystemState.NO_BATTERY;
    int flags = 0;
    int remaining = -1;
    Object battery = latestBattery();
    if (battery != null && !battery.getClass().getSimpleName().equals("UnknownBattery")) {
      try {
        percent = (int) call(battery, "getPercentage");
        flags |= (boolean) call(battery, "isCharging") ? SystemState.CHARGING : 0;
        flags |= (boolean) call(battery, "isBatterySaverEnabled") ? SystemState.SAVER : 0;
        remaining = (int) call(battery, "getLifetimeRemaining");
        if (percent < 0 || percent > 100) {
          percent = SystemState.NO_BATTERY;
        }
      } catch (ReflectiveOperationException | RuntimeException e) {
        percent = SystemState.NO_BATTERY;
        flags = 0;
        remaining = -1;
      }
    }
    return new SystemState(used, rt.maxMemory(), percent, flags, remaining);
  }

  private static Object latestBattery() {
    if (batteryMissing) {
      return null;
    }
    try {
      if (latest == null) {
        Class<?> type = Class.forName(BATTERY);
        companion = type.getField("Companion").get(null);
        latest = companion.getClass().getMethod("getLatest");
      }
      return latest.invoke(companion);
    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
      batteryMissing = true;
      return null;
    }
  }

  /** Calls a no-argument method of EvergreenHUD's battery, wherever it is declared. */
  public static Object call(Object battery, String name) throws ReflectiveOperationException {
    Method m = METHODS.get(name);
    if (m == null) {
      m = Class.forName(BATTERY, false, battery.getClass().getClassLoader()).getMethod(name);
      METHODS.put(name, m);
    }
    return m.invoke(battery);
  }

  private static final java.util.Map<String, Method> METHODS =
      new java.util.concurrent.ConcurrentHashMap<>();
}
