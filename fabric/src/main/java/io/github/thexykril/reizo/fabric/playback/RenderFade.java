/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

/** How much of an entity's body its render state draws (see {@link CameraBlend#fade}). */
public interface RenderFade {
  float reizo$fade();

  void reizo$setFade(float fade);
}
