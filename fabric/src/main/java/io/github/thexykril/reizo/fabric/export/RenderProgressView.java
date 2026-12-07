/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.export;

/**
 * The render screen shown during an export (ADR 0027). The export captures each frame before this
 * screen is drawn over it, so the screen can stay open the whole time and never ends up in the
 * video.
 */
public interface RenderProgressView {}
