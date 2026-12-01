/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui

import net.minecraft.client.Minecraft
import org.polyfrost.compose.minecraft.screen.sceneDensity
import org.polyfrost.oneconfig.api.ui.v1.OneConfigPrefs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The size Reizo's screens draw at, the way OneConfig sizes its own menu (ADR 0023): its layout is
 * fitted into 90% of the window, then multiplied by the "UI scale" the player picked in OneConfig's
 * (OneClient's) settings, and snapped to 5% steps so lines stay crisp. Without this the screens
 * drew one unit per window pixel: tiny on large windows and blind to the player's scale.
 */
internal object UiScale {
    /** OneConfig's own menu layout, in its units; what it fits into the window. */
    private const val DESIGN_W = 1391f
    private const val DESIGN_H = 700f
    private const val FILL = 0.9f

    /** For tests: replaces the player's OneConfig scale (1 = 100%) when positive. */
    @JvmStatic
    @Volatile
    var override = 0f

    /** The player's UI scale in OneConfig's settings, 1 = 100%. */
    @JvmStatic
    fun preference(): Float {
        if (override > 0f) return override
        val s = runCatching { OneConfigPrefs.uiScale }.getOrDefault(1f)
        return if (s.isFinite() && s > 0f) s.coerceIn(0.5f, 2f) else 1f
    }

    /**
     * The factor on top of the window's own pixel density (what a Compose screen's uiScale is),
     * for a window [w] by [h] pixels.
     */
    @JvmStatic
    @JvmOverloads
    fun factor(w: Int = Minecraft.getInstance().window.width, h: Int = Minecraft.getInstance().window.height): Float {
        if (w <= 0 || h <= 0) return 1f
        val base = runCatching { sceneDensity() }.getOrDefault(1f).coerceAtLeast(1f)
        val fit = min(FILL * w / (DESIGN_W * base), FILL * h / (DESIGN_H * base))
        val wanted = fit * preference()
        // Whole 5% steps of a pixel per unit, never below half size.
        val steps = (wanted * base * 20f).roundToInt().coerceAtLeast(10)
        return steps / 20f / base
    }
}
