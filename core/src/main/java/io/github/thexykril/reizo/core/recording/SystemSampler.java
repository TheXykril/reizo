/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.recording;

import io.github.thexykril.reizo.core.format.SystemState;

/**
 * Decides when to record the memory and battery state: at most once every {@link #INTERVAL_NANOS},
 * and only when what a widget shows (memory in whole megabytes, the battery) changed.
 */
public final class SystemSampler {
  /** The memory widget updates about once a second. */
  public static final long INTERVAL_NANOS = 1_000_000_000L;

  private static final long MB = 1024 * 1024;

  private SystemState last;
  private long lastNanos;

  /** Whether a sample is due at {@code nanos}; read the state only then. */
  public boolean due(long nanos) {
    return last == null || nanos - lastNanos >= INTERVAL_NANOS;
  }

  /** Returns the state to record, or null when nothing a widget shows changed. */
  public SystemState sample(long nanos, SystemState now) {
    if (!due(nanos)) {
      return null;
    }
    lastNanos = nanos;
    if (last != null
        && last.usedMemory() / MB == now.usedMemory() / MB
        && last.maxMemory() / MB == now.maxMemory() / MB
        && last.batteryPercent() == now.batteryPercent()
        && last.batteryFlags() == now.batteryFlags()
        && last.batteryRemaining() == now.batteryRemaining()) {
      return null;
    }
    last = now;
    return now;
  }

  /** Writes the next due sample whatever it holds (a new recording or segment starts). */
  public void reset() {
    last = null;
  }
}
