/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.IconButton
import org.polyfrost.oneconfig.api.ui.v1.components.IconButtonStyle
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/**
 * Reizo's studio pieces on top of OneConfig's components: line icons drawn as vectors (so they
 * stay sharp at every UI scale and take the theme's colours), icon buttons with OneConfig's own
 * hover, press and tooltip, separators and badges.
 */
internal enum class Glyph {
    PLAY, PAUSE, PREV, NEXT, STEP_BACK, STEP_FORWARD, KEYFRAME, SPLIT, TRANSITION, TEXT, TRASH,
    MAGNET, ZOOM_IN, ZOOM_OUT, FIT, UNDO, REDO, KEYBOARD, EXPORT, CLOSE, FILM, CAMERA, LOOK, WORLD,
    MUSIC, FLAG, PLUS, CHEVRON_DOWN, CHEVRON_RIGHT, FOLDER, SETTINGS, PENCIL, IN_POINT, OUT_POINT,
    CLOCK, DISK, LOGO, EYE_OFF, DUPLICATE, PANEL, EYE, GRID, SPARK, INFO, RESET,
}

/** Draws [glyph] in a square of [side] pixels at the top left, in a 24-unit grid. */
internal fun DrawScope.glyph(glyph: Glyph, color: Color, side: Float = size.minDimension, origin: Offset = Offset.Zero) {
    val u = side / 24f
    fun p(x: Float, y: Float) = Offset(origin.x + x * u, origin.y + y * u)
    val stroke = Stroke(width = 1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, p(x1, y1), p(x2, y2), stroke.width, StrokeCap.Round)
    fun path(fill: Boolean = false, build: Path.() -> Unit) {
        val path = Path().apply(build)
        if (fill) drawPath(path, color) else drawPath(path, color, style = stroke)
    }
    fun Path.m(x: Float, y: Float) = moveTo(origin.x + x * u, origin.y + y * u)
    fun Path.l(x: Float, y: Float) = lineTo(origin.x + x * u, origin.y + y * u)
    fun Path.q(cx: Float, cy: Float, x: Float, y: Float) = quadraticTo(origin.x + cx * u, origin.y + cy * u, origin.x + x * u, origin.y + y * u)
    fun circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) =
        if (fill) drawCircle(color, r * u, p(cx, cy)) else drawCircle(color, r * u, p(cx, cy), style = stroke)
    fun rect(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Boolean = false) =
        if (fill) drawRoundRect(color, p(x, y), Size(w * u, h * u), CornerRadius(r * u))
        else drawRoundRect(color, p(x, y), Size(w * u, h * u), CornerRadius(r * u), style = stroke)
    when (glyph) {
        Glyph.PLAY -> path(true) { m(7.5f, 4.5f); l(19.5f, 12f); l(7.5f, 19.5f); close() }
        Glyph.PAUSE -> { rect(6f, 4.5f, 4f, 15f, 1.2f, true); rect(14f, 4.5f, 4f, 15f, 1.2f, true) }
        Glyph.PREV -> { path(true) { m(18f, 5.5f); l(9f, 12f); l(18f, 18.5f); close() }; rect(5.5f, 5.5f, 2.6f, 13f, 1f, true) }
        Glyph.NEXT -> { path(true) { m(6f, 5.5f); l(15f, 12f); l(6f, 18.5f); close() }; rect(15.9f, 5.5f, 2.6f, 13f, 1f, true) }
        Glyph.STEP_BACK -> { path { m(14.5f, 6f); l(8.5f, 12f); l(14.5f, 18f) } }
        Glyph.STEP_FORWARD -> { path { m(9.5f, 6f); l(15.5f, 12f); l(9.5f, 18f) } }
        Glyph.KEYFRAME -> {
            path { m(12f, 3.5f); l(20.5f, 12f); l(12f, 20.5f); l(3.5f, 12f); close() }
            path(true) { m(12f, 8.5f); l(15.5f, 12f); l(12f, 15.5f); l(8.5f, 12f); close() }
        }
        Glyph.SPLIT -> {
            circle(6.5f, 6.5f, 2.6f); circle(6.5f, 17.5f, 2.6f)
            line(8.6f, 8.2f, 20f, 18.5f); line(8.6f, 15.8f, 20f, 5.5f)
        }
        Glyph.TRANSITION -> {
            rect(3.5f, 5.5f, 10f, 13f, 2f)
            drawRoundRect(color.copy(alpha = color.alpha * 0.35f), p(10.5f, 5.5f), Size(10f * u, 13f * u), CornerRadius(2f * u))
            rect(10.5f, 5.5f, 10f, 13f, 2f)
        }
        Glyph.TEXT -> { line(5f, 5.5f, 19f, 5.5f); line(12f, 5.5f, 12f, 19f); line(9f, 19f, 15f, 19f) }
        Glyph.TRASH -> {
            line(4f, 6.5f, 20f, 6.5f)
            path { m(9f, 6.5f); l(9.5f, 3.8f); l(14.5f, 3.8f); l(15f, 6.5f) }
            path { m(6f, 6.5f); l(7f, 20f); l(17f, 20f); l(18f, 6.5f) }
            line(10.2f, 10.5f, 10.2f, 16.5f); line(13.8f, 10.5f, 13.8f, 16.5f)
        }
        Glyph.MAGNET -> {
            path { m(5.5f, 4f); l(5.5f, 12f); q(5.5f, 19.5f, 12f, 19.5f); q(18.5f, 19.5f, 18.5f, 12f); l(18.5f, 4f) }
            line(5.5f, 8f, 9.5f, 8f); line(14.5f, 8f, 18.5f, 8f)
            path { m(9.5f, 4f); l(9.5f, 12f); q(9.5f, 15.5f, 12f, 15.5f); q(14.5f, 15.5f, 14.5f, 12f); l(14.5f, 4f) }
        }
        Glyph.ZOOM_IN, Glyph.ZOOM_OUT -> {
            circle(10.5f, 10.5f, 6.5f); line(15.3f, 15.3f, 20f, 20f); line(7.8f, 10.5f, 13.2f, 10.5f)
            if (glyph == Glyph.ZOOM_IN) line(10.5f, 7.8f, 10.5f, 13.2f)
        }
        Glyph.FIT -> {
            path { m(4f, 9f); l(4f, 4f); l(9f, 4f) }; path { m(15f, 4f); l(20f, 4f); l(20f, 9f) }
            path { m(20f, 15f); l(20f, 20f); l(15f, 20f) }; path { m(9f, 20f); l(4f, 20f); l(4f, 15f) }
        }
        Glyph.UNDO -> { path { m(9f, 14f); l(4f, 9f); l(9f, 4f) }; path { m(4f, 9f); l(14.5f, 9f); q(20f, 9f, 20f, 14.5f); q(20f, 20f, 14.5f, 20f); l(11f, 20f) } }
        Glyph.REDO -> { path { m(15f, 14f); l(20f, 9f); l(15f, 4f) }; path { m(20f, 9f); l(9.5f, 9f); q(4f, 9f, 4f, 14.5f); q(4f, 20f, 9.5f, 20f); l(13f, 20f) } }
        Glyph.KEYBOARD -> {
            rect(2.5f, 6f, 19f, 12.5f, 2.2f)
            for (x in listOf(6.5f, 10f, 13.5f, 17f)) circle(x, 10f, 0.55f, true)
            line(8f, 14.5f, 16f, 14.5f)
        }
        Glyph.EXPORT -> {
            path { m(12f, 15f); l(12f, 3.5f) }; path { m(7.5f, 8f); l(12f, 3.5f); l(16.5f, 8f) }
            path { m(4.5f, 13.5f); l(4.5f, 18.5f); q(4.5f, 20.5f, 6.5f, 20.5f); l(17.5f, 20.5f); q(19.5f, 20.5f, 19.5f, 18.5f); l(19.5f, 13.5f) }
        }
        Glyph.CLOSE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        Glyph.FILM -> {
            rect(3f, 5f, 18f, 14f, 2.2f)
            line(7.5f, 5f, 7.5f, 19f); line(16.5f, 5f, 16.5f, 19f)
            line(3f, 12f, 7.5f, 12f); line(16.5f, 12f, 21f, 12f)
        }
        Glyph.CAMERA -> {
            rect(3f, 7f, 13f, 10f, 2f)
            path { m(16f, 10.5f); l(21f, 7.5f); l(21f, 16.5f); l(16f, 13.5f) }
        }
        Glyph.LOOK -> {
            circle(12f, 12f, 8f)
            path(true) { m(12f, 4f); q(20f, 4f, 20f, 12f); q(20f, 20f, 12f, 20f); close() }
        }
        Glyph.WORLD -> {
            circle(12f, 12f, 4f)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val c = kotlin.math.cos(a).toFloat()
                val s = kotlin.math.sin(a).toFloat()
                line(12f + c * 6.8f, 12f + s * 6.8f, 12f + c * 9f, 12f + s * 9f)
            }
        }
        Glyph.MUSIC -> {
            path { m(9f, 17.5f); l(9f, 5.5f); l(19f, 3.8f); l(19f, 15.5f) }
            circle(6.6f, 17.6f, 2.5f, true); circle(16.6f, 15.6f, 2.5f, true)
        }
        Glyph.FLAG -> { line(5.5f, 3.5f, 5.5f, 21f); path(true) { m(5.5f, 4f); l(18.5f, 4f); l(15f, 8.5f); l(18.5f, 13f); l(5.5f, 13f); close() } }
        Glyph.PLUS -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        Glyph.CHEVRON_DOWN -> path { m(6.5f, 9.5f); l(12f, 15f); l(17.5f, 9.5f) }
        Glyph.CHEVRON_RIGHT -> path { m(9.5f, 6.5f); l(15f, 12f); l(9.5f, 17.5f) }
        Glyph.FOLDER -> path { m(3f, 7f); q(3f, 5f, 5f, 5f); l(9.5f, 5f); l(11.5f, 7.5f); l(19f, 7.5f); q(21f, 7.5f, 21f, 9.5f); l(21f, 17.5f); q(21f, 19.5f, 19f, 19.5f); l(5f, 19.5f); q(3f, 19.5f, 3f, 17.5f); close() }
        Glyph.SETTINGS -> {
            circle(12f, 12f, 3f)
            for (i in 0 until 6) {
                val a = Math.toRadians(i * 60.0)
                val c = kotlin.math.cos(a).toFloat()
                val s = kotlin.math.sin(a).toFloat()
                line(12f + c * 6f, 12f + s * 6f, 12f + c * 8.8f, 12f + s * 8.8f)
            }
            circle(12f, 12f, 6.2f)
        }
        Glyph.PENCIL -> { path { m(4f, 20f); l(5f, 15.5f); l(16f, 4.5f); l(19.5f, 8f); l(8.5f, 19f); close() }; line(13.5f, 7f, 17f, 10.5f) }
        Glyph.IN_POINT -> { path { m(10f, 4f); l(6f, 4f); l(6f, 20f); l(10f, 20f) }; path(true) { m(11f, 8f); l(17f, 12f); l(11f, 16f); close() } }
        Glyph.OUT_POINT -> { path { m(14f, 4f); l(18f, 4f); l(18f, 20f); l(14f, 20f) }; path(true) { m(13f, 8f); l(7f, 12f); l(13f, 16f); close() } }
        Glyph.INFO -> { circle(12f, 12f, 8.5f); line(12f, 11f, 12f, 16.5f); circle(12f, 7.6f, 1.1f, true) }
        Glyph.RESET -> { path { m(5f, 12f); q(5f, 5f, 12f, 5f); q(19f, 5f, 19f, 12f); q(19f, 19f, 12f, 19f); q(7.5f, 19f, 5.8f, 15.5f) }; path { m(5f, 7.5f); l(5f, 12f); l(9.5f, 12f) } }
        Glyph.CLOCK -> { circle(12f, 12f, 8.5f); path { m(12f, 7f); l(12f, 12f); l(15.5f, 14f) } }
        Glyph.DISK -> { rect(4f, 4f, 16f, 16f, 2.5f); rect(8f, 4f, 8f, 5.5f, 1f); circle(12f, 14.5f, 2.3f) }
        Glyph.EYE_OFF -> {
            path { m(3f, 12f); q(7.5f, 5.5f, 12f, 5.5f); q(16.5f, 5.5f, 21f, 12f); q(16.5f, 18.5f, 12f, 18.5f); q(7.5f, 18.5f, 3f, 12f); close() }
            circle(12f, 12f, 2.8f)
            line(4f, 4f, 20f, 20f)
        }
        Glyph.SPARK -> {
            path { m(12f, 3f); l(13.8f, 10.2f); l(21f, 12f); l(13.8f, 13.8f); l(12f, 21f); l(10.2f, 13.8f); l(3f, 12f); l(10.2f, 10.2f); close() }
            line(19f, 3.5f, 19f, 7.5f); line(17f, 5.5f, 21f, 5.5f)
        }
        Glyph.GRID -> { rect(3f, 5f, 18f, 14f, 2.2f); line(9f, 5f, 9f, 19f); line(15f, 5f, 15f, 19f); line(3f, 9.7f, 21f, 9.7f); line(3f, 14.3f, 21f, 14.3f) }
        Glyph.PANEL -> { rect(3f, 5f, 18f, 14f, 2.2f); line(15f, 5f, 15f, 19f) }
        Glyph.EYE -> {
            path { m(3f, 12f); q(7.5f, 5.5f, 12f, 5.5f); q(16.5f, 5.5f, 21f, 12f); q(16.5f, 18.5f, 12f, 18.5f); q(7.5f, 18.5f, 3f, 12f); close() }
            circle(12f, 12f, 2.8f)
        }
        Glyph.DUPLICATE -> { rect(8f, 8f, 12f, 12f, 2f); path { m(16f, 8f); l(16f, 6f); q(16f, 4f, 14f, 4f); l(6f, 4f); q(4f, 4f, 4f, 6f); l(4f, 14f); q(4f, 16f, 6f, 16f); l(8f, 16f) } }
        Glyph.LOGO -> {
            // Reizo's mark (as in its mod icon): an R with a play button in its bowl.
            path { m(7.3f, 18.4f); l(7.3f, 5.6f); l(13.1f, 5.6f); q(17.2f, 5.6f, 17.2f, 9.75f); q(17.2f, 13.9f, 13.1f, 13.9f); l(7.3f, 13.9f) }
            path { m(12f, 14.1f); l(17.3f, 18.4f) }
            path(true) { m(10.8f, 8f); l(13.6f, 9.75f); l(10.8f, 11.5f); close() }
        }
    }
}

