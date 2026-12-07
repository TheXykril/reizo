/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import io.github.thexykril.reizo.core.export.VerticalLayout
import io.github.thexykril.reizo.fabric.playback.ExportPreview
import kotlinx.coroutines.delay
import org.polyfrost.compose.backend.PolyImageBitmap
import org.polyfrost.compose.render.ImageLoader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.thexykril.reizo.core.export.ExportFormat
import io.github.thexykril.reizo.core.export.FfmpegCommand
import io.github.thexykril.reizo.core.export.UploadPreset
import io.github.thexykril.reizo.fabric.RecorderClient
import io.github.thexykril.reizo.fabric.export.ExportControls
import io.github.thexykril.reizo.fabric.playback.ReplayEditor
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.LabeledField
import org.polyfrost.oneconfig.api.ui.v1.components.Select
import org.polyfrost.oneconfig.api.ui.v1.components.Slider
import org.polyfrost.oneconfig.api.ui.v1.components.SurfaceKind
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.components.themedSurface
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigComposeScreen
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/**
 * Export settings built from OneConfig's own controls (ADR 0017, ADR 0023), drawn by OneConfig's
 * Compose UI so it matches OneClient and follows its theme and UI scale.
 */
class ComposeExportScreen(private val parent: Screen?) :
    OneConfigComposeScreen(Component.translatable("reizo.export.title"), parent),
    ExportSettingsView {

    // The replay stays visible behind the card; no blur, dimming or menu panorama.
    override val blurBackground: Boolean get() = false
    override val panoramaBackground: Boolean get() = false
    override val dimBackground: Boolean get() = true

    private val formats: List<ExportFormat>
    private val problem: String?

    init {
        val ffmpeg = FfmpegCommand.locate(RecorderClient.get().config().ffmpegPath, System.getenv("PATH"))
        formats = ffmpeg.map { ExportOptions.formatsOf(it) }.orElse(listOf())
        problem = when {
            ffmpeg.isEmpty -> "reizo.export.no_ffmpeg"
            formats.isEmpty() -> "reizo.export.no_formats"
            else -> null
        }
    }

    override fun offeredFormats(): List<ExportFormat> = formats

    private fun t(key: String, vararg args: Any): String = Component.translatable(key, *args).string

    /** Follows OneConfig's (OneClient's) UI scale, as its own menu does. */
    override val uiScale: Float get() = UiScale.factor()

    @Composable
    override fun Content() {
        val project = ReplayEditor.project() ?: return
        val r = project.render
        // One counter: any change recomposes, reading the saved project values again.
        var version by remember { mutableIntStateOf(0) }
        fun changed() {
            ReplayEditor.changed()
            version++
        }
        version.let { }
        val theme = OneConfigTheme.current
        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 820.dp).fillMaxWidth().themedSurface(SurfaceKind.Panel).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header, like an app's export dialog.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(OneConfigTheme.accent, OneConfigTheme.accent.copy(alpha = 0.6f)))),
                        contentAlignment = Alignment.Center,
                    ) { GlyphIcon(Glyph.EXPORT, Color.White, 16.dp) }
                    Column(Modifier.weight(1f)) {
                        Text(t("reizo.export.title"), style = OneConfigTheme.typography.titleSmall)
                        Text(ReplayPlayback.metadata()?.name ?: "", color = theme.textColorSecondary, style = OneConfigTheme.typography.caption, maxLines = 1)
                    }
                    ToolButton(Glyph.CLOSE, t("gui.back"), { dismiss() })
                }
                // One-click presets for where the video goes.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("reizo.export.presets"), color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
                    for (preset in UploadPreset.ALL) {
                        val on = preset.matches(r.width, r.height, r.fps, r.motionBlur, r.shutterAngle)
                        TextButton(
                            t("reizo.export.preset." + preset.id()),
                            {
                                r.width = preset.width()
                                r.height = preset.height()
                                r.fps = preset.fps()
                                r.crf = preset.crf()
                                r.motionBlur = preset.motionBlur()
                                r.shutterAngle = preset.shutterAngle()
                                // Phone apps cover the bottom of vertical videos (ADR 0036).
                                if (preset.vertical()) r.phoneSafeArea = true
                                changed()
                            },
                            style = if (on) ControlStyle.Secondary else ControlStyle.Ghost,
                            size = ControlSize.Compact,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Settings, in sections.
                    Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Section(Glyph.FILM, t("reizo.export.section.video")) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LabeledField(t("reizo.export.resolution"), Modifier.weight(1f)) {
                                    Select(
                                        selected = ExportOptions.closest(r.width, r.height),
                                        options = ExportOptions.RESOLUTIONS,
                                        onSelect = {
                                            r.width = it.width()
                                            r.height = it.height()
                                            changed()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { it.label().string },
                                    )
                                }
                                LabeledField(t("reizo.export.fps"), Modifier.weight(1f)) {
                                    Select(
                                        selected = if (r.fps in ExportOptions.FRAME_RATES) r.fps else 60,
                                        options = ExportOptions.FRAME_RATES,
                                        onSelect = {
                                            r.fps = it
                                            changed()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { "$it fps" },
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LabeledField(t("reizo.export.quality"), Modifier.weight(1f)) {
                                    Select(
                                        selected = ExportOptions.closestQuality(r.crf),
                                        options = ExportOptions.QUALITIES,
                                        onSelect = {
                                            r.crf = it
                                            changed()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { ExportOptions.qualityLabel(it).string },
                                    )
                                }
                                if (formats.isNotEmpty()) {
                                    if (ExportFormat.forEncoder(r.codec) !in formats) {
                                        r.codec = formats[0].encoder()
                                    }
                                    LabeledField(t("reizo.export.format"), Modifier.weight(1f)) {
                                        Select(
                                            selected = ExportFormat.forEncoder(r.codec),
                                            options = formats,
                                            onSelect = {
                                                r.codec = it.encoder()
                                                changed()
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            label = { it.label() },
                                        )
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LabeledField(t("reizo.export.motion_blur"), Modifier.weight(1f)) {
                                    Select(
                                        selected = if (r.motionBlur in ExportOptions.MOTION_BLUR) r.motionBlur else 1,
                                        options = ExportOptions.MOTION_BLUR,
                                        onSelect = {
                                            r.motionBlur = it
                                            changed()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { if (it <= 1) t("options.off") else t("reizo.export.blur_samples", it) },
                                    )
                                }
                                // How long the shutter stays open per frame (ADR 0037).
                                if (r.motionBlur > 1) {
                                    LabeledField(t("reizo.export.shutter"), Modifier.weight(1f)) {
                                        Select(
                                            selected = if (r.shutterAngle in UploadPreset.SHUTTER_ANGLES) r.shutterAngle else 180,
                                            options = UploadPreset.SHUTTER_ANGLES,
                                            onSelect = {
                                                r.shutterAngle = it
                                                changed()
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            label = { t("reizo.export.shutter.angle", it) },
                                        )
                                    }
                                }
                            }
                            // A vertical video keeps the HUD above what phone apps cover (ADR 0036).
                            if (r.height > r.width) {
                                LabeledField(t("reizo.export.phone_safe")) {
                                    Select(
                                        selected = r.phoneSafeArea,
                                        options = listOf(true, false),
                                        onSelect = {
                                            r.phoneSafeArea = it
                                            changed()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { if (it) t("reizo.export.phone_safe.on") else t("reizo.export.phone_safe.off") },
                                    )
                                }
                            }
                        }
                        Section(Glyph.MUSIC, t("reizo.export.section.audio")) {
                            Slider(
                                value = if (r.audio) r.soundVolume.toFloat() else 0f,
                                onValueChange = {
                                    val v = it.toInt()
                                    r.audio = v > 0
                                    if (v > 0) r.soundVolume = v
                                    version++
                                },
                                onValueChangeFinished = { changed() },
                                range = 0f..100f,
                                step = 5f,
                                label = t("reizo.export.audio"),
                                valueText = { if (it <= 0f) t("options.off") else "${it.toInt()}%" },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Slider(
                                value = r.musicVolume.toFloat(),
                                onValueChange = {
                                    r.musicVolume = it.toInt()
                                    version++
                                },
                                onValueChangeFinished = { changed() },
                                range = 0f..100f,
                                step = 5f,
                                label = t("reizo.export.music"),
                                valueText = { if (it <= 0f) t("options.off") else "${it.toInt()}%" },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Section(Glyph.DISK, t("reizo.export.file")) {
                            var file by remember { mutableStateOf(r.output ?: "") }
                            TextField(
                                value = file,
                                onValueChange = {
                                    file = it
                                    r.output = if (it.isBlank()) null else it.trim()
                                    changed()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = t("reizo.export.file_hint"),
                            )
                        }
                    }
                    // What comes out: the frame's shape and the numbers, then the button.
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(theme.componentBackground.copy(alpha = 0.5f)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(t("reizo.export.summary").uppercase(), color = theme.textColorSecondary, style = OneConfigTheme.typography.eyebrow)
                        // The replay at the playhead as the video will frame it (ADR 0041).
                        FramePreview(r.width, r.height, r.phoneSafeArea, Modifier.fillMaxWidth().height(200.dp))
                        PreviewScrub()
                        val size = if (r.width <= 0) t("reizo.export.resolution.window") else "${r.width}\u00d7${r.height}"
                        Fact(Glyph.FILM, t("reizo.export.resolution"), size)
                        Fact(Glyph.CLOCK, t("reizo.export.fps"), "${r.fps} fps")
                        Fact(Glyph.DISK, t("reizo.export.format"), formats.firstOrNull { it.encoder() == r.codec }?.label() ?: "\u2014")
                        Fact(Glyph.IN_POINT, t("reizo.export.length"), lengthText())
                        Spacer(Modifier.weight(1f, fill = false).height(6.dp))
                        Text(
                            if (problem != null) t(problem) else rangeText(),
                            color = if (problem != null) theme.error else theme.textColorSecondary,
                            style = OneConfigTheme.typography.caption,
                        )
                        TextButton(
                            t("reizo.export.start"),
                            { startExport() },
                            Modifier.fillMaxWidth(),
                            style = ControlStyle.Primary,
                            enabled = problem == null,
                            fillWidth = true,
                            leading = { GlyphIcon(Glyph.EXPORT, theme.accentTextColor, 14.dp) },
                        )
                        TextButton(t("gui.back"), { dismiss() }, Modifier.fillMaxWidth(), fillWidth = true)
                    }
                }
            }
        }
    }

    /** A titled section card. */
    @Composable
    private fun Section(glyph: Glyph, title: String, content: @Composable () -> Unit) {
        val theme = OneConfigTheme.current
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(theme.componentBackground.copy(alpha = 0.35f)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlyphIcon(glyph, OneConfigTheme.accent, 14.dp)
                Text(title.uppercase(), color = theme.textColorSecondary, style = OneConfigTheme.typography.eyebrow)
            }
            content()
        }
    }

    @Composable
    private fun Fact(glyph: Glyph, label: String, value: String) {
        val theme = OneConfigTheme.current
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlyphIcon(glyph, theme.textColorSecondary, 13.dp)
            Text(label, Modifier.weight(1f), color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
            Text(value, style = OneConfigTheme.typography.smallMedium, maxLines = 1)
        }
    }

    /** The output frame's shape (wide, vertical or the window's), drawn to scale in the box. */
    @Composable
    private fun FramePreview(w: Int, h: Int, phoneSafe: Boolean, modifier: Modifier) {
        val mc = Minecraft.getInstance()
        val win = mc.window
        val fw = if (w > 0) w else win.width
        val fh = if (h > 0) h else win.height
        val accent = OneConfigTheme.accent
        val dim = OneConfigTheme.current.textColorSecondary
        // A new picture of the replay comes a few times a second.
        var seen by remember { mutableIntStateOf(-1) }
        LaunchedEffect(Unit) {
            while (true) {
                val v = ExportPreview.version()
                if (v != seen) seen = v
                delay(100)
            }
        }
        val image = remember(seen) {
            ExportPreview.picture()?.let { png ->
                try {
                    ImageLoader.fromBytes(png)?.let { PolyImageBitmap(it) }
                } catch (e: Throwable) {
                    null
                }
            }
        }
        val portrait = VerticalLayout.portrait(fw, fh)
        val guiScale = VerticalLayout.guiScale(fw, fh, maxOf(1, win.width), maxOf(1, win.height), maxOf(1, win.guiScale.toInt()))
        val hotbar = t("reizo.export.preview.hotbar")
        val covered = t("reizo.export.preview.covered")
        val measurer = rememberTextMeasurer()
        val small = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = 8.sp)
        Canvas(modifier) {
            val aspect = fw.toFloat() / maxOf(1, fh)
            var bw = size.width
            var bh = bw / aspect
            if (bh > size.height) {
                bh = size.height
                bw = bh * aspect
            }
            val left = (size.width - bw) / 2
            val top = (size.height - bh) / 2
            val corner = CornerRadius(6.dp.toPx())
            if (image != null) {
                // The video keeps the window's height of view: a narrower video shows the middle of
                // the picture; a wider one is shown cropped top and bottom (the export sees more).
                val iw = image.width
                val ih = image.height
                val imgAspect = iw.toFloat() / maxOf(1, ih)
                // The whole picture, scaled to cover the box and centred; the box clips it.
                val dw = if (aspect < imgAspect) bh * imgAspect else bw
                val dh = if (aspect < imgAspect) bh else bw / imgAspect
                clipRect(left, top, left + bw, top + bh) {
                    drawImage(
                        image,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(iw, ih),
                        dstOffset = IntOffset((left - (dw - bw) / 2).toInt(), (top - (dh - bh) / 2).toInt()),
                        dstSize = IntSize(dw.toInt() + 1, dh.toInt() + 1),
                    )
                    // Where the HUD goes: the hotbar at the export's GUI scale (ADR 0036).
                    val guiW = fw / guiScale.toFloat()
                    val guiH = fh / guiScale.toFloat()
                    val unit = bw / guiW
                    val lift = if (portrait && phoneSafe) VerticalLayout.lift(guiH.toInt()) else 0
                    val hbW = 182 * unit
                    val hbH = 22 * unit
                    val hbX = left + (bw - hbW) / 2
                    val hbY = top + bh - (22 + lift) * unit
                    drawRect(Color.Black.copy(alpha = 0.25f), Offset(hbX, hbY), Size(hbW, hbH))
                    drawRect(Color.White.copy(alpha = 0.7f), Offset(hbX, hbY), Size(hbW, hbH), style = Stroke(1f))
                    if (hbH > 9.dp.toPx() * 0.8f) {
                        drawText(measurer, hotbar, Offset(hbX + 2.dp.toPx(), hbY), small, maxLines = 1)
                    }
                    if (portrait) {
                        // What phone apps cover: captions and buttons at the bottom, actions on the right.
                        val band = bh * VerticalLayout.SAFE_BOTTOM.toFloat()
                        drawRect(Color(0xFFFF4D6A).copy(alpha = 0.22f), Offset(left, top + bh - band), Size(bw, band))
                        drawText(measurer, covered, Offset(left + 3.dp.toPx(), top + bh - band + 1.dp.toPx()), small, maxLines = 1)
                        val r = bw * 0.045f
                        for (k in 0 until 4) {
                            drawCircle(Color.White.copy(alpha = 0.3f), r, Offset(left + bw - r * 2.2f, top + bh * (0.5f + k * 0.09f)))
                        }
                    }
                }
            } else {
                drawRoundRect(
                    Brush.linearGradient(listOf(accent.copy(alpha = 0.35f), accent.copy(alpha = 0.08f)), Offset(left, top), Offset(left + bw, top + bh)),
                    Offset(left, top), Size(bw, bh), corner,
                )
                val side = minOf(bw, bh) * 0.32f
                glyph(Glyph.PLAY, Color.White.copy(alpha = 0.85f), side, Offset(left + (bw - side) / 2, top + (bh - side) / 2))
            }
            drawRoundRect(accent.copy(alpha = 0.8f), Offset(left, top), Size(bw, bh), corner, style = Stroke(1.5f.dp.toPx()))
            // Thirds, as a camera's guides.
            for (k in 1..2) {
                drawLine(dim.copy(alpha = 0.25f), Offset(left + bw * k / 3, top), Offset(left + bw * k / 3, top + bh), 1f)
                drawLine(dim.copy(alpha = 0.25f), Offset(left, top + bh * k / 3), Offset(left + bw, top + bh * k / 3), 1f)
            }
        }
    }

    /** Picks the moment the preview shows: anywhere in the video, seeking when let go. */
    @Composable
    private fun PreviewScrub() {
        val server = ReplayPlayback.current() ?: return
        val seq = ReplayEditor.sequence()
        val duration = server.script().durationMs()
        val start = if (seq.isEmpty) maxOf(0L, ReplayEditor.inMs()) else 0L
        val end = if (seq.isEmpty) (if (ReplayEditor.outMs() < 0) duration else minOf(ReplayEditor.outMs(), duration)) else seq.durationMs()
        if (end <= start) return
        var at by remember { mutableStateOf(ReplayEditor.videoNow().coerceIn(start, end).toFloat()) }
        Slider(
            value = at,
            onValueChange = { at = it },
            onValueChangeFinished = { ReplayEditor.seekVideo(at.toLong()) },
            range = start.toFloat()..end.toFloat(),
            step = 0f,
            label = t("reizo.export.preview.frame"),
            valueText = { ReplayHud.time((it - start).toLong()) },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    /** How long the exported video runs. */
    private fun lengthText(): String {
        val server = ReplayPlayback.current() ?: return "\u2014"
        val seq = ReplayEditor.sequence()
        if (!seq.isEmpty) return ReplayHud.time(seq.durationMs())
        val duration = server.script().durationMs()
        val inMs = maxOf(0L, ReplayEditor.inMs())
        val outMs = if (ReplayEditor.outMs() < 0) duration else minOf(ReplayEditor.outMs(), duration)
        return ReplayHud.time(maxOf(0L, outMs - inMs))
    }

    private fun rangeText(): String {
        val server = ReplayPlayback.current() ?: return ""
        val duration = server.script().durationMs()
        val inMs = maxOf(0L, ReplayEditor.inMs())
        val outMs = if (ReplayEditor.outMs() < 0) duration else minOf(ReplayEditor.outMs(), duration)
        val whole = ReplayEditor.inMs() < 0 && ReplayEditor.outMs() < 0
        return t(
            if (whole) "reizo.export.range_all" else "reizo.export.range",
            ReplayHud.time(inMs),
            ReplayHud.time(outMs),
        )
    }

    private fun startExport() {
        // The render screen takes this screen's place at once and goes back to the editor after.
        ExportControls.exportCurrent(Minecraft.getInstance(), null, parent)
    }
}