/** Reizo's mod icon as a Compose image (null if it can't be read), loaded once. */
internal object ReizoIcon {
    val image: androidx.compose.ui.graphics.ImageBitmap? by lazy {
        try {
            ReizoIcon::class.java.getResourceAsStream("/assets/reizo/icon.png")?.use { it.readBytes() }
                ?.let { org.polyfrost.compose.render.ImageLoader.fromBytes(it) }
                ?.let { org.polyfrost.compose.backend.PolyImageBitmap(it) }
        } catch (e: RuntimeException) {
            null
        }
    }
}

/** A glyph on its own, [size] square. */
@Composable
internal fun GlyphIcon(glyph: Glyph, color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { glyph(glyph, color) }
}

/**
 * An icon button: OneConfig's (hover, press, focus ring, tooltip and click sound as in OneClient)
 * with a Reizo glyph.
 */
@Composable
internal fun ToolButton(
    glyph: Glyph,
    tooltip: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean = false,
    style: IconButtonStyle = IconButtonStyle.Ghost,
    size: ControlSize = ControlSize.Regular,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
) {
    IconButton(
        contentDescription = tooltip,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        style = style,
        size = size,
        selected = selected,
        danger = danger,
        tooltip = tooltip,
    ) { tint ->
        GlyphIcon(glyph, tint, if (size == ControlSize.Compact) 14.dp else 16.dp)
    }
}

/** A thin vertical line between groups of tools. */
@Composable
internal fun ToolDivider(height: Dp = 18.dp) {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(height).background(OneConfigTheme.current.borderColor))
}

/** A small rounded label, such as a timecode or a format. */
@Composable
internal fun Badge(text: String, modifier: Modifier = Modifier, color: Color? = null, glyph: Glyph? = null) {
    val theme = OneConfigTheme.current
    val tint = color ?: theme.textColorSecondary
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(theme.chipBackground).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            GlyphIcon(glyph, tint, 11.dp)
            Box(Modifier.width(4.dp))
        }
        Text(text, color = tint, style = OneConfigTheme.typography.caption, maxLines = 1)
    }
}

/** A soft vertical sheen over a block, lighter at the top: depth without a border. */
internal fun sheen(top: Float, bottom: Float, strength: Float = 0.16f): Brush =
    Brush.verticalGradient(listOf(Color.White.copy(alpha = strength), Color.White.copy(alpha = 0f)), top, bottom)

/** A row of tools with even spacing. */
@Composable
internal fun ToolRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, content = content)
}

/**
 * Text cut short with "…" when it does not fit; hovering it then shows the whole text in a
 * OneConfig tooltip. Text that fits has no tooltip.
 */
@Composable
internal fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = OneConfigTheme.current.textColor,
    style: androidx.compose.ui.text.TextStyle = OneConfigTheme.typography.small,
    maxLines: Int = 1,
) {
    var cut by androidx.compose.runtime.remember(text) { androidx.compose.runtime.mutableStateOf(false) }
    val label: @Composable () -> Unit = {
        Text(
            text,
            modifier = if (cut) Modifier else modifier,
            color = color,
            style = style,
            maxLines = maxLines,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow) cut = true },
        )
    }
    if (cut) {
        org.polyfrost.oneconfig.api.ui.v1.components.TooltipBox(text, modifier) { label() }
    } else {
        label()
    }
}
