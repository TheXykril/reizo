/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui

import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.StrokeCap
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.IconButtonStyle
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import io.github.thexykril.reizo.core.audio.MusicItem
import io.github.thexykril.reizo.core.camera.CameraKeyframe
import io.github.thexykril.reizo.core.camera.CameraShot
import io.github.thexykril.reizo.core.camera.ShakeHit
import io.github.thexykril.reizo.core.camera.FollowStyle.Framing
import io.github.thexykril.reizo.core.camera.Lens
import io.github.thexykril.reizo.core.camera.FramingGuide
import io.github.thexykril.reizo.core.timeline.Title as VTitle
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.components.NumberField
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import io.github.thexykril.reizo.fabric.settings.KeyframedSetting
import io.github.thexykril.reizo.fabric.settings.KeyframedSettings
import io.github.thexykril.reizo.fabric.playback.ReplayEntityHider
import io.github.thexykril.reizo.fabric.export.MusicFiles
import io.github.thexykril.reizo.fabric.RecorderClient
import org.polyfrost.oneconfig.api.ui.v1.components.SegmentedChips
import org.polyfrost.oneconfig.api.ui.v1.components.Slider
import org.polyfrost.oneconfig.api.ui.v1.components.MenuAction
import org.polyfrost.oneconfig.api.ui.v1.components.MenuEntry
import org.polyfrost.oneconfig.api.ui.v1.components.MenuSeparator
import org.polyfrost.oneconfig.api.ui.v1.components.contextMenu
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.thexykril.reizo.core.effects.Grade
import io.github.thexykril.reizo.core.timeline.KeyframeEdits
import io.github.thexykril.reizo.fabric.compat.Compat
import io.github.thexykril.reizo.fabric.playback.EditorViewport
import io.github.thexykril.reizo.fabric.playback.ReplayEditor
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.SurfaceKind
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.themedSurface
import org.polyfrost.oneconfig.api.ui.v1.components.Select
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigComposeScreen
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/**
 * The replay editor on OneConfig's Compose UI (ADR 0017), first slice: a top bar, a camera
 * inspector, the transport and a timeline with the ruler, the video clips, camera keyframes,
 * markers and the playhead. The world stays visible in the middle. The default editor with
 * OneConfig.
 */
class ComposeTimelineScreen(private val parent: Screen?) :
    OneConfigComposeScreen(Component.translatable("reizo.timeline.title"), parent),
    EditorView {

    override val blurBackground: Boolean get() = false
    override val panoramaBackground: Boolean get() = false
    override val dimBackground: Boolean get() = false
    override val pausesGame: Boolean get() = false

    private fun t(key: String, vararg args: Any): String = Component.translatable(key, *args).string

    /** Follows OneConfig's (OneClient's) UI scale, as its own menu does. */
    override val uiScale: Float get() = UiScale.factor()

    @Composable
    override fun Content() {
        val server = ReplayPlayback.current()
        if (server == null) {
            dismiss()
            return
        }
        // The world shows in a box, so the HUD (sized for the whole window) stays hidden meanwhile.
        if (hudHidden == null) {
            val mc = Minecraft.getInstance()
            hudHidden = Compat.hudHidden(mc)
            Compat.setHudHidden(mc, true)
        }
        // Replay time moves on its own; read it every frame.
        var now by remember { mutableLongStateOf(0L) }
        var flying by remember { mutableStateOf(false) }
        // The fill's state is read every frame so its cover appears the moment it starts, even
        // though the playhead (and so nothing else on screen) changes meanwhile.
        var fillCover by remember { mutableStateOf(-1) }
        LaunchedEffect(Unit) {
            while (true) {
                withFrameMillis {
                    now = io.github.thexykril.reizo.fabric.playback.FilmstripFill.shownTime(server)
                    val mc = Minecraft.getInstance()
                    if (thumbsVersion != io.github.thexykril.reizo.fabric.playback.ClipThumbnails.version()) thumbsVersion = io.github.thexykril.reizo.fabric.playback.ClipThumbnails.version()
                    // A double-click on the camera lane adds a keyframe once its seek has landed.
                    if (pendingKeyframe >= 0 && kotlin.math.abs(server.replayTimeMs() - pendingKeyframe) <= 150) {
                        pendingKeyframe = -1L
                        ReplayEditor.addKeyframe(mc)
                        version++
                    }
                    fillCover = if (io.github.thexykril.reizo.fabric.playback.FilmstripFill.active()) io.github.thexykril.reizo.fabric.playback.FilmstripFill.coverVersion() else -1
                    EditorFly.frame(mc)
                    flying = EditorFly.active()
                    // What films the viewer can change without an edit (a cut between shots).
                    cameraLineShown = cameraText()
                    // The preview can change without the editor (the B key, the track emptied).
                    previewOn = ReplayEditor.isPathPlaying()
                    previewAvailable = ReplayEditor.hasCameraTrack()
                }
            }
        }
        fun edited() {
            ReplayEditor.changed()
            version++
        }
        version.let { }

        BoxWithConstraints(Modifier.fillMaxSize()) {
        // The timeline takes about a third of the height, more on small windows.
        val wide = maxWidth >= 560.dp
        val rootW = constraints.maxWidth.toFloat()
        val rootH = constraints.maxHeight.toFloat()
        val backdrop = OneConfigTheme.current.pageBackground.toArgb()
        if (!wide) EditorViewport.clear()
        // The viewer takes the height its picture needs to fill the width beside the panel (no
        // empty bands at its sides); the timeline gets the rest, within limits. Dragging the divider
        // above the timeline sets its height by hand; a double-click there goes back to fitting.
        val dens = LocalDensity.current
        val aspect = rootW / maxOf(1f, rootH)
        val panelW = if (wide && !panelHidden) 300.dp + 8.dp else 0.dp
        val viewerW = maxWidth - 16.dp - panelW
        val stack = maxHeight - 16.dp - topBarHeight - 16.dp
        val fitted = stack - viewerW / aspect
        // The viewer stays the biggest thing on screen: the timeline never takes more than about
        // half the height, and on short windows its minimum gives way too.
        val minTimeline = if (wide) minOf(250.dp, maxHeight * 0.4f) else maxHeight * 0.4f
        val maxTimeline = maxHeight * 0.5f
        val timelineHeight = if (!wide) (maxHeight * 0.6f)
            else (if (timelineOverride > 0f) timelineOverride.dp else fitted).coerceIn(minTimeline, maxTimeline)
        // On small windows the world fills the window behind the panels; cover all of it.
        if (!wide) FillCover(fillCover, rootW / rootH, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.onGloballyPositioned { topBarHeight = with(dens) { it.size.height.toDp() } }) { TopBar() }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).fillMaxHeight().onGloballyPositioned {
                        viewBounds = it.boundsInWindow()
                        if (wide) frameWorld(it.boundsInRoot(), rootW, rootH, backdrop) else EditorViewport.clear()
                    },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    // A fine frame around the picture, like a program monitor.
                    if (wide) ViewerFrame(rootW / rootH, Modifier.matchParentSize())
                    // Framing guides: help only, never recorded or exported (ADR 0031).
                    if (wide && guide != FramingGuide.OFF) FramingGuides(guide, rootW / rootH, Modifier.matchParentSize())
                    // A blend between clips: the outgoing picture mixed over the incoming clip.
                    if (wide) BlendOverlay(now, rootW / rootH, Modifier.matchParentSize())
                    // While clip pictures are made in the background, the viewer keeps its picture.
                    if (wide) FillCover(fillCover, rootW / rootH, Modifier.matchParentSize())
                    // The hint and the transport float over the picture itself, never wider than it.
                    if (wide) BoxWithConstraints(Modifier.matchParentSize()) {
                        val pictureAspect = rootW / maxOf(1f, rootH)
                        var pw = maxWidth
                        var ph = pw / pictureAspect
                        if (ph > maxHeight) {
                            ph = maxHeight
                            pw = ph * pictureAspect
                        }
                        Box(Modifier.align(Alignment.Center).size(pw, ph)) {
                            // How to move the camera here, shown for a few seconds after opening,
                            // and how fast it flies while it does.
                            var hintExpired by remember { mutableStateOf(false) }
                            LaunchedEffect(Unit) {
                                kotlinx.coroutines.delay(HINT_MS)
                                hintExpired = true
                            }
                            val hintAlpha by androidx.compose.animation.core.animateFloatAsState(if (flying || !hintExpired) 1f else 0f)
                            if (hintAlpha > 0f) {
                                Row(
                                    Modifier.align(Alignment.TopCenter).padding(top = 8.dp).widthIn(max = pw - 24.dp)
                                        .graphicsLayer { alpha = hintAlpha }
                                        .themedSurface(SurfaceKind.Panel).padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    GlyphIcon(Glyph.CAMERA, if (flying) OneConfigTheme.accent else OneConfigTheme.current.textColorSecondary, 12.dp)
                                    FitText(
                                        if (flying) t("reizo.editor.flying", "%.1f".format(EditorFly.speedFactor(Minecraft.getInstance())))
                                        else t("reizo.editor.fly_hint"),
                                        color = OneConfigTheme.current.textColorSecondary,
                                        style = OneConfigTheme.typography.caption,
                                    )
                                }
                            }
                            // Over the world, like a player's controls.
                            Box(
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).widthIn(max = pw - 24.dp)
                                    .themedSurface(SurfaceKind.Popup).padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Transport(maxOf(0L, toVideo(now)), videoDuration(), server.clock().isRunning || server.isHeld, server.userSpeed(), pill = true)
                            }
                        }
                    }
                }
                if (wide && !panelHidden) Inspector(now, ::edited)
            }
            Column(
                Modifier.fillMaxWidth().height(timelineHeight).themedSurface(SurfaceKind.Panel)
                    .then(if (wide) Modifier.pointerInput(Unit) {
                        // The panel's top edge is a divider: drag it to give the viewer or the
                        // timeline more room, double-click it to fit the viewer again.
                        var lastDown = 0L
                        awaitPointerEventScope {
                            while (true) {
                                val down = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                val c = down.changes.first()
                                if (down.type != PointerEventType.Press || c.position.y > 6.dp.toPx()) continue
                                c.consume()
                                val nowMs = System.currentTimeMillis()
                                if (nowMs - lastDown < 350) {
                                    timelineOverride = 0f
                                    lastDown = 0L
                                    continue
                                }
                                lastDown = nowMs
                                val startH = size.height / density
                                var startY = Float.NaN
                                while (true) {
                                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    val ch = e.changes.first()
                                    if (!ch.pressed) break
                                    // Window y of the pointer: the panel moves while it resizes.
                                    val y = Minecraft.getInstance().mouseHandler.ypos().toFloat() / density
                                    if (startY.isNaN()) startY = y
                                    timelineOverride = (startH - (y - startY)).coerceIn(minTimeline.value, maxTimeline.value)
                                    ch.consume()
                                }
                            }
                        }
                    } else Modifier)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (wide) {
                    // The divider's grip.
                    Box(Modifier.fillMaxWidth().padding(bottom = 0.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.width(36.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(OneConfigTheme.current.borderColor))
                    }
                }
                if (!wide) Transport(maxOf(0L, toVideo(now)), videoDuration(), server.clock().isRunning || server.isHeld, server.userSpeed())
                Toolbar(maxOf(0L, toVideo(now)), ::edited)
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TrackLabels(maxOf(0L, toVideo(now)), ::edited, Modifier.width(if (wide) 116.dp else 92.dp).fillMaxHeight())
                    Timeline(now, ::edited, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        if (showKeys) KeySheet(Modifier.align(Alignment.Center))
        playerMenu?.let { (player, at) -> PlayerMenuOverlay(player, at) { playerMenu = null; version++ } }
        }
    }

    /** Which framing guides the viewer shows (ADR 0031); kept while the game runs. */
    private var guide by mutableStateOf(lastGuide)

    /**
     * Framing guides over the world's picture: thirds, a centre cross and the safe areas, or the
     * part an aspect (9:16, 1:1, 2.39:1) keeps, with the rest dimmed.
     */
    @Composable
    private fun FramingGuides(g: FramingGuide, aspect: Float, modifier: Modifier) {
        Canvas(modifier) {
            var w = size.width
            var h = w / aspect
            if (h > size.height) {
                h = size.height
                w = h * aspect
            }
            val left = (size.width - w) / 2
            val top = (size.height - h) / 2
            val line = Color.White.copy(alpha = 0.45f)
            val thin = 1.dp.toPx()
            if (g == FramingGuide.THIRDS) {
                for (i in 1..2) {
                    drawLine(line, Offset(left + w * i / 3, top), Offset(left + w * i / 3, top + h), thin)
                    drawLine(line, Offset(left, top + h * i / 3), Offset(left + w, top + h * i / 3), thin)
                }
                val c = Offset(left + w / 2, top + h / 2)
                val arm = 8.dp.toPx()
                drawLine(line, c - Offset(arm, 0f), c + Offset(arm, 0f), thin)
                drawLine(line, c - Offset(0f, arm), c + Offset(0f, arm), thin)
                for (share in listOf(FramingGuide.ACTION_SAFE, FramingGuide.TITLE_SAFE)) {
                    val sw = (w * share).toFloat()
                    val sh = (h * share).toFloat()
                    drawRect(line.copy(alpha = 0.3f), Offset(left + (w - sw) / 2, top + (h - sh) / 2), Size(sw, sh), style = Stroke(thin))
                }
                return@Canvas
            }
            val c = g.crop(aspect.toDouble())
            val cx = left + (c[0] * w).toFloat()
            val cy = top + (c[1] * h).toFloat()
            val cw = (c[2] * w).toFloat()
            val ch = (c[3] * h).toFloat()
            val dim = Color.Black.copy(alpha = 0.55f)
            drawRect(dim, Offset(left, top), Size(w, cy - top))
            drawRect(dim, Offset(left, cy + ch), Size(w, top + h - cy - ch))
            drawRect(dim, Offset(left, cy), Size(cx - left, ch))
            drawRect(dim, Offset(cx + cw, cy), Size(left + w - cx - cw, ch))
            drawRect(line, Offset(cx, cy), Size(cw, ch), style = Stroke(thin))
            for (i in 1..2) {
                drawLine(line.copy(alpha = 0.25f), Offset(cx + cw * i / 3, cy), Offset(cx + cw * i / 3, cy + ch), thin)
                drawLine(line.copy(alpha = 0.25f), Offset(cx, cy + ch * i / 3), Offset(cx + cw, cy + ch * i / 3), thin)
            }
        }
    }

    /** A hairline frame and corner ticks around the world's picture inside the viewer box. */
    @Composable
    private fun ViewerFrame(aspect: Float, modifier: Modifier) {
        val border = OneConfigTheme.current.borderColor
        Canvas(modifier) {
            var w = size.width
            var h = w / aspect
            if (h > size.height) {
                h = size.height
                w = h * aspect
            }
            val left = (size.width - w) / 2
            val top = (size.height - h) / 2
            drawRect(Color.Black.copy(alpha = 0.35f), Offset(left - 1.dp.toPx(), top - 1.dp.toPx()), Size(w + 2.dp.toPx(), h + 2.dp.toPx()), style = Stroke(2.dp.toPx()))
            drawRect(border, Offset(left, top), Size(w, h), style = Stroke(1f))
            val tick = 10.dp.toPx()
            val c = Color.White.copy(alpha = 0.55f)
            for ((cx, cy, sx, sy) in listOf(
                listOf(left, top, 1f, 1f), listOf(left + w, top, -1f, 1f),
                listOf(left, top + h, 1f, -1f), listOf(left + w, top + h, -1f, -1f),
            )) {
                drawLine(c, Offset(cx, cy), Offset(cx + sx * tick, cy), 1.5f.dp.toPx())
                drawLine(c, Offset(cx, cy), Offset(cx, cy + sy * tick), 1.5f.dp.toPx())
            }
        }
    }

    /**
     * The editor's preview of a blend transition (ADR 0022): over the world, inside the framed
     * picture, the outgoing clip's last picture fades, wipes, slides or opens out while the blend
     * lasts. That picture is kept as playback reaches the cut; without it, the clip's filmstrip
     * picture stands in.
     */
    @Composable
    private fun BlendOverlay(now: Long, aspect: Float, modifier: Modifier) {
        val seq = ReplayEditor.sequence()
        if (seq.size() < 2 || io.github.thexykril.reizo.fabric.export.ExportSession.isExporting()) return
        val video = toVideo(now)
        var index = -1
        var progress = 0f
        for (i in 1 until seq.size()) {
            val tr = seq.transitionInto(i)
            val cut = seq.startOf(i)
            if (tr.kind().isBlend() && tr.durationMs() > 0 && video >= cut && video < cut + tr.durationMs()) {
                index = i
                progress = ((video - cut).toFloat() / tr.durationMs()).coerceIn(0f, 1f)
                break
            }
        }
        if (index < 0) return
        val kind = seq.transitionInto(index).kind()
        val image = Filmstrip.held(index) ?: Filmstrip.near(maxOf(0L, seq.clip(index - 1).outMs() - 1)) ?: return
        Canvas(modifier) {
            // The world's framed picture inside this box, as frameWorld places it.
            var w = size.width
            var h = w / aspect
            if (h > size.height) {
                h = size.height
                w = h * aspect
            }
            val left = (size.width - w) / 2
            val top = (size.height - h) / 2
            val p = progress * progress * (3 - 2 * progress)
            fun picture(dx: Float = 0f, alpha: Float = 1f) = drawImage(
                image,
                srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                srcSize = androidx.compose.ui.unit.IntSize(image.width, image.height),
                dstOffset = androidx.compose.ui.unit.IntOffset((left + dx).toInt(), top.toInt()),
                dstSize = androidx.compose.ui.unit.IntSize(w.toInt() + 1, h.toInt() + 1),
                alpha = alpha,
            )
            clipRect(left, top, left + w, top + h) {
                when (kind) {
                    io.github.thexykril.reizo.core.timeline.Transition.Kind.WIPE ->
                        clipRect(left, top, left + w * (1 - p), top + h) { picture() }
                    io.github.thexykril.reizo.core.timeline.Transition.Kind.SLIDE -> picture(dx = -w * p)
                    io.github.thexykril.reizo.core.timeline.Transition.Kind.CIRCLE -> {
                        val r = p * kotlin.math.hypot(w / 2, h / 2)
                        val cx = left + w / 2
                        val cy = top + h / 2
                        val outside = Path().apply {
                            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                            addRect(Rect(left, top, left + w, top + h))
                            addOval(Rect(cx - r, cy - r, cx + r, cy + r))
                        }
                        clipPath(outside) { picture() }
                    }
                    else -> picture(alpha = 1 - p)
                }
            }
        }
    }

    /** The picture the viewer showed when the background filmstrip fill began, with a note. */
    @Composable
    private fun FillCover(state: Int, aspect: Float, modifier: Modifier) {
        if (state < 0 || !io.github.thexykril.reizo.fabric.playback.FilmstripFill.active()) return
        val image = Filmstrip.cover()
        Box(modifier) {
            if (image != null) {
                Canvas(Modifier.matchParentSize()) {
                    io.github.thexykril.reizo.fabric.playback.FilmstripFill.coverDrawn()
                    var w = size.width
                    var h = w / aspect
                    if (h > size.height) {
                        h = size.height
                        w = h * aspect
                    }
                    drawImage(
                        image,
                        srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                        srcSize = androidx.compose.ui.unit.IntSize(image.width, image.height),
                        dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(w.toInt() + 1, h.toInt() + 1),
                    )
                }
            } else {
                // No picture to hold (it could not be read): keep the steps out of sight anyway.
                Canvas(Modifier.matchParentSize()) {
                    io.github.thexykril.reizo.fabric.playback.FilmstripFill.coverDrawn()
                    drawRect(Color.Black)
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp).themedSurface(SurfaceKind.Panel).padding(horizontal = 8.dp, vertical = 3.dp)) {
                Text(t("reizo.editor.making_pictures"), color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.caption, maxLines = 1)
            }
        }
    }

    /** Every editor shortcut on one sheet; any click or "?" closes it. */
    @Composable
    private fun KeySheet(modifier: Modifier) {
        val rows = listOf(
            EditorKeys.name(EditorKeys.play) to "reizo.keys.play",
            listOf(EditorKeys.shuttleBack, EditorKeys.shuttleStop, EditorKeys.shuttleForward).joinToString("  ") { EditorKeys.name(it) } to "reizo.keys.shuttle",
            ",  ." to "reizo.keys.frame",
            "←  →" to "reizo.keys.second",
            "Home  End" to "reizo.keys.ends",
            "↑  ↓" to "reizo.keys.keyframes",
            EditorKeys.name(EditorKeys.keyframe) to "reizo.keys.keyframe",
            EditorKeys.name(EditorKeys.split) to "reizo.keys.split",
            EditorKeys.name(EditorKeys.title) to "reizo.keys.title",
            EditorKeys.name(EditorKeys.delete) to "reizo.keys.delete",
            "Ctrl+Z  Ctrl+Y" to "reizo.keys.undo",
            "Ctrl+C  Ctrl+V" to "reizo.keys.copy",
            "Ctrl+D" to "reizo.keys.duplicate",
            EditorKeys.name(EditorKeys.regionIn) + "  " + EditorKeys.name(EditorKeys.regionOut) to "reizo.keys.inout",
            "Alt" to "reizo.keys.nosnap",
            "Right mouse" to "reizo.keys.fly",
            "?" to "reizo.keys.help",
            EditorKeys.name(EditorKeys.fit) to "reizo.keys.fit",
            EditorKeys.name(EditorKeys.preview) to "reizo.keys.preview",
        )
        val theme = OneConfigTheme.current
        Column(
            modifier.width(440.dp)
                .background(theme.pageBackground, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .themedSurface(SurfaceKind.Panel).padding(16.dp)
                .pointerInput(Unit) { detectTapGestures { showKeys = false } },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(t("reizo.keys.heading"), color = theme.textColor, style = OneConfigTheme.typography.body)
            Spacer(Modifier.height(4.dp))
            for ((key, label) in rows) {
                Row(Modifier.fillMaxWidth()) {
                    Text(key, color = theme.textColor, style = OneConfigTheme.typography.caption, modifier = Modifier.width(130.dp), maxLines = 1)
                    Text(t(label), color = theme.textColorSecondary, style = OneConfigTheme.typography.caption, maxLines = 1)
                }
            }
        }
    }

    @Composable
    private fun TopBar() {
        val theme = OneConfigTheme.current
        val accent = OneConfigTheme.accent
        Row(
            Modifier.fillMaxWidth().themedSurface(SurfaceKind.Panel).padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // The mod's icon and the project, like an app's title bar.
            val icon = ReizoIcon.image
            if (icon != null) {
                Canvas(Modifier.size(24.dp)) {
                    drawImage(
                        icon,
                        srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                        srcSize = androidx.compose.ui.unit.IntSize(icon.width, icon.height),
                        dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                    )
                }
            } else {
                Box(
                    Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.65f)))),
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(Glyph.LOGO, Color.White, 14.dp) }
            }
            Text("Reizo", style = OneConfigTheme.typography.titleSmall)
            Text("/", color = theme.textColorSecondary.copy(alpha = 0.5f), style = OneConfigTheme.typography.small)
            FitText(
                ReplayPlayback.metadata()?.name ?: "",
                Modifier.weight(1f),
                color = theme.textColorSecondary,
                style = OneConfigTheme.typography.smallMedium,
            )
            ToolButton(Glyph.UNDO, t("reizo.timeline.undo_short") + "  (Ctrl+Z)", { ReplayEditor.undo(); version++ }, enabled = ReplayEditor.canUndo())
            ToolButton(Glyph.REDO, t("reizo.timeline.redo_short") + "  (Ctrl+Y)", { ReplayEditor.redo(); version++ }, enabled = ReplayEditor.canRedo())
            ToolButton(Glyph.KEYBOARD, t("reizo.keys.button") + "  (?)", { showKeys = !showKeys }, selected = showKeys)
            ToolButton(Glyph.PANEL, if (panelHidden) t("reizo.editor.panel_show") else t("reizo.editor.panel_hide"), { panelHidden = !panelHidden }, selected = !panelHidden)
            ToolDivider()
            TextButton(
                t("reizo.export.title"),
                { Minecraft.getInstance().setScreen(ExportOptions.create(this@ComposeTimelineScreen)) },
                style = ControlStyle.Primary,
                leading = { GlyphIcon(Glyph.EXPORT, theme.accentTextColor, 14.dp) },
            )
            ToolButton(Glyph.CLOSE, t("gui.done"), { dismiss() })
        }
    }

    private enum class Tab { PROPERTIES, MEDIA, EXPORT }

    private var tab by mutableStateOf(Tab.PROPERTIES)

    /** Opens every Properties group, the folded-by-default ones too; for tests. */
    fun openEveryGroup() {
        tab = Tab.PROPERTIES
        folded.clear()
        folded["settings"] = false
        for (s in KeyframedSettings.all()) folded["settings:" + s.group()] = false
        for (k in MORE_FOLDS) folded[k] = false
    }

    /** Groups the user folded away (true) or opened (false), by name. */
    private val folded = mutableStateMapOf<String, Boolean>()

    /**
     * The right panel. Built like the inspectors of design and video tools: tabs, then a card for
     * what is selected, then one card per property group. Every row is a label column, a control
     * and a keyframe column, so the panel reads as straight columns; many-way choices are lists,
     * explanations are hover tips, and settings few edits need wait behind "More".
     */
    @Composable
    private fun Inspector(now: Long, edited: () -> Unit) {
        version.let { } // redraw after every edit, not only when the playhead moves
        Column(
            Modifier.width(300.dp).fillMaxHeight().themedSurface(SurfaceKind.Panel).padding(start = 10.dp, end = 10.dp, top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SegmentedChips(
                Tab.values().toList(),
                tab,
                { tab = it },
                Modifier.fillMaxWidth(),
                {
                    when (it) {
                        Tab.PROPERTIES -> t("reizo.timeline.properties")
                        Tab.MEDIA -> t("reizo.timeline.media")
                        Tab.EXPORT -> t("reizo.timeline.export_tab")
                    }
                },
            )
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when (tab) {
                    Tab.PROPERTIES -> {
                        SelectedGroup(now)
                        CameraGroup(now, edited)
                        SpeedGroup(now)
                        LookGroup()
                        WorldGroup()
                        EntitiesGroup()
                        SettingsGroup()
                    }
                    Tab.MEDIA -> MediaTab(maxOf(0L, toVideo(now)))
                    Tab.EXPORT -> ExportTab()
                }
            }
        }
    }

    /** Opens a folded group or folds an open one. */
    fun toggleFold(name: String) {
        folded[name] = isOpen(name)
    }

    /** Whether a group is folded; for tests. */
    fun isFolded(name: String): Boolean = !isOpen(name)

    /** Whether a group or "More" fold is open: groups start open, "More" folds start shut. */
    private fun isOpen(name: String): Boolean = folded[name]?.not() ?: (name !in MORE_FOLDS && name != "settings" && !name.startsWith("settings:"))

    /** A property group: a card whose header folds it and holds its keyframe diamond. */
    @Composable
    private fun Group(
        name: String,
        title: String,
        glyph: Glyph?,
        keyed: Boolean? = null,
        onKey: () -> Unit = {},
        help: String? = null,
        subtitle: String? = null,
        content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
    ) {
        InspectorSection(
            title = title,
            glyph = glyph,
            open = isOpen(name),
            onToggle = { toggleFold(name) },
            help = help,
            subtitle = subtitle,
            actions = if (keyed == null) null else ({ KeyDiamond(keyed, onKey) }),
            content = content,
        )
    }

    /** A "More" fold inside a group, remembered by [name]. */
    @Composable
    private fun More(name: String, label: String = t("reizo.panel.more"), content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
        MoreFold(label, isOpen(name), { toggleFold(name) }, content)
    }

    /** A keyframe button drawn as a diamond: outlined when no keyframe is at the playhead. */
    @Composable
    private fun KeyDiamond(keyed: Boolean, onClick: () -> Unit) {
        val accent = OneConfigTheme.accent
        val dim = OneConfigTheme.current.textColorSecondary
        // The handler lives on across compositions: call the newest click action, not the first.
        val click by androidx.compose.runtime.rememberUpdatedState(onClick)
        org.polyfrost.oneconfig.api.ui.v1.components.TooltipBox(if (keyed) t("reizo.panel.key_remove") else t("reizo.panel.key_add")) {
            Canvas(Modifier.size(22.dp).pointerInput(Unit) { detectTapGestures { click() } }) {
                val c = Offset(size.width / 2, size.height / 2)
                val r = 5.5f.dp.toPx()
                if (keyed) {
                    diamond(c, r, accent)
                } else {
                    val p = Path().apply {
                        moveTo(c.x, c.y - r)
                        lineTo(c.x + r, c.y)
                        lineTo(c.x, c.y + r)
                        lineTo(c.x - r, c.y)
                        close()
                    }
                    drawPath(p, dim, style = Stroke(1.4f.dp.toPx()))
                }
            }
        }
    }

    @Composable
    private fun CameraGroup(now: Long, edited: () -> Unit) {
        version.let { } // edits are not Compose state
        val key = ReplayEditor.nearest(now, 50)
        val count = ReplayEditor.path().keyframes().size
        Group(
            "camera",
            t("reizo.timeline.camera"),
            Glyph.CAMERA,
            keyed = key != null,
            onKey = {
                if (key != null) ReplayEditor.removeNearestKeyframe() else ReplayEditor.addKeyframe(Minecraft.getInstance())
                edited()
            },
            subtitle = if (key != null) t("reizo.panel.at_keyframe") else t("reizo.panel.keyframe_count", count),
        ) {
            val cam = key ?: ReplayEditor.cameraNow()
            if (key != null) {
                KeyValues(key)
            } else if (cam != null) {
                CameraValues(cam.x(), cam.y(), cam.z(), cam.yaw(), cam.pitch(), cam.roll(), cam.fov())
            } else {
                // No keyframe here: show where the camera is now.
                val mc = Minecraft.getInstance()
                val e = mc.cameraEntity
                if (e != null) {
                    val roll = ReplayEditor.rollNow().let { if (it.isNaN()) 0f else it }
                    val fov = ReplayEditor.fovNow().let { if (it.isNaN()) mc.options.fov().get().toFloat() else it }
                    CameraValues(e.x, e.y, e.z, e.yRot, e.xRot, roll, fov)
                }
            }
            val motionKey = selection.singleOrNull()?.let { s -> ReplayEditor.path().keyframes().firstOrNull { it.timeMs() == s } } ?: key
            if (motionKey != null) {
                SubHeading(t("reizo.panel.from_keyframe"))
                AimControls(motionKey)
                if (ReplayEditor.path().size() > 1) MotionControls(motionKey)
            }
            if (ReplayEditor.path().size() > 1) {
                // The whole path's timing: keyframe by keyframe, or one even speed (ADR 0028).
                ChoiceRow(
                    t("reizo.panel.path_timing"),
                    io.github.thexykril.reizo.core.camera.CameraPath.Easing.entries.toList(),
                    ReplayEditor.path().easing(),
                    { t("reizo.path.timing." + it.name.lowercase()) },
                ) { ReplayEditor.setPathTiming(it); version++ }
            }
            // Ready-made moves round the player on screen (or the recorded player).
            val subject = moveSubject()
            if (subject != null) {
                ActionRow(
                    t("reizo.panel.add_move"),
                    io.github.thexykril.reizo.core.camera.CameraMoves.Move.entries.toList(),
                    { t("reizo.move." + it.name.lowercase()) },
                    t("reizo.panel.around", subject.name.string.ifBlank { "-" }),
                ) { m -> PlayerActions.addMove(Minecraft.getInstance(), subject, m); version++ }
            }
        }
    }

    /**
     * A row whose list runs an action instead of holding a value, such as "add a camera move":
     * it shows [prompt] until something is picked.
     */
    @Composable
    private fun <T : Any> ActionRow(label: String, options: List<T>, name: (T) -> String, prompt: String, run: (T) -> Unit) {
        PropRow(label) {
            Select<T?>(
                selected = null,
                options = options,
                onSelect = { if (it != null) run(it) },
                modifier = Modifier.weight(1f),
                label = { if (it == null) prompt else name(it) },
                placeholder = prompt,
                size = ControlSize.Compact,
            )
        }
    }

    /** When a speed slider last moved, so that one drag is one undo step. */
    private var lastSpeedEdit = 0L

    /**
     * Speed keyframes (ADR 0043): one curve over the replay, shared by every clip, ramping in a
     * straight line between keyframes. Edits the selected keyframe, else the one at the playhead;
     * a preset or the slider with neither adds one at the playhead.
     */
    @Composable
    private fun SpeedGroup(now: Long) {
        version.let { } // edits are not Compose state
        val curve = ReplayEditor.speed()
        val key = curve.points().firstOrNull { it.replayMs() == selectedSpeed }
            ?: curve.points().firstOrNull { kotlin.math.abs(it.replayMs() - now) <= 50 }
        val at = key?.replayMs() ?: now
        val here = key?.speed() ?: curve.speedAt(now.toDouble())
        // The diamond adds a keyframe at the playhead, or removes the one being edited.
        Group(
            "speed",
            t("reizo.speed.title"),
            Glyph.CLOCK,
            keyed = key != null,
            onKey = {
                if (key != null) {
                    ReplayEditor.setSpeed(curve.without(key.replayMs()), true)
                    if (selectedSpeed == key.replayMs()) selectedSpeed = -1L
                } else {
                    ReplayEditor.setSpeed(curve.with(io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(now, curve.speedAt(now.toDouble()))), true)
                    selectedSpeed = now
                }
                version++
            },
            help = t("reizo.speed.help"),
            subtitle = speedText(curve.speedAt(now.toDouble())),
        ) {
            fun put(v: Double, record: Boolean) {
                ReplayEditor.setSpeed(curve.with(io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(at, v)), record)
                selectedSpeed = at
                version++
            }
            Hint(
                if (key != null) t("reizo.speed.key_at", ReplayHud.time(maxOf(0L, toVideo(at))))
                else t("reizo.speed.no_key")
            )
            // Slow motion below 1x, time-lapse above.
            val chosen = if (key != null) SPEED_PRESETS.firstOrNull { kotlin.math.abs(here - it) < 1e-6 } else null
            PropRow(t("reizo.panel.speed_mode")) {
                Select<Double?>(
                    selected = chosen,
                    options = SPEED_PRESETS,
                    onSelect = { v -> if (v != null) put(v, true) },
                    modifier = Modifier.weight(1f),
                    label = { v -> if (v == null) t("reizo.panel.speed_custom") else speedPresetName(v) },
                    size = ControlSize.Compact,
                )
            }
            // On a doubling scale, so slow and fast get the same room.
            SliderRow(t("reizo.speed.speed"), log2(here).toFloat(), -4.3f, 4.9f, speedText(here)) {
                val now2 = System.currentTimeMillis()
                val record = now2 - lastSpeedEdit > 600
                lastSpeedEdit = now2
                put(Math.pow(2.0, it.toDouble()), record)
            }
            PropRow(t("reizo.speed.ramp")) {
                TextButton(t("reizo.speed.slowmo_hit"), {
                    // Ease into a fifth of the speed just before the playhead and back out after it.
                    val base = curve.speedAt(now.toDouble())
                    var c = curve
                    for ((dt, v) in listOf(-1200L to base, -250L to 0.2, 900L to 0.2, 1700L to base)) {
                        c = c.with(io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(maxOf(0L, now + dt), v))
                    }
                    ReplayEditor.setSpeed(c, true)
                    version++
                }, Modifier.weight(1f), style = ControlStyle.Secondary, size = ControlSize.Compact)
            }
            // What game sounds do while the speed is not normal (ADR 0042); the same for every clip.
            val soundMode = ReplayEditor.speedSound()
            PropRow(t("reizo.speed.sound")) {
                Select(
                    selected = soundMode,
                    options = io.github.thexykril.reizo.core.timeline.SpeedSound.values().toList(),
                    onSelect = { m -> ReplayEditor.setSpeedSound(m); version++ },
                    modifier = Modifier.weight(1f),
                    label = { m -> t("reizo.speed.sound." + m.name.lowercase()) },
                    size = ControlSize.Compact,
                )
            }
            Hint(t("reizo.speed.sound_help." + soundMode.name.lowercase()))
            if (curve.points().isNotEmpty()) {
                TextButton(t("reizo.speed.clear"), {
                    ReplayEditor.setSpeed(io.github.thexykril.reizo.core.timeline.SpeedCurve.NORMAL, true)
                    selectedSpeed = -1L
                    version++
                }, Modifier.fillMaxWidth(), style = ControlStyle.Ghost, size = ControlSize.Compact)
            }
        }
    }

    private fun log2(v: Double): Double = Math.log(v) / Math.log(2.0)

    private fun speedText(v: Double): String =
        if (v >= 10) "%.0f×".format(v) else if (v >= 1) "%.1f×".format(v).replace(".0×", "×") else "%.2f×".format(v)

    /** A speed preset as a list entry: "0.25× slow motion", "1× normal", "4× time-lapse". */
    private fun speedPresetName(v: Double): String = when {
        v < 1.0 -> t("reizo.panel.speed_slow", speedText(v))
        v > 1.0 -> t("reizo.panel.speed_fast", speedText(v))
        else -> t("reizo.panel.speed_normal")
    }

    /** The look (effects) at the playhead; moving a slider keys it here. */
    @Composable
    private fun LookGroup() {
        version.let { } // edits are not Compose state
        Group(
            "look",
            t("reizo.timeline.effects"),
            Glyph.LOOK,
            keyed = EffectEdits.atKeyframe(),
            onKey = {
                if (!EffectEdits.removeHere()) EffectEdits.edit { it }
                version++
            },
            help = t("reizo.panel.look_help"),
        ) {
            val g = ReplayEditor.gradeNow()
            SubHeading(t("reizo.section.color"))
            LookSlider("reizo.look.exposure", g.exposure(), -3f, 3f) { v -> EffectEdits.edit { it.withExposure(v) } }
            LookSlider("reizo.look.contrast", g.contrast(), 0f, 2f) { v -> EffectEdits.edit { it.withContrast(v) } }
            LookSlider("reizo.look.saturation", g.saturation(), 0f, 2f) { v -> EffectEdits.edit { it.withSaturation(v) } }
            LookSlider("reizo.look.temperature", g.temperature(), -1f, 1f) { v -> EffectEdits.edit { it.withTemperature(v) } }
            SubHeading(t("reizo.section.lens"))
            LookSlider("reizo.look.vignette", g.vignette(), 0f, 1f) { v -> EffectEdits.edit { it.withVignette(v) } }
            LookSlider("reizo.look.bloom", g.bloom(), 0f, 1f) { v -> EffectEdits.edit { it.withBloom(v) } }
            LookSlider("reizo.panel.blur", g.dof(), 0f, 1f) { v -> EffectEdits.edit { it.withDof(v) } }
            LookSlider("reizo.look.focus_short", g.focus(), 0f, 64f, auto = true) { v -> EffectEdits.edit { it.withFocus(v) } }
            val lb = g.letterbox()
            PropRow(t("reizo.look.letterbox")) {
                TextButton(
                    if (lb <= 0) t("options.off") else String.format(java.util.Locale.ROOT, "%.2f:1", lb),
                    { EffectEdits.cycleLetterbox(); version++ },
                    Modifier.weight(1f),
                    style = ControlStyle.Secondary,
                    size = ControlSize.Compact,
                )
            }
            More("look:more") {
                LookSlider("reizo.panel.distortion", g.distortion(), -1f, 1f) { v -> EffectEdits.edit { it.withDistortion(v) } }
                LookSlider("reizo.panel.aberration", g.aberration(), 0f, 1f) { v -> EffectEdits.edit { it.withAberration(v) } }
            }
        }
    }

    /** Time of day and weather at the playhead, keyframed like the look. */
    @Composable
    private fun WorldGroup() {
        version.let { } // edits are not Compose state
        val world = WORLD_IDS.mapNotNull { KeyframedSettings.find(it) }
        if (world.isEmpty()) return
        Group(
            "world",
            t("reizo.section.time_weather"),
            Glyph.WORLD,
            keyed = world.any { SettingEdits.atKeyframe(it) },
            onKey = {
                // The diamond keys every world value here, or removes their keys.
                val keyed = world.filter { SettingEdits.atKeyframe(it) }
                if (keyed.isNotEmpty()) keyed.forEach { SettingEdits.removeHere(it) }
                else world.forEach { SettingEdits.edit(it, SettingEdits.shownValue(it), false) }
                SettingEdits.breakUndoGroup()
                version++
            },
        ) {
            for (setting in world) SettingSlider(setting)
        }
    }

    /** Entities hidden in the replay: hide the one in view, and how many are hidden. */
    @Composable
    private fun EntitiesGroup() {
        version.let { } // edits are not Compose state
        val hidden = ReplayEntityHider.hiddenCount()
        Group(
            "entities",
            t("reizo.section.entities"),
            Glyph.EYE_OFF,
            subtitle = if (hidden > 0) t("reizo.panel.hidden", hidden) else null,
        ) {
            TextButton(
                t("reizo.inspector.hide_looked"),
                { RecorderKeys.hideLookedAt(Minecraft.getInstance()); version++ },
                Modifier.fillMaxWidth().padding(end = InspectorMetrics.TRAILING + 6.dp),
                style = ControlStyle.Secondary,
                size = ControlSize.Compact,
                fillWidth = true,
                leading = { GlyphIcon(Glyph.EYE_OFF, OneConfigTheme.current.textColor, 13.dp) },
            )
        }
    }

    /** Every keyframeable game and mod setting, by owner, folded until opened. */
    @Composable
    private fun SettingsGroup() {
        version.let { } // edits are not Compose state
        val all = KeyframedSettings.all().filter { it.id() !in WORLD_IDS && !it.id().startsWith(ReplayEntityHider.PREFIX) }
        if (all.isEmpty()) return
        Group(
            "settings",
            t("reizo.track.settings"),
            Glyph.SETTINGS,
            keyed = all.any { SettingEdits.atKeyframe(it) },
            onKey = {
                all.filter { SettingEdits.atKeyframe(it) }.forEach { SettingEdits.removeHere(it) }
                version++
            },
            subtitle = t("reizo.panel.settings_count", all.size),
        ) {
            // Each owner (Minecraft, and every mod) folds on its own and starts folded, so only the
            // sliders someone opened are drawn: all of them at once cost a lot of frame rate.
            for ((owner, settings) in all.groupBy { it.group() }) {
                val key = "settings:$owner"
                val keyedHere = settings.any { SettingEdits.atKeyframe(it) }
                MoreFold(if (keyedHere) "$owner  ◆" else owner, isOpen(key), { toggleFold(key) }) {
                    for (setting in settings) SettingSlider(setting)
                }
            }
        }
    }

    /** One setting: a slider (or a switch for on/off), its value, and its keyframe diamond. */
    @Composable
    private fun SettingSlider(s: KeyframedSetting) {
        val value = SettingEdits.shownValue(s)
        val diamond: @Composable () -> Unit = {
            KeyDiamond(SettingEdits.atKeyframe(s)) {
                if (!SettingEdits.removeHere(s)) SettingEdits.edit(s, SettingEdits.shownValue(s), false)
                SettingEdits.breakUndoGroup()
                version++
            }
        }
        if (s.kind() == io.github.thexykril.reizo.core.effects.PropertyTracks.Kind.TOGGLE) {
            PropRow(t(s.label()), diamond) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    org.polyfrost.oneconfig.api.ui.v1.components.Switch(value >= 0.5, { on -> SettingEdits.edit(s, if (on) 1.0 else 0.0, false); version++ })
                }
            }
        } else {
            SliderRow(t(s.label()), value.toFloat(), s.min().toFloat(), s.max().toFloat(), s.format(value), diamond) {
                SettingEdits.edit(s, it.toDouble(), true)
                version++
            }
        }
    }

    @Composable
    private fun LookSlider(key: String, value: Float, min: Float, max: Float, auto: Boolean = false, set: (Float) -> Unit) {
        SliderRow(t(key), value, min, max, if (auto && value == Grade.AUTO_FOCUS) t("reizo.look.auto") else "%.2f".format(value)) {
            set(it)
            version++
        }
    }

    /** The selected music item (index), or -1. */
    private var selectedMusic by mutableIntStateOf(-1)

    /** When a music setting last changed, so that one slider drag is one undo step. */
    private var lastMusicEdit = 0L

    /** How long an item plays in the video; 0 while its file is read. */
    private fun playedMs(item: MusicItem): Long = MusicFiles.info(item.path())?.let { item.playedMs(it.lengthMs()) } ?: 0L

    /** Asks for a sound file and adds it at the playhead. */
    private fun importMusic(videoNow: Long) {
        MusicFiles.pick(t("reizo.timeline.import_music"), { path -> addMusic(path, videoNow) }) {
            // No file dialog on this system: the music folder is the way in.
            tab = Tab.MEDIA
            RecorderClient.toast("reizo.timeline.no_file_dialog", null)
            MusicFiles.openFolder()
        }
    }

    /** Adds a sound file at a video time and selects it. */
    fun addMusic(path: String, videoMs: Long) {
        ReplayEditor.setMusic(ReplayEditor.music() + MusicItem.of(path, videoMs), true)
        MusicFiles.info(path)
        selectedMusic = ReplayEditor.music().size - 1
        tab = Tab.MEDIA
        version++
    }

    private fun editMusic(i: Int, change: (MusicItem) -> MusicItem) {
        val items = ReplayEditor.music()
        if (i !in items.indices) return
        val now = System.currentTimeMillis()
        if (now - lastMusicEdit > 700) ReplayEditor.recordUndo()
        lastMusicEdit = now
        ReplayEditor.setMusic(items.toMutableList().also { it[i] = change(it[i]) }, false)
        ReplayEditor.changed()
        version++
    }

    /** The Media tab: the music library, then each item on the timeline as a card. */
    @Composable
    private fun MediaTab(videoNow: Long) {
        TextButton(
            t("reizo.timeline.import_music"),
            { importMusic(videoNow) },
            Modifier.fillMaxWidth(),
            style = ControlStyle.Primary,
            fillWidth = true,
            leading = { GlyphIcon(Glyph.MUSIC, OneConfigTheme.current.accentTextColor, 13.dp) },
        )
        // The music folder: files put there are one click away.
        val library = remember(version) { MusicFiles.library() }
        InspectorSection(
            title = t("reizo.timeline.music_folder"),
            glyph = Glyph.FOLDER,
            open = isOpen("media:library"),
            onToggle = { toggleFold("media:library") },
            subtitle = if (library.isEmpty()) null else library.size.toString(),
            actions = { ToolButton(Glyph.FOLDER, t("reizo.timeline.open_folder"), { MusicFiles.openFolder() }, size = ControlSize.Compact) },
        ) {
            if (library.isEmpty()) Hint(t("reizo.timeline.music_folder_empty"))
            for (file in library) {
                TextButton(
                    file.fileName.toString(),
                    { addMusic(file.toString(), videoNow) },
                    Modifier.fillMaxWidth().padding(end = 6.dp),
                    style = ControlStyle.Ghost,
                    size = ControlSize.Compact,
                    fillWidth = true,
                    leading = { GlyphIcon(Glyph.PLUS, OneConfigTheme.accent, 12.dp) },
                )
            }
        }
        val items = ReplayEditor.music()
        if (items.isEmpty()) {
            Hint(t("reizo.timeline.music_hint"))
            return
        }
        for ((i, item) in items.withIndex()) {
            val info = MusicFiles.info(item.path())
            val name = java.nio.file.Path.of(item.path()).fileName.toString()
            InspectorSection(
                title = name,
                glyph = Glyph.MUSIC,
                open = i == selectedMusic,
                onToggle = { if (i == selectedMusic) selectedMusic = -1 else { selectedMusic = i; ReplayEditor.seekVideo(item.startMs()) } },
                actions = {
                    ToolButton(Glyph.TRASH, t("reizo.menu_bar.delete"), {
                        ReplayEditor.setMusic(items.filterIndexed { j, _ -> j != i }, true)
                        selectedMusic = -1
                        version++
                    }, size = ControlSize.Compact)
                },
            ) {
                ValueRow(
                    t("reizo.panel.music_at"),
                    when {
                        info == null -> t("reizo.timeline.music_reading")
                        info.lengthMs() <= 0 -> t("reizo.timeline.music_unreadable")
                        else -> ReplayHud.time(item.startMs()) + " · " + ReplayHud.time(item.playedMs(info.lengthMs()))
                    },
                )
                // The beat found in the file, and cutting the clips to it (ADR 0033).
                if (info != null && info.lengthMs() > 0) {
                    PropRow(t("reizo.panel.tempo")) {
                        Text(
                            if (info.beats().isEmpty) t("reizo.beat.none") else t("reizo.beat.tempo", "%.0f".format(info.beats().bpm())),
                            Modifier.weight(1f),
                            style = OneConfigTheme.typography.small,
                            maxLines = 1,
                        )
                        if (!info.beats().isEmpty && ReplayEditor.sequence().size() > 1) {
                            TextButton(t("reizo.beat.cut_to_beat"), { ReplayEditor.cutToBeat(); version++ }, style = ControlStyle.Secondary, size = ControlSize.Compact)
                        }
                    }
                }
                SliderRow(t("reizo.timeline.volume"), item.volume(), 0f, 2f, "%.0f%%".format(item.volume() * 100)) { v ->
                    editMusic(i) { it.withVolume(v) }
                }
                SliderRow(t("reizo.timeline.fade_in"), item.fadeInMs() / 1000f, 0f, 10f, "%.1fs".format(item.fadeInMs() / 1000f)) { v ->
                    editMusic(i) { it.withFades((v * 1000).toLong(), it.fadeOutMs()) }
                }
                SliderRow(t("reizo.timeline.fade_out"), item.fadeOutMs() / 1000f, 0f, 10f, "%.1fs".format(item.fadeOutMs() / 1000f)) { v ->
                    editMusic(i) { it.withFades(it.fadeInMs(), (v * 1000).toLong()) }
                }
            }
        }
    }

    /** The centre of a music item in window pixels, or null; for tests. */
    fun musicPoint(index: Int): DoubleArray? {
        val b = timelineBounds
        val items = ReplayEditor.music()
        if (b.width <= 0f || index !in items.indices) return null
        val band = bands(b.height, lastDensity)[Lane.MUSIC] ?: return null
        val a = b.left + px(items[index].startMs(), b.width)
        val e = b.left + px(items[index].startMs() + playedMs(items[index]), b.width)
        return doubleArrayOf((a + minOf(e - a, 40f * lastDensity) / 2).toDouble(), (b.top + band.mid).toDouble())
    }

    /** The selected music item; for tests. */
    fun selectedMusic(): Int = selectedMusic

    @Composable
    private fun ExportTab() {
        Hint(t("reizo.timeline.export_hint"))
        TextButton(
            t("reizo.export.title"),
            { Minecraft.getInstance().setScreen(ExportOptions.create(this@ComposeTimelineScreen)) },
            Modifier.fillMaxWidth(),
            style = ControlStyle.Primary,
            fillWidth = true,
            leading = { GlyphIcon(Glyph.EXPORT, OneConfigTheme.current.accentTextColor, 13.dp) },
        )
    }

    private var lastKeyEdit = 0L

    /** A keyframe's pose as fields that can be typed in or dragged, one row per kind of value. */
    @Composable
    private fun KeyValues(k: CameraKeyframe) {
        fun put(change: (CameraKeyframe) -> CameraKeyframe) {
            val now = System.currentTimeMillis()
            ReplayEditor.updateKeyframe(change(k), now - lastKeyEdit > 700)
            lastKeyEdit = now
            version++
        }
        VectorRow(t("reizo.panel.position")) {
            AxisField("X", k.x().toFloat(), -3.0e7f..3.0e7f) { v -> put { it.withPose(v.toDouble(), it.y(), it.z(), it.yaw(), it.pitch(), it.roll(), it.fov()) } }
            AxisField("Y", k.y().toFloat(), -2048f..4096f) { v -> put { it.withPose(it.x(), v.toDouble(), it.z(), it.yaw(), it.pitch(), it.roll(), it.fov()) } }
            AxisField("Z", k.z().toFloat(), -3.0e7f..3.0e7f) { v -> put { it.withPose(it.x(), it.y(), v.toDouble(), it.yaw(), it.pitch(), it.roll(), it.fov()) } }
        }
        VectorRow(t("reizo.panel.rotation")) {
            AxisField("Y", k.yaw(), -180f..180f, t("reizo.timeline.yaw")) { v -> put { it.withPose(it.x(), it.y(), it.z(), v, it.pitch(), it.roll(), it.fov()) } }
            AxisField("P", k.pitch(), -90f..90f, t("reizo.timeline.pitch")) { v -> put { it.withPose(it.x(), it.y(), it.z(), it.yaw(), v, it.roll(), it.fov()) } }
            AxisField("R", k.roll(), -180f..180f, t("reizo.timeline.roll")) { v -> put { it.withPose(it.x(), it.y(), it.z(), it.yaw(), it.pitch(), v, it.fov()) } }
        }
        VectorRow(t("reizo.panel.zoom")) {
            AxisField("FOV", k.fov(), 5f..170f) { v -> put { it.withPose(it.x(), it.y(), it.z(), it.yaw(), it.pitch(), it.roll(), v) } }
            // The same zoom as a full-frame focal length (ADR 0031).
            AxisField("mm", Lens.mmOf(k.fov().toDouble()).toFloat(), 1f..300f) { v ->
                put { it.withPose(it.x(), it.y(), it.z(), it.yaw(), it.pitch(), it.roll(), Lens.fovOf(v.toDouble()).toFloat().coerceIn(5f, 170f)) }
            }
        }
        val nearestMm = Lens.PRESETS.minBy { kotlin.math.abs(Lens.mmOf(k.fov().toDouble()) - it) }
        ChoiceRow(t("reizo.panel.lens"), Lens.PRESETS.toList(), nearestMm, { t("reizo.panel.lens_mm", it) }) { mm ->
            put { it.withPose(it.x(), it.y(), it.z(), it.yaw(), it.pitch(), it.roll(), Lens.fovOf(mm.toDouble()).toFloat()) }
        }
    }

    /** One number of a group (an axis): a short tag inside the field, the value, typed or scrubbed. */
    @Composable
    private fun androidx.compose.foundation.layout.RowScope.AxisField(
        tag: String,
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        tip: String? = null,
        set: (Float) -> Unit,
    ) {
        val field: @Composable () -> Unit = {
            NumberField(
                value,
                { set(it.coerceIn(range)) },
                Modifier.fillMaxWidth().onFocusChanged { typing = it.hasFocus },
                range,
                size = ControlSize.Compact,
                leading = { Text(tag, color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.caption, maxLines = 1) },
            )
        }
        Box(Modifier.weight(1f)) {
            if (tip != null) org.polyfrost.oneconfig.api.ui.v1.components.TooltipBox(tip) { field() } else field()
        }
    }

    @Composable
    private fun CameraValues(x: Double, y: Double, z: Double, yaw: Float, pitch: Float, roll: Float, fov: Float) {
        ValueRow(t("reizo.panel.position"), "%.1f  %.1f  %.1f".format(x, y, z))
        ValueRow(t("reizo.panel.rotation"), "%.0f°  %.0f°  %.0f°".format(yaw, pitch, roll))
        ValueRow(t("reizo.panel.zoom"), "%.0f° · %.0f mm".format(fov, Lens.mmOf(fov.toDouble())))
        Hint(t("reizo.panel.key_to_edit"))
    }

    @Composable
    private fun Transport(now: Long, duration: Long, running: Boolean, speed: Double, pill: Boolean = false) {
        val theme = OneConfigTheme.current
        // Scrolls sideways when the window is too narrow, instead of squeezing the buttons.
        val scroll = rememberScrollState()
        if (pill) transportOverflowPx = scroll.maxValue
        Row(
            Modifier.horizontalScroll(scroll),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ToolButton(Glyph.PREV, t("reizo.transport.prev_marker") + "  (Shift+,)", { ReplayPlayback.seekToMarker(-1) })
            ToolButton(Glyph.STEP_BACK, t("reizo.transport.back") + "  (\u2190)", { ReplayPlayback.seekBy(-1000) })
            ToolButton(
                if (running) Glyph.PAUSE else Glyph.PLAY,
                hint(if (running) t("reizo.transport.pause") else t("reizo.transport.play"), EditorKeys.play),
                { ReplayPlayback.togglePause() },
                style = IconButtonStyle.Filled,
                size = ControlSize.Large,
            )
            ToolButton(Glyph.STEP_FORWARD, t("reizo.transport.forward") + "  (\u2192)", { ReplayPlayback.seekBy(1000) })
            ToolButton(Glyph.NEXT, t("reizo.transport.next_marker") + "  (Shift+.)", { ReplayPlayback.seekToMarker(1) })
            Spacer(Modifier.width(8.dp))
            // The timecode, steady-width digits like a video editor's.
            Text(ReplayHud.time(now), style = OneConfigTheme.typography.mono.copy(fontSize = OneConfigTheme.typography.titleSmall.fontSize))
            Text(" / " + ReplayHud.time(duration), color = theme.textColorSecondary, style = OneConfigTheme.typography.mono)
            Spacer(Modifier.width(8.dp))
            ToolDivider()
            ToolButton(Glyph.ZOOM_OUT, t("reizo.transport.slower"), { ReplayPlayback.stepSpeed(-1) }, size = ControlSize.Compact)
            Badge(ReplayHud.speed(speed) + "\u00d7", glyph = Glyph.CLOCK)
            ToolButton(Glyph.ZOOM_IN, t("reizo.transport.faster"), { ReplayPlayback.stepSpeed(1) }, size = ControlSize.Compact)
            ToolDivider()
            // What films the viewer: the live camera (right-click a player to follow them), or the
            // camera track played back as the export will film it.
            version.let { }
            val previewing = previewOn
            cameraLineShown.let { }
            Badge(cameraText(), glyph = if (previewing) Glyph.FILM else Glyph.CAMERA, color = if (previewing) OneConfigTheme.accent else null)
            Spacer(Modifier.width(4.dp))
            TextButton(
                t("reizo.editor.preview"),
                { ReplayEditor.togglePath(); previewOn = ReplayEditor.isPathPlaying(); version++ },
                style = if (previewing) ControlStyle.Primary else ControlStyle.Secondary,
                enabled = previewAvailable,
                leading = { GlyphIcon(Glyph.PLAY, if (previewing) OneConfigTheme.current.accentTextColor else OneConfigTheme.current.textColor, 12.dp) },
            )
        }
    }

    /** Whether the camera track preview is on, read each frame so its button follows. */
    private var previewOn by mutableStateOf(false)
    private var previewAvailable by mutableStateOf(false)

    /** The camera line last shown; read so the transport redraws when it changes. */
    private var cameraLineShown by mutableStateOf("")

    /** The top bar's height, measured. */
    private var topBarHeight by mutableStateOf(40.dp)

    /** The timeline's height in dp the user dragged it to, or 0 to fit the viewer. */
    private var timelineOverride by mutableStateOf(0f)

    /** Whether the right panel is folded away for a bigger viewer. */
    private var panelHidden by mutableStateOf(false)

    /** A line on what films the viewer now, for the transport. */
    private fun cameraText(): String {
        val mc = Minecraft.getInstance()
        val shot = ReplayEditor.shotNow()
        if (shot != null) {
            return if (shot.kind() == CameraShot.Kind.PATH) t("reizo.camera.track_path") else t("reizo.camera.track", shotLabel(shot))
        }
        val on = io.github.thexykril.reizo.fabric.playback.ReplayCamera.currentTarget(mc)
        return when {
            on == null -> t("reizo.camera.free")
            io.github.thexykril.reizo.fabric.playback.ReplayCamera.mode() == io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.FOLLOW -> t("reizo.camera.following", on.name.string)
            else -> t("reizo.camera.viewing", on.name.string)
        }
    }

    /** The right-click player menu over the viewer, and where it opened (window pixels). */
    private var playerMenu by mutableStateOf<Pair<net.minecraft.world.entity.player.Player, androidx.compose.ui.unit.IntOffset>?>(null)

    /** Opens the player menu for the player under a window point, if any. For tests too. */
    fun openPlayerMenuAt(x: Double, y: Double): Boolean {
        val r = viewPicture()
        if (r.width <= 0f || !r.contains(Offset(x.toFloat(), y.toFloat()))) return false
        val u = (x - r.left) / r.width
        val v = (y - r.top) / r.height
        val player = io.github.thexykril.reizo.fabric.playback.PlayerPicker.at(Minecraft.getInstance(), u, v) ?: return false
        playerMenu = player to androidx.compose.ui.unit.IntOffset(x.toInt() + 4, y.toInt() + 4)
        return true
    }

    fun playerMenuOpen(): String? = playerMenu?.first?.name?.string

    /** The transport's line on what films the viewer; for tests. */
    fun cameraLine(): String = cameraText()

    /** A point of the world picture as fractions of its width and height, in window pixels. */
    fun viewPoint(fx: Double, fy: Double): DoubleArray {
        val r = viewPicture()
        return doubleArrayOf(r.left + r.width * fx, r.top + r.height * fy)
    }

    /** Where the world's picture is inside the viewer box, in window pixels. */
    private fun viewPicture(): Rect {
        val box = viewBounds
        val win = Minecraft.getInstance().window
        val aspect = win.width.toFloat() / maxOf(1, win.height)
        var w = box.width
        var h = w / aspect
        if (h > box.height) {
            h = box.height
            w = h * aspect
        }
        val left = box.left + (box.width - w) / 2
        val top = box.top + (box.height - h) / 2
        return Rect(left, top, left + w, top + h)
    }

    /** The world view's area in window pixels (between the top bar, the panel and the timeline). */
    private var viewBounds = Rect.Zero

    /** The centre of the world view in window pixels; for tests. */
    fun viewCentre(): DoubleArray = doubleArrayOf(viewBounds.center.x.toDouble(), viewBounds.center.y.toDouble())

    private var flyClicks = "none"

    /** The last right click the editor saw and where; for tests. */
    fun flyClicks(): String = flyClicks

    /** Right button over the world view: fly the camera from here, without leaving the editor. */
    override fun handleMouseClicked(button: Int): Boolean {
        val mc = Minecraft.getInstance()
        io.github.thexykril.reizo.fabric.playback.FilmstripFill.touch()
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) flyClicks = "$button@${mc.mouseHandler.xpos()},${mc.mouseHandler.ypos()} in $viewBounds"
        // Left button on a camera path keyframe in the viewer: drag it (Shift: up and down).
        if (button == InputConstants.MOUSE_BUTTON_LEFT && startPathDrag(mc.mouseHandler.xpos(), mc.mouseHandler.ypos(), mc.hasShiftDown())) return true
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && viewBounds.contains(Offset(mc.mouseHandler.xpos().toFloat(), mc.mouseHandler.ypos().toFloat()))) {
            // On a player: their menu. Elsewhere: hold to fly.
            if (openPlayerMenuAt(mc.mouseHandler.xpos(), mc.mouseHandler.ypos())) return true
            if (EditorFly.start(mc)) {
                version++
                return true
            }
        }
        return super.handleMouseClicked(button)
    }

    /**
     * Starts dragging the camera path keyframe under a window point (ADR 0035) and selects it.
     * Returns whether there was one. For tests too.
     */
    fun startPathDrag(x: Double, y: Double, vertical: Boolean): Boolean {
        val r = viewPicture()
        if (r.width <= 0f || !r.contains(Offset(x.toFloat(), y.toFloat()))) return false
        val mc = Minecraft.getInstance()
        if (!io.github.thexykril.reizo.fabric.playback.PathDrag.start(mc, (x - r.left) / r.width, (y - r.top) / r.height, r.width.toDouble(), r.height.toDouble(), vertical)) return false
        val key = io.github.thexykril.reizo.fabric.playback.PathDrag.draggedTime()
        selectOnly()
        selection.add(key)
        version++
        return true
    }

    /** Where a camera path keyframe shows in the window, or null; for tests. */
    fun pathKeyPoint(k: CameraKeyframe): DoubleArray? {
        val r = viewPicture()
        val mc = Minecraft.getInstance()
        val pose = io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc) ?: return null
        val fov = ReplayEditor.fovNow().let { if (it.isNaN()) mc.options.fov().get().toFloat() else it }
        val p = io.github.thexykril.reizo.core.camera.ScreenPoint.of(pose[0], pose[1], pose[2], pose[3], pose[4], 0.0, fov.toDouble(), (r.width / r.height).toDouble(), k.x(), k.y(), k.z()) ?: return null
        return doubleArrayOf(r.left + p[0] * r.width, r.top + p[1] * r.height)
    }

    /** Moves the dragged keyframe under a window point. For tests too. */
    fun dragPathTo(x: Double, y: Double) {
        val r = viewPicture()
        if (r.width <= 0f) return
        io.github.thexykril.reizo.fabric.playback.PathDrag.drag(Minecraft.getInstance(), (x - r.left) / r.width, (y - r.top) / r.height)
        version++
    }

    override fun mouseDragged(event: MouseButtonEvent, dx: Double, dy: Double): Boolean {
        if (io.github.thexykril.reizo.fabric.playback.PathDrag.active()) {
            val mc = Minecraft.getInstance()
            dragPathTo(mc.mouseHandler.xpos(), mc.mouseHandler.ypos())
            return true
        }
        return super.mouseDragged(event, dx, dy)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && io.github.thexykril.reizo.fabric.playback.PathDrag.active()) {
            io.github.thexykril.reizo.fabric.playback.PathDrag.stop()
            version++
            return true
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && EditorFly.active()) {
            EditorFly.stop(Minecraft.getInstance())
            version++
        }
        return super.mouseReleased(event)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        io.github.thexykril.reizo.fabric.playback.FilmstripFill.touch()
        if (EditorFly.key(Minecraft.getInstance(), event, true)) return true
        // Movement keys (WASD, as bound) are the player's: no editor shortcut on them.
        if (!typing && !Minecraft.getInstance().hasControlDown() && EditorFly.isMovementKey(Minecraft.getInstance(), event)) return true
        return super.keyPressed(event)
    }

    override fun keyReleased(event: KeyEvent): Boolean {
        if (EditorFly.key(Minecraft.getInstance(), event, false)) return true
        return super.keyReleased(event)
    }

    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean {
        io.github.thexykril.reizo.fabric.playback.FilmstripFill.touch()
        if (EditorFly.scroll(Minecraft.getInstance(), scrollY)) return true
        return super.mouseScrolled(x, y, scrollX, scrollY)
    }

    /** The editor's keys. */
    override fun handleKeyPressed(keyCode: Int, modifiers: Int): Boolean {
        val ctrl = modifiers and InputConstants.MOD_CONTROL != 0 || Minecraft.getInstance().hasControlDown()
        // Typing into a field: letters, Space, Delete and the arrows belong to the field.
        if (typing && keyCode != InputConstants.KEY_ESCAPE) return super.handleKeyPressed(keyCode, modifiers)
        val shift = modifiers and InputConstants.MOD_SHIFT != 0 || Minecraft.getInstance().hasShiftDown()
        val now = ReplayPlayback.current()?.replayTimeMs() ?: return super.handleKeyPressed(keyCode, modifiers)
        val handled = if (ctrl) {
            when (keyCode) {
                KEY_Z -> { if (shift) ReplayEditor.redo() else ReplayEditor.undo(); true }
                KEY_Y -> { ReplayEditor.redo(); true }
                KEY_C -> { copyKeyframes(); true }
                KEY_V -> { pasteKeyframes(); true }
                KEY_A -> { selectAllKeyframes(); true }
                KEY_D -> { if (selectedTitle >= 0) duplicateTitle(selectedTitle); selectedTitle >= 0 }
                else -> false
            }
        } else if (boundKey(keyCode, shift, now)) {
            true
        } else {
            when (keyCode) {
                // "?" (or F1) shows every shortcut.
                KEY_SLASH, KEY_F1 -> { showKeys = !showKeys; true }
                KEY_BACKSPACE -> { deleteSelected(); true }
                KEY_LEFT -> { ReplayPlayback.seekBy(if (shift) -5000 else -1000); true }
                KEY_RIGHT -> { ReplayPlayback.seekBy(if (shift) 5000 else 1000); true }
                // Start and end of the video, like a video editor.
                KEY_HOME -> { ReplayEditor.seekVideo(0); true }
                KEY_END -> { ReplayEditor.seekVideo(videoDuration()); true }
                // One game tick at a time (paused), or the previous and next marker with Shift.
                KEY_COMMA, KEY_PERIOD -> {
                    val dir = if (keyCode == KEY_COMMA) -1 else 1
                    if (shift) {
                        ReplayPlayback.seekToMarker(dir)
                    } else {
                        if (ReplayPlayback.current()?.let { it.clock().isRunning || it.isHeld } == true) ReplayPlayback.togglePause()
                        ReplayPlayback.seekBy(dir * 50L)
                    }
                    true
                }
                // The previous and next camera keyframe.
                KEY_UP, KEY_DOWN -> {
                    val times = ReplayEditor.path().keyframes().map { it.timeMs() }
                    val target = if (keyCode == KEY_UP) times.filter { it < now - 25 }.maxOrNull() else times.filter { it > now + 25 }.minOrNull()
                    if (target != null) ReplayPlayback.seekTo(target)
                    true
                }
                else -> false
            }
        }
        if (handled) {
            version++
            return true
        }
        return super.handleKeyPressed(keyCode, modifiers)
    }

    /**
     * The editor's single keys, as the player bound them in Controls ([EditorKeys]). Returns
     * whether the key was one of them.
     */
    private fun boundKey(keyCode: Int, shift: Boolean, now: Long): Boolean {
        val s = ReplayPlayback.current()
        when {
            EditorKeys.`is`(EditorKeys.play, keyCode) -> ReplayPlayback.togglePause()
            EditorKeys.`is`(EditorKeys.keyframe, keyCode) -> ReplayEditor.addKeyframe(Minecraft.getInstance())
            // C cuts, as the razor in video editors; S is a movement key.
            EditorKeys.`is`(EditorKeys.split, keyCode) -> splitAt(toVideo(now))
            EditorKeys.`is`(EditorKeys.delete, keyCode) -> deleteSelected()
            EditorKeys.`is`(EditorKeys.title, keyCode) -> addTitle(VTitle.Preset.TITLE, toVideo(now).coerceAtLeast(0L))
            EditorKeys.`is`(EditorKeys.freeze, keyCode) -> addFreeze(now)
            // Shuttle keys as in video editors: J slower or back, K stop, L play or faster.
            EditorKeys.`is`(EditorKeys.shuttleStop, keyCode) -> s?.setPaused(true)
            EditorKeys.`is`(EditorKeys.shuttleForward, keyCode) ->
                if (s != null && !s.clock().isRunning) s.setPaused(false) else ReplayPlayback.stepSpeed(1)
            EditorKeys.`is`(EditorKeys.shuttleBack, keyCode) ->
                if (s != null && s.clock().isRunning && s.userSpeed() > 1.0) ReplayPlayback.stepSpeed(-1) else ReplayPlayback.seekBy(-2000)
            EditorKeys.`is`(EditorKeys.regionIn, keyCode) -> ReplayEditor.setRegion(true, if (shift) -1 else now)
            EditorKeys.`is`(EditorKeys.regionOut, keyCode) -> ReplayEditor.setRegion(false, if (shift) -1 else now)
            EditorKeys.`is`(EditorKeys.fit, keyCode) -> { zoomSpan = 0L; zoomStart = 0L }
            EditorKeys.`is`(EditorKeys.preview, keyCode) -> { ReplayEditor.togglePath(); previewOn = ReplayEditor.isPathPlaying() }
            EditorKeys.`is`(EditorKeys.take, keyCode) -> io.github.thexykril.reizo.fabric.playback.LiveDirector.toggleTake(Minecraft.getInstance())
            EditorKeys.`is`(EditorKeys.multicam, keyCode) -> io.github.thexykril.reizo.fabric.playback.LiveDirector.toggleMulticam(Minecraft.getInstance())
            EditorKeys.`is`(EditorKeys.guides, keyCode) -> { guide = guide.next(); lastGuide = guide; version++ }
            // Multicam: 1 the camera path, 2-9 the players (Shift looks through their eyes).
            io.github.thexykril.reizo.fabric.playback.LiveDirector.multicamOn() && keyCode in InputConstants.KEY_1..InputConstants.KEY_9 ->
                io.github.thexykril.reizo.fabric.playback.LiveDirector.cut(Minecraft.getInstance(), keyCode - InputConstants.KEY_1 + 1, shift)
            else -> return false
        }
        return true
    }

    /** A button's tooltip with its key as bound. */
    private fun hint(label: String, key: net.minecraft.client.KeyMapping?): String = EditorKeys.hint(label, key)

    /** Where the last button press on the timeline was, and the timeline's size then. */
    private var menuPoint = Offset.Zero
    private var menuArea = Size.Zero

    /** Copied camera keyframes, pasted at the playhead. */
    private var clipboard: List<io.github.thexykril.reizo.core.camera.CameraKeyframe> = listOf()

    /** The replay time shown at a video time. */
    private fun toReplayTime(videoMs: Long): Long = ReplayEditor.sequence().let { if (it.isEmpty) videoMs else it.toReplay(videoMs) }

    private fun copyKeyframes() {
        clipboard = KeyframeEdits.copy(ReplayEditor.path(), selection.toSet())
    }

    private fun pasteKeyframes() {
        if (clipboard.isEmpty()) return
        val server = ReplayPlayback.current() ?: return
        ReplayEditor.recordUndo()
        val pasted = KeyframeEdits.paste(ReplayEditor.path(), clipboard, server.replayTimeMs(), replayDuration())
        selection.clear()
        selection.addAll(pasted)
        ReplayEditor.changed()
    }

    private fun deleteKeyframes() {
        if (selection.isEmpty()) return
        ReplayEditor.recordUndo()
        KeyframeEdits.remove(ReplayEditor.path(), selection.toSet())
        selection.clear()
        ReplayEditor.changed()
    }

    private fun selectAllKeyframes() {
        selection.clear()
        selection.addAll(ReplayEditor.path().keyframes().map { it.timeMs() })
    }

    private fun smoothingName(): String {
        val path = ReplayEditor.path()
        return path.interpolation().name.lowercase().replace('_', '-') + if (path.easing().name.startsWith("EASE")) " + ease" else ""
    }

    /** Splits the clip under the playhead (video time). */
    private fun splitAt(videoMs: Long) {
        if (ReplayEditor.editClips({ it.split(videoMs) })) version++
    }

    private fun deleteClip() {
        val i = selectedClip
        if (ReplayEditor.editClips({ it.delete(i) })) {
            selectedClip = -1
            version++
        }
    }

    /** Lane names lined up with [Timeline]'s lanes, each with a quick action at the playhead. */
    @Composable
    private fun TrackLabels(videoNow: Long, edited: () -> Unit, modifier: Modifier) {
        Column(modifier.padding(top = RULER + LANE_GAP), verticalArrangement = Arrangement.spacedBy(LANE_GAP)) {
            for (lane in Lane.entries) {
                val action: (() -> Unit)? = when (lane) {
                    Lane.VIDEO -> { { splitAt(videoNow) } }
                    Lane.TITLES -> { { addTitle(io.github.thexykril.reizo.core.timeline.Title.Preset.TITLE, videoNow) } }
                    Lane.SHOTS -> { { addShotFromView(); edited() } }
                    Lane.CAMERA -> { { ReplayEditor.addKeyframe(Minecraft.getInstance()); edited() } }
                    Lane.LOOK -> { { if (!EffectEdits.atKeyframe()) EffectEdits.edit { it }; version++ } }
                    Lane.WORLD -> { {
                        val world = WORLD_IDS.mapNotNull { KeyframedSettings.find(it) }
                        world.forEach { SettingEdits.edit(it, SettingEdits.shownValue(it), false) }
                        SettingEdits.breakUndoGroup()
                        version++
                    } }
                    Lane.SPEED -> { { addSpeedKey(); version++ } }
                    Lane.MUSIC -> { { importMusic(videoNow) } }
                    Lane.MARKERS -> null
                }
                TrackHeader(lane, t(lane.key), action)
            }
        }
    }

    @Composable
    private fun ColumnScope.TrackHeader(lane: Lane, name: String, onAction: (() -> Unit)?) {
        val theme = OneConfigTheme.current
        val color = laneColor(lane)
        Row(
            Modifier.weight(lane.weight).fillMaxWidth().clip(RoundedCornerShape(5.dp))
                .background(if (lane == Lane.MARKERS) Color.Transparent else theme.componentBackground.copy(alpha = 0.55f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The lane's colour, as on its blocks.
            Box(Modifier.width(3.dp).fillMaxHeight().background(if (lane == Lane.MARKERS) Color.Transparent else color))
            Spacer(Modifier.width(6.dp))
            GlyphIcon(lane.glyph, color.copy(alpha = 0.9f), 12.dp)
            Spacer(Modifier.width(6.dp))
            FitText(
                name,
                Modifier.weight(1f),
                color = theme.textColorSecondary,
                style = OneConfigTheme.typography.captionMedium,
            )
            if (onAction != null) {
                ToolButton(Glyph.PLUS, t("reizo.lane.add", name), onAction, size = ControlSize.Compact)
            }
        }
    }

    /** Each lane's colour, shared by its header, its blocks and its keyframes. */
    private fun laneColor(lane: Lane): Color = when (lane) {
        Lane.MARKERS -> MARKER
        Lane.VIDEO -> CLIP_LIGHT
        Lane.TITLES -> TITLE
        Lane.SHOTS -> SHOT_COLOR
        Lane.CAMERA -> CAMERA_COLOR
        Lane.LOOK -> LOOK_COLOR
        Lane.WORLD -> WORLD_COLOR
        Lane.SPEED -> SPEED_COLOR
        Lane.MUSIC -> MUSIC
    }

    /** The timeline's toolbar: what is selected, the edit tools, snapping and zoom. */
    @Composable
    private fun Toolbar(videoNow: Long, edited: () -> Unit) {
        val theme = OneConfigTheme.current
        val seq = ReplayEditor.sequence()
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            GlyphIcon(Glyph.FILM, OneConfigTheme.accent, 15.dp)
            Spacer(Modifier.width(6.dp))
            Text(t("reizo.timeline.title_short"), style = OneConfigTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            FitText(selectionText(), Modifier.width(190.dp), color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
            ToolDivider()
            ToolButton(Glyph.KEYFRAME, hint(t("reizo.toolbar.keyframe"), EditorKeys.keyframe), { ReplayEditor.addKeyframe(Minecraft.getInstance()); edited() })
            ToolButton(Glyph.SPLIT, hint(t("reizo.timeline.split_short"), EditorKeys.split), { splitAt(videoNow) })
            val cut = cutNearPlayhead(videoNow)
            ToolButton(
                Glyph.TRANSITION,
                t("reizo.toolbar.transition"),
                {
                    if (cut > 0) {
                        val cur = seq.transitionInto(cut)
                        if (cur.isCut()) setTransition(cut, io.github.thexykril.reizo.core.timeline.Transition.Kind.CROSSFADE)
                        selectOnly(clip = cut)
                        transitionFocus = true
                    }
                },
                enabled = cut > 0,
            )
            ToolButton(Glyph.TEXT, hint(t("reizo.toolbar.text"), EditorKeys.title), { addTitle(io.github.thexykril.reizo.core.timeline.Title.Preset.TITLE, videoNow) })
            ToolButton(
                Glyph.TRASH,
                hint(t("reizo.menu_bar.delete"), EditorKeys.delete),
                { deleteSelected() },
                enabled = selection.isNotEmpty() || selectedShot >= 0 || selectedTitle >= 0 || selectedMusic >= 0 || selectedLook >= 0 || selectedWorld >= 0 || selectedSpeed >= 0 || (selectedClip >= 0 && seq.size() > 1),
            )
            // Auto-edit (ADR 0034): a first cut of the highlights, about a minute long.
            ToolDivider()
            ToolButton(Glyph.SPARK, t("reizo.auto_edit.button"), { autoEdit(60_000L) })
            // Live directing (ADR 0030): a camera take, and multicam cuts with 1-9.
            ToolDivider()
            ToolButton(Glyph.CAMERA, hint(t("reizo.toolbar.take"), EditorKeys.take), { io.github.thexykril.reizo.fabric.playback.LiveDirector.toggleTake(Minecraft.getInstance()); version++ },
                selected = io.github.thexykril.reizo.fabric.playback.LiveDirector.recordingTake())
            ToolButton(Glyph.FILM, hint(t("reizo.toolbar.multicam"), EditorKeys.multicam), { io.github.thexykril.reizo.fabric.playback.LiveDirector.toggleMulticam(Minecraft.getInstance()); version++ },
                selected = io.github.thexykril.reizo.fabric.playback.LiveDirector.multicamOn())
            ToolButton(Glyph.GRID, hint(t("reizo.toolbar.guides", t("reizo.guide." + guide.name.lowercase())), EditorKeys.guides), { guide = guide.next(); lastGuide = guide; version++ },
                selected = guide != FramingGuide.OFF)
            if (seq.isEmpty) {
                // The export range, when there are no clips (clips set what is exported).
                ToolDivider()
                ToolButton(Glyph.IN_POINT, hint(t("reizo.timeline.in_short"), EditorKeys.regionIn), { ReplayEditor.setRegion(true, toReplayTime(videoNow)); version++ })
                ToolButton(Glyph.OUT_POINT, hint(t("reizo.timeline.out_short"), EditorKeys.regionOut), { ReplayEditor.setRegion(false, toReplayTime(videoNow)); version++ })
            }
            Spacer(Modifier.width(16.dp))
            ToolButton(
                Glyph.MAGNET,
                if (snapping) t("reizo.toolbar.snap_on") else t("reizo.toolbar.snap_off"),
                { snapping = !snapping },
                selected = snapping,
            )
            ToolDivider()
            ToolButton(Glyph.ZOOM_OUT, t("reizo.toolbar.zoom_out"), { zoomBy(1.5) })
            // Zoom as a slider: 0 shows everything, 1 the shortest span.
            val d = videoDuration().toDouble()
            val level = if (zoomSpan <= 0) 0f else (Math.log(d / viewSpan()) / Math.log(maxOf(1.0001, d / MIN_SPAN))).toFloat().coerceIn(0f, 1f)
            Slider(level, { v ->
                val span = (d / Math.pow(maxOf(1.0001, d / MIN_SPAN), v.toDouble())).toLong()
                val centre = viewStart() + viewSpan() / 2
                zoomSpan = if (span >= d - 1) 0L else span
                zoomStart = maxOf(0L, centre - span / 2)
            }, Modifier.width(110.dp), 0f..1f)
            ToolButton(Glyph.ZOOM_IN, t("reizo.toolbar.zoom_in"), { zoomBy(1 / 1.5) })
            ToolButton(Glyph.FIT, hint(t("reizo.editor.fit"), EditorKeys.fit), { zoomSpan = 0L; zoomStart = 0L }, enabled = zoomSpan > 0)
        }
    }

    /** Zooms around the playhead. */
    private fun zoomBy(factor: Double) {
        val b = timelineBounds
        val w = if (b.width > 0) b.width else 1000f
        val head = toVideo(ReplayPlayback.current()?.replayTimeMs() ?: 0L)
        val anchor = if (head in viewStart()..(viewStart() + viewSpan())) px(head, w) else w / 2
        zoom(factor, anchor, w)
    }

    /** A line on what is selected, for the toolbar. */
    private fun selectionText(): String {
        val seq = ReplayEditor.sequence()
        return when {
            selection.size > 1 -> t("reizo.status.keys_selected", selection.size)
            selection.size == 1 -> t("reizo.status.key_selected", ReplayHud.time(maxOf(0L, toVideo(selection.first()))))
            selectedShot in ReplayEditor.shots().shots().indices -> t("reizo.status.shot_selected", shotLabel(ReplayEditor.shots().get(selectedShot)))
            selectedTitle >= 0 -> t("reizo.status.title_selected", ReplayEditor.titles().getOrNull(selectedTitle)?.words()?.replace('\n', ' ') ?: "")
            selectedClip >= 0 && !seq.isEmpty -> t("reizo.status.clip_selected", selectedClip + 1, seq.size())
            selectedMusic >= 0 -> t("reizo.status.music_selected")
            selectedLook >= 0 -> t("reizo.status.look_selected")
            selectedWorld >= 0 -> t("reizo.status.world_selected")
            selectedSpeed >= 0 -> t("reizo.status.speed_selected")
            else -> t("reizo.status.hint")
        }
    }

    /** Set when a double-click asks to edit a title's words. */
    private var focusTitleText by mutableStateOf(false)

    /** The shortcut sheet over the editor. */
    private var showKeys by mutableStateOf(false)

    /** True while a text or number field has the keyboard: the editor's single-key shortcuts wait. */
    private var typing = false

    /** Set when the transition badge (not the clip body) was picked. */
    private var transitionFocus by mutableStateOf(false)

    /** Replay time where a keyframe is added once a double-click's seek has landed, or -1. */
    private var pendingKeyframe = -1L

    /** Where a dragged clip would be dropped (video ms), or -1. */
    private var dragGhost by mutableLongStateOf(-1L)

    /** The pointer over the timeline, or null. */
    private var hover by mutableStateOf<Offset?>(null)

    /** Changes when new clip pictures arrive. */
    private var thumbsVersion by mutableIntStateOf(0)

    /**
     * The card for what is selected (a shot, a title, a clip and its transition), at the top of
     * the Properties tab like a video editor's inspector. With nothing selected it shows the shot
     * that films the playhead, so its camera is one click away.
     */
    @Composable
    private fun SelectedGroup(now: Long) {
        // The edits below are not Compose state: read the edit counter so a change shows at once,
        // also while the replay is paused (nothing else would redraw the panel).
        version.let { }
        val titles = ReplayEditor.titles()
        val seq = ReplayEditor.sequence()
        val shots = ReplayEditor.shots()
        when {
            selectedShot in shots.shots().indices -> ShotGroup(selectedShot, shots.get(selectedShot), selected = true)
            selectedTitle in titles.indices -> TitleGroup(selectedTitle, titles[selectedTitle])
            selectedClip >= 0 && selectedClip < seq.size() -> ClipGroup(selectedClip)
            shots.indexAt(now) >= 0 -> ShotGroup(shots.indexAt(now), shots.get(shots.indexAt(now)), selected = false)
            io.github.thexykril.reizo.fabric.playback.ReplayCamera.mode() == io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.FOLLOW &&
                !io.github.thexykril.reizo.fabric.playback.ReplayCamera.directed() -> {
                Group("live_follow", t("reizo.follow.live"), Glyph.CAMERA, help = t("reizo.follow.live_help")) {
                    FollowControls(io.github.thexykril.reizo.fabric.playback.FollowCamera.defaultStyle()) { style, _ ->
                        ReplayEditor.setDefaultFollow(style)
                        version++
                    }
                }
            }
            else -> {}
        }
    }

    /** The header buttons of a selection card: delete (when given) and deselect. */
    @Composable
    private fun SelectionActions(delete: (() -> Unit)?, extra: (@Composable () -> Unit)? = null) {
        extra?.invoke()
        if (delete != null) ToolButton(Glyph.TRASH, hint(t("reizo.menu_bar.delete"), EditorKeys.delete), delete, size = ControlSize.Compact)
        ToolButton(Glyph.CLOSE, t("reizo.inspector.deselect"), { selectOnly() }, size = ControlSize.Compact)
    }

    /** A clip: where it comes from, and how it begins after the one before. */
    @Composable
    private fun ClipGroup(i: Int) {
        version.let { } // edits are not Compose state
        val seq = ReplayEditor.sequence()
        val clip = seq.clip(i)
        InspectorSection(
            title = t("reizo.timeline.clip_n", i + 1),
            glyph = Glyph.FILM,
            open = true,
            onToggle = {},
            subtitle = ReplayHud.time(clip.videoMs()),
            actions = { SelectionActions(null) },
        ) {
            ValueRow(t("reizo.panel.source"), ReplayHud.time(clip.inMs()) + " – " + ReplayHud.time(clip.outMs()))
            ValueRow(t("reizo.clip.length"), ReplayHud.time(clip.videoMs()))
            if (i == 0) {
                Hint(t("reizo.transition.first_clip"))
                return@InspectorSection
            }
            val tr = seq.transitionInto(i)
            SubHeading(t("reizo.transition.label"))
            ChoiceRow(
                t("reizo.panel.transition_kind"),
                io.github.thexykril.reizo.core.timeline.Transition.Kind.entries.toList(),
                tr.kind(),
                { t("reizo.transition." + it.name.lowercase()) },
            ) { kind -> setTransition(i, kind); transitionFocus = true }
            if (!tr.isCut()) {
                val room = minOf(clip.videoMs(), seq.clip(i - 1).videoMs(), io.github.thexykril.reizo.core.timeline.Transition.MAX_MS)
                SliderRow(t("reizo.transition.length"), tr.durationMs() / 1000f, 0.1f, maxOf(0.2f, room / 1000f), "%.1fs".format(tr.durationMs() / 1000f)) { v ->
                    val now = System.currentTimeMillis()
                    val record = now - lastTransitionEdit > 700
                    lastTransitionEdit = now
                    ReplayEditor.editClips({ it.setTransition(i, tr.withDuration((v * 1000).toLong())) }, record)
                    if (!record) ReplayEditor.changed()
                    version++
                }
                if (tr.kind().isBlend()) Hint(t("reizo.transition.export_only"))
                PropRow("") {
                    TextButton(
                        t("reizo.transition.preview"),
                        { ReplayEditor.seekVideo(maxOf(0L, seq.startOf(i) - 1500)); ReplayPlayback.current()?.setPaused(false) },
                        Modifier.weight(1f),
                        style = ControlStyle.Secondary,
                        size = ControlSize.Compact,
                        leading = { GlyphIcon(Glyph.PLAY, OneConfigTheme.current.textColor, 11.dp) },
                    )
                }
            }
        }
    }

    private var lastTransitionEdit = 0L

    /** A title: its words, look, place and timing. */
    @Composable
    private fun TitleGroup(i: Int, title: io.github.thexykril.reizo.core.timeline.Title) {
        version.let { } // edits are not Compose state
        InspectorSection(
            title = t("reizo.title.section"),
            glyph = Glyph.TEXT,
            open = true,
            onToggle = {},
            actions = {
                SelectionActions({ deleteTitle(i) }) {
                    ToolButton(Glyph.DUPLICATE, t("reizo.title.duplicate") + "  (Ctrl+D)", { duplicateTitle(i) }, size = ControlSize.Compact)
                }
            },
        ) {
            val wordsFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            TextField(
                title.words(),
                { v -> editTitle(i) { it.withWords(v) } },
                Modifier.fillMaxWidth().padding(end = InspectorMetrics.TRAILING + 6.dp).focusRequester(wordsFocus).onFocusChanged { typing = it.hasFocus },
                t("reizo.title.placeholder"),
            )
            // A double-click on the title's block puts the cursor here, ready to type.
            if (focusTitleText) {
                LaunchedEffect(i) {
                    focusTitleText = false
                    runCatching { wordsFocus.requestFocus() }
                }
            }
            if (title.pinned()) {
                // A name tag: placed over its player, not by the place controls below.
                val who = io.github.thexykril.reizo.fabric.playback.PathAim.target(title.pin())?.name?.string ?: "-"
                Hint(t("reizo.title.pinned", who))
            }
            SubHeading(t("reizo.title.look"))
            ActionRow(
                t("reizo.panel.preset"),
                VTitle.Preset.entries.toList(),
                { t("reizo.title.preset." + it.name.lowercase()) },
                t("reizo.panel.apply_preset"),
            ) { preset ->
                editTitle(i, record = true) {
                    val p = preset.make(it.words(), it.startMs(), it.lengthMs())
                    // A name tag follows a player: the one it followed, else the recorded one.
                    val pin = if (preset == VTitle.Preset.NAME_TAG) it.pin().ifEmpty { VTitle.PIN_RECORDED } else ""
                    (if (preset == VTitle.Preset.LOWER_THIRD) p else p.withColor(it.color())).withPin(pin)
                }
            }
            // Many looks (ADR 0040): a list, which stays readable in a narrow inspector.
            ChoiceRow(t("reizo.panel.style"), VTitle.Style.entries.toList(), title.style(), { t("reizo.title.style." + it.name.lowercase()) }) { s ->
                editTitle(i, record = true) { it.withStyle(s) }
            }
            PropRow(t("reizo.panel.color")) {
                // Any colour and opacity from OneConfig's picker (the swatch opens it), and a few quick picks.
                // The picker keeps its own copy of the colour: start it afresh when the colour changes
                // some other way (a quick pick, undo), never while it is the one changing it.
                val seen = remember(i) { intArrayOf(title.color(), 0) }
                if (title.color() != seen[0]) {
                    seen[0] = title.color()
                    seen[1]++
                }
                androidx.compose.runtime.key(i, seen[1]) {
                    org.polyfrost.oneconfig.api.ui.v1.components.TooltipBox(t("reizo.panel.color_pick")) {
                        org.polyfrost.oneconfig.api.ui.v1.components.ColorSwatchButton(
                            Color(title.color()),
                            { c ->
                                seen[0] = c.toArgb()
                                editTitle(i) { it.withColor(c.toArgb()) }
                            },
                            Modifier.onGloballyPositioned { colorSwatchBounds = it.boundsInWindow() },
                            "",
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { for (c in SWATCHES) {
                    val selected = (title.color() and 0xFFFFFF) == (c and 0xFFFFFF)
                    Canvas(Modifier.size(13.dp).pointerInput(c) { detectTapGestures { editTitle(i, record = true) { it.withColor(c) } } }) {
                        drawCircle(Color(c), size.minDimension / 2 - 2.dp.toPx())
                        drawCircle(if (selected) Color.White else Color.White.copy(alpha = 0.25f), size.minDimension / 2 - 1.dp.toPx(), style = Stroke(if (selected) 1.5f.dp.toPx() else 1.dp.toPx()))
                    }
                } }
            }
            SliderRow(t("reizo.title.size"), title.size() * 100, VTitle.MIN_SIZE * 100, VTitle.MAX_SIZE * 100, "%.0f".format(title.size() * 100)) { v -> editTitle(i) { it.withSize(v / 100f) } }
            // Place: a 3x3 grid of quick spots and the alignment, then fine sliders.
            SubHeading(t("reizo.title.place"))
            val placeAccent = OneConfigTheme.accent
            PropRow(t("reizo.panel.anchor")) {
                Canvas(Modifier.size(width = 56.dp, height = 32.dp).pointerInput(i) {
                    detectTapGestures { p ->
                        val gx = (p.x / size.width * 3).toInt().coerceIn(0, 2)
                        val gy = (p.y / size.height * 3).toInt().coerceIn(0, 2)
                        val xs = floatArrayOf(0.06f, 0.5f, 0.94f)
                        val ys = floatArrayOf(0.1f, 0.5f, 0.88f)
                        val align = when (gx) { 0 -> VTitle.Align.LEFT; 2 -> VTitle.Align.RIGHT; else -> VTitle.Align.CENTER }
                        editTitle(i, record = true) { it.withPlace(xs[gx], ys[gy]).withAlign(align) }
                    }
                }) {
                    drawRoundRect(Color.Black.copy(alpha = 0.5f), cornerRadius = CornerRadius(3.dp.toPx()))
                    for (gx in 0..2) for (gy in 0..2) {
                        val c = Offset(size.width * (gx + 0.5f) / 3, size.height * (gy + 0.5f) / 3)
                        drawCircle(Color.White.copy(alpha = 0.35f), 2.dp.toPx(), c)
                    }
                    drawCircle(placeAccent, 3.5f.dp.toPx(), Offset(size.width * title.x(), size.height * title.y()))
                }
            }
            ChoiceRow(t("reizo.panel.align"), VTitle.Align.entries.toList(), title.align(), { t("reizo.title.align." + it.name.lowercase()) }) { a ->
                editTitle(i, record = true) { it.withAlign(a) }
            }
            SliderRow(t("reizo.title.x"), title.x() * 100, 0f, 100f, "%.0f".format(title.x() * 100)) { v -> editTitle(i) { it.withPlace(v / 100f, it.y()) } }
            SliderRow(t("reizo.title.y"), title.y() * 100, 0f, 100f, "%.0f".format(title.y() * 100)) { v -> editTitle(i) { it.withPlace(it.x(), v / 100f) } }
            SubHeading(t("reizo.panel.timing"))
            ChoiceRow(t("reizo.title.animation"), VTitle.Animation.entries.toList(), title.animation(), { t("reizo.title.anim." + it.name.lowercase()) }) { a ->
                editTitle(i, record = true) { it.withAnimation(a) }
            }
            SliderRow(t("reizo.title.fade"), title.fadeMs() / 1000f, 0f, minOf(3f, title.lengthMs() / 2000f), "%.1fs".format(title.fadeMs() / 1000f)) { v -> editTitle(i) { it.withFade((v * 1000).toLong()) } }
            SliderRow(t("reizo.title.length"), title.lengthMs() / 1000f, 0.2f, maxOf(1f, minOf(30f, (videoDuration() - title.startMs()) / 1000f)), "%.1fs".format(title.lengthMs() / 1000f)) { v -> editTitle(i) { it.withTiming(it.startMs(), (v * 1000).toLong()) } }
        }
    }

    /** The player a camera move from the inspector goes round: the one the camera is on, else the recorded player. */
    private fun moveSubject(): net.minecraft.world.entity.Entity? {
        val mc = Minecraft.getInstance()
        return io.github.thexykril.reizo.fabric.playback.ReplayCamera.currentTarget(mc)
            ?: io.github.thexykril.reizo.fabric.playback.ReplayCamera.find(mc, null)
    }

    /** When the keyframe shake last changed, so that one slider drag is one undo step. */
    private var lastShakeEdit = 0L

    /** Whom the camera looks at from this keyframe on, and its hand-held shake (ADR 0028). */
    @Composable
    private fun AimControls(key: io.github.thexykril.reizo.core.camera.CameraKeyframe) {
        val mc = Minecraft.getInstance()
        val options = mutableListOf<Pair<String, String>>(io.github.thexykril.reizo.core.camera.CameraKeyframe.AIM_NONE to t("reizo.aim.none"))
        for (p in shotPlayers().take(12)) {
            val id = if (io.github.thexykril.reizo.fabric.playback.ReplayCamera.isRecordedPlayer(mc, p)) io.github.thexykril.reizo.core.camera.CameraKeyframe.AIM_RECORDED else p.uuid.toString()
            options += id to p.name.string
        }
        if (key.aimed() && options.none { it.first == key.aim() }) options += key.aim() to key.aimName()
        ChoiceRow(
            t("reizo.panel.look_at"),
            options,
            options.firstOrNull { it.first == key.aim() } ?: options.first(),
            { it.second },
        ) { (id, name) -> ReplayEditor.setKeyframeAim(key.timeMs(), id, if (id.isEmpty()) "" else name); version++ }
        SliderRow(t("reizo.follow.shake"), key.shake(), 0f, 1f, "%.2f".format(key.shake())) {
            val now = System.currentTimeMillis()
            ReplayEditor.setKeyframeShake(key.timeMs(), it, now - lastShakeEdit > 600)
            lastShakeEdit = now
            version++
        }
    }

    /** The motion from the selected (or playhead) keyframe to the next: curve, easing and hand-over. */
    @Composable
    private fun MotionControls(key: io.github.thexykril.reizo.core.camera.CameraKeyframe) {
        ChoiceRow(t("reizo.panel.curve"), CURVES, key.curve(), { t("reizo.motion.curve." + it.name.lowercase()) }) { c ->
            ReplayEditor.setKeyframeMotion(key.timeMs(), c, key.ease()); version++
        }
        // The easing list sits beside a small picture of the timing.
        val ease = ReplayEditor.path().easeOf(key)
        val hold = ReplayEditor.path().curveOf(key) == io.github.thexykril.reizo.core.camera.CameraKeyframe.Curve.HOLD
        val accent = OneConfigTheme.accent
        val grid = OneConfigTheme.current.borderColor
        PropRow(t("reizo.panel.easing")) {
            Select(
                selected = key.ease(),
                options = EASES,
                onSelect = { e -> ReplayEditor.setKeyframeMotion(key.timeMs(), key.curve(), e); version++ },
                modifier = Modifier.weight(1f),
                label = { t("reizo.motion.ease." + it.name.lowercase()) },
                size = ControlSize.Compact,
            )
            Canvas(Modifier.size(width = 34.dp, height = 22.dp)) {
                drawRoundRect(Color.Black.copy(alpha = 0.25f), cornerRadius = CornerRadius(4.dp.toPx()))
                val pad = 3.dp.toPx()
                val w = size.width - 2 * pad
                val h = size.height - 2 * pad
                drawLine(grid, Offset(pad, pad + h), Offset(pad + w, pad), 1f)
                val p = Path()
                for (k in 0..24) {
                    val f = k / 24.0
                    val v = if (hold) (if (k == 24) 1.0 else 0.0) else ease.apply(f)
                    val x = pad + (w * f).toFloat()
                    val y = pad + h - (h * v).toFloat()
                    if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                drawPath(p, accent, style = Stroke(1.5f.dp.toPx()))
            }
        }
        // How the camera arrives on the path when a shot hands over in this keyframe's stretch.
        ChoiceRow(
            t("reizo.panel.hand_over"),
            SMOOTH_STEPS,
            SMOOTH_STEPS.minBy { kotlin.math.abs(it - key.smoothOutMs()) },
            { smoothName(it) },
        ) { ms -> ReplayEditor.setKeyframeSmoothOut(key.timeMs(), ms); version++ }
    }

    /** A hand-over length as a list entry: "Cut" or "1.0 s glide". */
    private fun smoothName(ms: Long): String =
        if (ms == 0L) t("reizo.shot.smooth.off") else t("reizo.panel.glide", String.format(java.util.Locale.ROOT, "%.1f", ms / 1000.0))

    /**
     * Shows the world in [area] (root pixels) at the window's shape, centred, like a video
     * editor's viewer; the rest of the screen gets the [backdrop].
     */
    private fun frameWorld(area: Rect, rootW: Float, rootH: Float, backdrop: Int) {
        if (rootW <= 0f || rootH <= 0f || area.width <= 0f || area.height <= 0f) {
            EditorViewport.clear()
            return
        }
        val aspect = rootW / rootH
        var w = area.width
        var h = w / aspect
        if (h > area.height) {
            h = area.height
            w = h * aspect
        }
        val x = area.left + (area.width - w) / 2
        val y = area.top + (area.height - h) / 2
        EditorViewport.set(x / rootW, y / rootH, w / rootW, h / rootH, backdrop)
    }

    override fun removed() {
        EditorFly.stop(Minecraft.getInstance())
        super.removed()
        EditorViewport.clear()
        hudHidden?.let { Compat.setHudHidden(Minecraft.getInstance(), it) }
        hudHidden = null
    }

    /** Whether the HUD was hidden before the editor hid it; null while the editor has not. */
    private var hudHidden: Boolean? = null

    /** The selected camera keyframes, by replay time. */
    private val selection = mutableStateListOf<Long>()

    /** The selected clip (index in play order), or -1. */
    private var selectedClip by mutableIntStateOf(-1)

    private enum class Drag { SEEK, KEYFRAMES, CLIP, TRIM_IN, TRIM_OUT, MUSIC, TITLE, TITLE_IN, TITLE_OUT, LOOK_KEY, WORLD_KEY, SPEED_KEY, SHOT, SHOT_IN, SHOT_OUT }

    /** Bumped on every edit so that the editor reads the project again. */
    private var version by mutableIntStateOf(0)

    private fun replayDuration(): Long = maxOf(1L, ReplayPlayback.current()?.script()?.durationMs() ?: 1L)

    /** Length of the edited video: the clips' total, or the whole replay without clips. */
    /** Builds the first cut and says how it went. */
    private fun autoEdit(targetMs: Long) {
        val n = ReplayEditor.autoEdit(targetMs)
        selectOnly()
        zoomSpan = 0L
        zoomStart = 0L
        RecorderKeys.status(Minecraft.getInstance(), Component.translatable(if (n > 0) "reizo.auto_edit.done" else "reizo.auto_edit.nothing", n))
        version++
    }

    private fun videoDuration(): Long {
        val seq = ReplayEditor.sequence()
        return if (seq.isEmpty) replayDuration() else maxOf(1L, seq.durationMs())
    }

    /** The timeline's visible span in ms (0 = the whole video) and where it starts. */
    private var zoomSpan by mutableLongStateOf(0L)
    private var zoomStart by mutableLongStateOf(0L)

    private fun viewSpan(): Long {
        val d = videoDuration()
        return if (zoomSpan <= 0) d else zoomSpan.coerceIn(MIN_SPAN, d)
    }

    private fun viewStart(): Long = zoomStart.coerceIn(0L, maxOf(0L, videoDuration() - viewSpan()))

    /** A video time's x on a timeline [w] wide. */
    /** A ruler label: minutes and seconds, with tenths when labels are under a second apart. */
    private fun rulerTime(ms: Long, every: Long): String {
        val base = ReplayHud.time(ms)
        return if (every >= 1000) base else base + "." + (ms % 1000) / 100
    }

    private fun px(ms: Long, w: Float): Float = w * (ms - viewStart()) / viewSpan()

    /** The video time at x on a timeline [w] wide. */
    private fun msAt(x: Float, w: Float): Long = viewStart() + (x / w * viewSpan()).toLong()

    /** The freeze frame under [p] in the video lane (its hold block), or null. */
    private fun freezeAt(p: Offset, w: Float, replayAt: Long): io.github.thexykril.reizo.core.timeline.SpeedCurve.Point? {
        val sq = ReplayEditor.sequence()
        for (ci in 0 until sq.size()) {
            for (hp in sq.clip(ci).speed().holds()) {
                val v0 = sq.toVideo(hp.replayMs())
                if (v0 < 0) continue
                val x0 = xOfVideo(v0, w) - 4f * lastDensity
                val x1 = maxOf(xOfVideo(v0 + hp.holdMs(), w), x0 + 8f * lastDensity)
                if (p.x in x0..x1) return hp
            }
        }
        return ReplayEditor.freezeNear(replayAt, 0)
    }

    /**
     * Adds a freeze frame at a replay time (ADR 0039): two seconds, zoomed in 1.5 times on the
     * recording player when they are in the picture (else the middle), highlighted.
     */
    private fun addFreeze(replayAt: Long) {
        val mc = Minecraft.getInstance()
        val recorded = io.github.thexykril.reizo.fabric.playback.PathAim.target(CameraKeyframe.AIM_RECORDED)
        val aspect = mc.window.screenWidth / maxOf(1f, mc.window.screenHeight.toFloat())
        val seen = recorded != null && recorded != mc.getCameraEntity() &&
            io.github.thexykril.reizo.fabric.ui.VideoOverlay.pinPoint(CameraKeyframe.AIM_RECORDED, aspect) != null
        val hold = io.github.thexykril.reizo.core.timeline.SpeedCurve.Hold(2000, 1.5f, true, if (seen) CameraKeyframe.AIM_RECORDED else null)
        if (ReplayEditor.setFreeze(replayAt, hold)) {
            RecorderKeys.status(mc, Component.translatable("reizo.freeze.added"))
        }
    }

    /** The camera shake that starts under [p] in the markers lane, or null. */
    private fun shakeAt(p: Offset, w: Float): ShakeHit? {
        val reach = 6f * lastDensity
        return ReplayEditor.shakes().minByOrNull { kotlin.math.abs(xOfVideo(toVideo(it.timeMs()), w) - p.x) }
            ?.takeIf { toVideo(it.timeMs()) >= 0 && kotlin.math.abs(xOfVideo(toVideo(it.timeMs()), w) - p.x) <= reach }
    }

    private fun xOfVideo(videoMs: Long, w: Float): Float = ((videoMs - viewStart()).toFloat() / viewSpan()) * w

    /** Zooms by [factor] (below 1 zooms in) keeping the time at [anchorX] in place. */
    private fun zoom(factor: Double, anchorX: Float, w: Float) {
        val d = videoDuration()
        val anchor = msAt(anchorX, w)
        val span = (viewSpan() * factor).toLong().coerceIn(MIN_SPAN, d)
        zoomSpan = if (span >= d) 0L else span
        zoomStart = (anchor - (anchorX / w * span).toLong()).coerceIn(0L, maxOf(0L, d - span))
    }

    /** Moves the visible span by [dx] pixels. */
    private fun pan(dx: Float, w: Float) {
        zoomStart = (viewStart() + (dx / w * viewSpan()).toLong()).coerceIn(0L, maxOf(0L, videoDuration() - viewSpan()))
    }

    /** The visible span, for tests. */
    fun visibleRange(): LongArray = longArrayOf(viewStart(), viewStart() + viewSpan())

    /** Where the timeline canvas is, in window pixels; for tests. */
    private var timelineBounds = Rect.Zero

    /** The timeline canvas's bounds and density, for test messages. */
    fun timelineArea(): String = "$timelineBounds at density $lastDensity"

    /** The selected keyframe times; for tests. */
    fun selectedTimes(): Set<Long> = selection.toSet()

    /**
     * The centre of a camera keyframe in window pixels, or null when it is not on the timeline; for
     * tests. Follows the layout in [Timeline].
     */
    fun keyframePoint(timeMs: Long): DoubleArray? = lanePoint(timeMs, Lane.CAMERA)

    /** The centre of a World-lane (world or settings) keyframe in window pixels, or null; for tests. */
    fun worldKeyPoint(timeMs: Long): DoubleArray? = lanePoint(timeMs, Lane.WORLD)

    /** Where the Speed lane shows replay time [timeMs], in screen units; for tests. */
    fun speedKeyPoint(timeMs: Long): DoubleArray? = lanePoint(timeMs, Lane.SPEED)

    /** The selected speed keyframe (replay time), or -1; for tests. */
    fun selectedSpeedKey(): Long = selectedSpeed

    private fun lanePoint(timeMs: Long, lane: Lane): DoubleArray? {
        val b = timelineBounds
        val v = toVideo(timeMs)
        if (b.width <= 0f || v < 0) return null
        val band = bands(b.height, lastDensity)[lane] ?: return null
        val x = b.left + px(v, b.width)
        // A key scrolled out of the zoomed view has no point on screen.
        if (x < b.left || x > b.right) return null
        return doubleArrayOf(x.toDouble(), (b.top + band.mid).toDouble())
    }

    private var lastDensity = 1f

    /** How near (in pixels) a click must be to pick a keyframe, at the density last drawn. */
    private fun hitPx(): Float = 7 * lastDensity

    /** The look keyframe times now (the pointer handlers outlive a composition). */
    private fun currentLookKeys(): List<Long> = ReplayEditor.effects().keyframes().map { it.timeMs() }

    /** A point on the ruler at a replay time, in window pixels, or null; for tests. */
    fun rulerPoint(timeMs: Long): DoubleArray? {
        val b = timelineBounds
        val v = toVideo(timeMs)
        if (b.width <= 0f || v < 0) return null
        return doubleArrayOf((b.left + px(v, b.width)).toDouble(), (b.top + RULER.value * lastDensity / 2).toDouble())
    }

    /**
     * A point on a clip in window pixels, for tests: at [fraction] of its width (0 = its start
     * edge, 1 = its end edge), or null without clips.
     */
    fun clipPoint(index: Int, fraction: Double): DoubleArray? {
        val b = timelineBounds
        val seq = ReplayEditor.sequence()
        if (b.width <= 0f || seq.isEmpty || index !in 0 until seq.size()) return null
        val band = bands(b.height, lastDensity)[Lane.VIDEO] ?: return null
        val a = b.left + px(seq.startOf(index), b.width)
        val e = b.left + px(seq.startOf(index) + seq.clip(index).videoMs(), b.width)
        // Below the transition badges, which sit in the top part of the lane.
        return doubleArrayOf(a + (e - a) * fraction, (b.top + band.top + band.height * 0.72f).toDouble())
    }

    /** A point on a title block in window pixels, or null; for tests. */
    fun titlePoint(index: Int, fraction: Double): DoubleArray? {
        val b = timelineBounds
        val items = ReplayEditor.titles()
        if (b.width <= 0f || index !in items.indices) return null
        val band = bands(b.height, lastDensity)[Lane.TITLES] ?: return null
        val a = b.left + px(items[index].startMs(), b.width)
        val e = b.left + px(items[index].endMs(), b.width)
        return doubleArrayOf(a + (e - a) * fraction, (b.top + band.mid).toDouble())
    }

    /** The centre of the transition badge on the cut into clip [index], or null; for tests. */
    fun transitionPoint(index: Int): DoubleArray? {
        val b = timelineBounds
        val seq = ReplayEditor.sequence()
        if (b.width <= 0f || index <= 0 || index >= seq.size()) return null
        val band = bands(b.height, lastDensity)[Lane.VIDEO] ?: return null
        return doubleArrayOf((b.left + px(seq.startOf(index), b.width)).toDouble(), (b.top + band.top + band.height * 0.2f).toDouble())
    }

    /** The selected clip; for tests. */
    fun selectedClip(): Int = selectedClip

    /** Pixels per layout unit the timeline last drew at; for tests. */
    fun uiDensity(): Double = lastDensity.toDouble()

    /** For tests: how far the floating transport would have to scroll to show all of it (px). */
    private var transportOverflowPx = 0

    /**
     * For tests: the viewer's share of the window's area, how many px the floating transport
     * overflows by, and the editor's width in dp.
     */
    fun layoutReport(): DoubleArray {
        val mc = Minecraft.getInstance()
        val w = mc.window.screenWidth.toDouble().coerceAtLeast(1.0)
        val h = mc.window.screenHeight.toDouble().coerceAtLeast(1.0)
        val share = viewBounds.width * viewBounds.height / (w * h)
        return doubleArrayOf(share, transportOverflowPx.toDouble(), w / lastDensity.coerceAtLeast(0.01f))
    }

    private fun toVideo(ms: Long): Long = ReplayEditor.sequence().let { if (it.isEmpty) ms else it.toVideo(ms) }

    /** The timeline's lanes, top to bottom, with their share of the height. */
    private enum class Lane(val weight: Float, val key: String, val glyph: Glyph) {
        MARKERS(0.55f, "reizo.timeline.lane.markers", Glyph.FLAG),
        VIDEO(1.8f, "reizo.timeline.video", Glyph.FILM),
        TITLES(0.95f, "reizo.timeline.lane.titles", Glyph.TEXT),
        SHOTS(1.0f, "reizo.timeline.lane.shots", Glyph.CAMERA),
        CAMERA(0.9f, "reizo.timeline.lane.path", Glyph.KEYFRAME),
        LOOK(0.75f, "reizo.timeline.lane.look", Glyph.LOOK),
        WORLD(0.75f, "reizo.timeline.lane.world", Glyph.WORLD),
        SPEED(0.9f, "reizo.timeline.lane.speed", Glyph.CLOCK),
        MUSIC(1.1f, "reizo.timeline.music", Glyph.MUSIC),
    }

    /** One lane's top and height on a canvas, in pixels. */
    private data class Band(val top: Float, val height: Float) {
        val bottom get() = top + height
        val mid get() = top + height / 2
        fun contains(y: Float) = y >= top && y < bottom
    }

    /** Where each lane sits on a canvas [h] pixels tall; matches [TrackLabels]. */
    private fun bands(h: Float, density: Float): Map<Lane, Band> {
        val ruler = RULER.value * density
        val gap = LANE_GAP.value * density
        val lanes = Lane.entries
        val total = lanes.sumOf { it.weight.toDouble() }.toFloat()
        val avail = maxOf(1f, h - ruler - gap * lanes.size)
        var y = ruler + gap
        val out = LinkedHashMap<Lane, Band>()
        for (lane in lanes) {
            val lh = avail * lane.weight / total
            out[lane] = Band(y, lh)
            y += lh + gap
        }
        return out
    }

    /** The lane at a canvas y, or null over the ruler. */
    private fun laneAt(y: Float, h: Float, density: Float): Lane? =
        bands(h, density).entries.firstOrNull { y >= it.value.top - LANE_GAP.value * density / 2 && y < it.value.bottom + LANE_GAP.value * density / 2 }?.key

    /** Whether drags snap to edges, the playhead and markers. */
    private var snapping by mutableStateOf(true)

    /** Where a drag would snap: the playhead, markers, clip, title and music edges (video ms). */
    private fun snapTargets(skipTitle: Int = -1, skipMusic: Int = -1): List<Long> {
        val out = ArrayList<Long>()
        val head = toVideo(ReplayPlayback.current()?.replayTimeMs() ?: 0L)
        if (head >= 0) out += head
        ReplayPlayback.metadata()?.markers?.forEach { val v = toVideo(it.timeMs.toLong()); if (v >= 0) out += v }
        val seq = ReplayEditor.sequence()
        for (i in 0 until seq.size()) {
            out += seq.startOf(i)
            out += seq.startOf(i) + seq.clip(i).videoMs()
        }
        ReplayEditor.titles().forEachIndexed { i, tt -> if (i != skipTitle) { out += tt.startMs(); out += tt.endMs() } }
        ReplayEditor.music().forEachIndexed { i, m -> if (i != skipMusic) { out += m.startMs(); out += m.startMs() + playedMs(m) } }
        // The music's beats (ADR 0033), unless the music itself is being moved.
        if (skipMusic < 0) ReplayEditor.musicBeats().forEach { out += it }
        out += 0L
        out += videoDuration()
        return out
    }

    /** [ms] moved onto the nearest snap target within a few pixels, when snapping is on. */
    private fun snap(ms: Long, w: Float, density: Float, targets: List<Long>): Long {
        if (!snapping || Minecraft.getInstance().hasAltDown()) return ms
        val reach = SNAP.value * density / w * viewSpan()
        val best = targets.minByOrNull { kotlin.math.abs(it - ms) } ?: return ms
        return if (kotlin.math.abs(best - ms) <= reach) best else ms
    }

    /** The selected title (index), or -1. */
    private var selectedTitle by mutableIntStateOf(-1)

    /** The selected look or world keyframe (replay time), or -1. */
    private var selectedLook by mutableLongStateOf(-1L)
    private var selectedWorld by mutableLongStateOf(-1L)

    /** The selected speed keyframe (replay time), or -1 (ADR 0043). */
    private var selectedSpeed by mutableLongStateOf(-1L)

    /** Adds a speed keyframe at the playhead at the speed there, and selects it. */
    private fun addSpeedKey() {
        val now = ReplayPlayback.current()?.replayTimeMs() ?: return
        val curve = ReplayEditor.speed()
        if (curve.points().none { it.replayMs() == now }) {
            ReplayEditor.setSpeed(curve.with(io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(now, curve.speedAt(now.toDouble()))), true)
        }
        selectOnly(speed = now)
    }

    /** The speed keyframes when a drag of one started (the timeline's video times follow them). */
    private var speedDragCurve = io.github.thexykril.reizo.core.timeline.SpeedCurve.NORMAL
    private var speedDragStartY = 0f
    private var speedDragStartLevel = 0f

    /** A dragged speed onto a round one (0.25x, 1x, 2x...) when close, unless Alt is held. */
    private fun snapSpeed(v: Double): Double {
        if (Minecraft.getInstance().hasAltDown()) return v
        val round = listOf(0.05, 0.1, 0.2, 0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0, 4.0, 5.0, 8.0, 10.0, 20.0, 30.0, 50.0)
        val best = round.minByOrNull { kotlin.math.abs(log2(it) - log2(v)) }!!
        return if (kotlin.math.abs(log2(best) - log2(v)) < 0.08) best else v
    }

    /** Speed keyframe times (replay). */
    private fun speedKeys(): List<Long> = ReplayEditor.speed().points().map { it.replayMs() }

    /** Removes the speed keyframe at [key] (replay time), keeping a freeze frame there. */
    private fun deleteSpeedKey(key: Long, record: Boolean = true) {
        ReplayEditor.setSpeed(ReplayEditor.speed().without(key), record)
    }

    /** Where a speed sits in the Speed lane: 0 at the bottom (0.05x) to 1 at the top (50x), 1x in between. */
    private fun speedLevel(speed: Double): Float =
        ((log2(speed) - SPEED_LOG_MIN) / (SPEED_LOG_MAX - SPEED_LOG_MIN)).toFloat().coerceIn(0f, 1f)

    /** The speed at a height in the Speed lane; the inverse of [speedLevel]. */
    private fun speedOfLevel(level: Float): Double =
        Math.pow(2.0, SPEED_LOG_MIN + (SPEED_LOG_MAX - SPEED_LOG_MIN) * level.coerceIn(0f, 1f).toDouble())

    /** The selected title; for tests. */
    fun selectedTitle(): Int = selectedTitle

    /** Where the title colour picker's swatch is, in window pixels. */
    private var colorSwatchBounds = Rect.Zero

    /** The centre of the title colour picker's swatch in window pixels, or null; for tests. */
    fun colorSwatchPoint(): DoubleArray? =
        if (colorSwatchBounds.width <= 0f) null
        else doubleArrayOf(colorSwatchBounds.center.x.toDouble(), colorSwatchBounds.center.y.toDouble())

    /** Selects a clip, title or shot (or nothing, with no arguments) as a click would; for tests. */
    fun selectForTests(clip: Int = -1, title: Int = -1, shot: Int = -1) {
        selectOnly(clip = clip, title = title, shot = shot)
        version++
    }

    /** Selects one thing on the timeline and clears the rest of the selection. */
    private fun selectOnly(clip: Int = -1, title: Int = -1, music: Int = -1, look: Long = -1, world: Long = -1, shot: Int = -1, speed: Long = -1) {
        // A field that leaves the screen may not report losing focus.
        typing = false
        selectedShot = shot
        if (shot >= 0) {
            selection.clear()
            tab = Tab.PROPERTIES
        }
        selectedClip = clip
        selectedTitle = title
        selectedMusic = music
        selectedLook = look
        selectedWorld = world
        selectedSpeed = speed
        if (clip >= 0 || title >= 0 || music >= 0 || look >= 0 || world >= 0 || speed >= 0) selection.clear()
        if (speed >= 0) folded["speed"] = false
        when {
            title >= 0 -> tab = Tab.PROPERTIES
            music >= 0 -> tab = Tab.MEDIA
            clip >= 0 || look >= 0 || world >= 0 || speed >= 0 -> tab = Tab.PROPERTIES
        }
    }

    /** The selected shot on the camera track, or -1. */
    private var selectedShot by mutableIntStateOf(-1)

    fun selectedShot(): Int = selectedShot

    /** A shot's name on the track and in menus: "Path", "Follow · Steve", "POV · Alex". */
    private fun shotLabel(shot: CameraShot): String = when (shot.kind()) {
        CameraShot.Kind.PATH -> t("reizo.shot.path")
        CameraShot.Kind.FOLLOW -> t("reizo.shot.follow", shotName(shot))
        CameraShot.Kind.POV -> t("reizo.shot.pov", shotName(shot))
    }

    private fun shotName(shot: CameraShot): String =
        shot.targetName().ifEmpty { ReplayPlayback.metadata()?.localPlayerName?.takeIf { it.isNotEmpty() } ?: t("reizo.player.recorded") }

    /**
     * Where a shot shows on the video timeline: one piece per clip it overlaps (replay time mapped
     * to video time), or the shot itself when there are no clips.
     */
    private fun shotPieces(shot: CameraShot): List<Pair<Long, Long>> {
        val seq = ReplayEditor.sequence()
        if (seq.isEmpty) return listOf(shot.startMs() to shot.endMs())
        val out = ArrayList<Pair<Long, Long>>(2)
        for (i in 0 until seq.size()) {
            val c = seq.clip(i)
            val a = maxOf(shot.startMs(), c.inMs())
            val e = minOf(shot.endMs(), c.outMs())
            if (e > a) out.add(seq.startOf(i) + (a - c.inMs()) to seq.startOf(i) + (e - c.inMs()))
        }
        return out
    }

    /** The players a shot can film now: the recorded player first, then everyone else in view. */
    private fun shotPlayers(): List<net.minecraft.world.entity.player.Player> {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return emptyList()
        return level.players().filter { it != mc.player && !it.isSpectator }
            .sortedWith(compareBy({ !io.github.thexykril.reizo.fabric.playback.ReplayCamera.isRecordedPlayer(mc, it) }, { it.name.string.lowercase() }))
    }

    /**
     * Adds a shot at the playhead that films what the viewer shows now: the player the live camera
     * follows or looks through, else the camera path.
     */
    private fun addShotFromView() {
        val mc = Minecraft.getInstance()
        val server = ReplayPlayback.current() ?: return
        val live = io.github.thexykril.reizo.fabric.playback.ReplayCamera.currentTarget(mc)
        val kind = when (io.github.thexykril.reizo.fabric.playback.ReplayCamera.mode()) {
            io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.FOLLOW -> CameraShot.Kind.FOLLOW
            io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.POV -> CameraShot.Kind.POV
            else -> CameraShot.Kind.PATH
        }
        addShot(kind, if (kind == CameraShot.Kind.PATH) null else live, server.replayTimeMs())
    }

    private fun addShot(kind: CameraShot.Kind, player: net.minecraft.world.entity.Entity?, replayMs: Long) {
        val mc = Minecraft.getInstance()
        val shot = PlayerActions.addShotAt(mc, replayMs.coerceIn(0L, replayDuration()), replayDuration(), player, kind) ?: return
        selectOnly(shot = ReplayEditor.shots().shots().indexOf(shot))
        version++
    }

    /** Films shot [i] another way, keeping its time. */
    private fun setShotCamera(i: Int, kind: CameraShot.Kind, player: net.minecraft.world.entity.Entity?) {
        val track = ReplayEditor.shots()
        if (i !in track.shots().indices) return
        val mc = Minecraft.getInstance()
        val who = if (player == null || kind == CameraShot.Kind.PATH) null else PlayerActions.targetOf(mc, player)
        val name = if (player == null || kind == CameraShot.Kind.PATH) "" else PlayerActions.name(player)
        val cur = track.get(i)
        val next = if (player == null && kind != CameraShot.Kind.PATH) cur.withCamera(kind, cur.target(), cur.targetName())
            else cur.withCamera(kind, who?.toString() ?: "", name)
        ReplayEditor.setShots(track.replace(i, next), true)
        version++
    }

    /** Glides into shot [i] over [ms] (0 cuts straight in), ADR 0026. */
    private fun setShotSmoothOut(i: Int, ms: Long) {
        val track = ReplayEditor.shots()
        if (i !in track.shots().indices) return
        ReplayEditor.setShots(track.replace(i, track.get(i).withSmoothOut(ms)), true)
        version++
    }

    /** When a follow setting last changed, so that one slider drag is one undo step. */
    private var lastFollowEdit = 0L

    /** Frames follow shot [i] with [style]; [record] starts a new undo step. */
    private fun setShotFollow(i: Int, style: io.github.thexykril.reizo.core.camera.FollowStyle, record: Boolean) {
        val track = ReplayEditor.shots()
        if (i !in track.shots().indices) return
        ReplayEditor.setShots(track.replace(i, track.get(i).withFollow(style)), record)
        if (!record) ReplayEditor.changed()
        version++
    }

    /**
     * How a follow camera frames its player (ADR 0028): a framing preset, then distance, height,
     * smoothness, angle (orbit speed for Orbit) and hand-held shake. [set] gets the new style and
     * whether it starts a new undo step (a click, or the first step of a slider drag).
     */
    @Composable
    private fun FollowControls(style: io.github.thexykril.reizo.core.camera.FollowStyle, set: (io.github.thexykril.reizo.core.camera.FollowStyle, Boolean) -> Unit) {
        ChoiceRow(t("reizo.follow.framing"), Framing.entries.toList(), style.framing(), { t("reizo.follow.framing." + it.name.lowercase()) }) { f ->
            // A new framing starts from the distances that suit it, keeping the shake.
            set(io.github.thexykril.reizo.core.camera.FollowStyle.of(f).withShake(style.shake()), true)
        }
        fun drag(next: io.github.thexykril.reizo.core.camera.FollowStyle) {
            val now = System.currentTimeMillis()
            val record = now - lastFollowEdit > 600
            lastFollowEdit = now
            set(next, record)
        }
        FollowSlider("reizo.follow.distance", style.distance().toFloat(), 1f, 16f, "%.1f") { drag(style.withDistance(it.toDouble())) }
        FollowSlider("reizo.follow.height", style.height().toFloat(), -2f, 12f, "%.1f") { drag(style.withHeight(it.toDouble())) }
        if (style.framing() == Framing.ORBIT) {
            FollowSlider("reizo.follow.orbit_speed", style.angle().toFloat(), -90f, 90f, "%.0f°") { drag(style.withAngle(it.toDouble())) }
        } else {
            FollowSlider("reizo.follow.angle", style.angle().toFloat(), -180f, 180f, "%.0f°") { drag(style.withAngle(it.toDouble())) }
        }
        More("follow:more") {
            FollowSlider("reizo.follow.smoothness", style.smoothness().toFloat(), 0.05f, 2f, "%.2f") { drag(style.withSmoothness(it.toDouble())) }
            FollowSlider("reizo.follow.shake", style.shake().toFloat(), 0f, 1f, "%.2f") { drag(style.withShake(it.toDouble())) }
        }
    }

    @Composable
    private fun FollowSlider(key: String, value: Float, min: Float, max: Float, format: String, set: (Float) -> Unit) {
        SliderRow(t(key), value, min, max, format.format(value)) { set(it) }
    }

    /** A shot: how it films, whom, and its time. [selected] is false for the shot under the playhead. */
    @Composable
    private fun ShotGroup(i: Int, shot: CameraShot, selected: Boolean) {
        version.let { } // edits are not Compose state
        InspectorSection(
            title = t("reizo.shot.section"),
            glyph = Glyph.CAMERA,
            open = selected || isOpen("shot"),
            onToggle = { if (!selected) toggleFold("shot") },
            help = t("reizo.shot.help"),
            subtitle = if (selected) null else t("reizo.panel.under_playhead"),
            actions = if (selected) ({
                SelectionActions({ ReplayEditor.setShots(ReplayEditor.shots().remove(i), true); selectOnly(); version++ })
            }) else null,
        ) {
            ChoiceRow(t("reizo.panel.camera"), CameraShot.Kind.entries.toList(), shot.kind(), { t("reizo.shot.kind." + it.name.lowercase()) }) { k ->
                setShotCamera(i, k, null)
            }
            if (shot.kind() != CameraShot.Kind.PATH) {
                val mc = Minecraft.getInstance()
                val players = shotPlayers().take(16)
                if (players.isEmpty()) {
                    Hint(t("reizo.shot.no_players"))
                } else {
                    val chosen = players.firstOrNull { (PlayerActions.targetOf(mc, it)?.toString() ?: "") == shot.target() }
                    PropRow(t("reizo.shot.player")) {
                        Select<net.minecraft.world.entity.player.Player?>(
                            selected = chosen,
                            options = players,
                            onSelect = { p -> if (p != null) setShotCamera(i, shot.kind(), p) },
                            modifier = Modifier.weight(1f),
                            label = { p -> p?.name?.string ?: t("reizo.panel.pick_player") },
                            placeholder = t("reizo.panel.pick_player"),
                            size = ControlSize.Compact,
                        )
                    }
                }
            } else if (ReplayEditor.path().isEmpty) {
                Hint(t("reizo.shot.path_empty"))
            }
            if (shot.kind() == CameraShot.Kind.FOLLOW) {
                SubHeading(t("reizo.follow.framing"))
                FollowControls(shot.follow()) { style, record -> setShotFollow(i, style, record) }
            }
            SubHeading(t("reizo.panel.timing"))
            ValueRow(t("reizo.shot.from"), ReplayHud.time(maxOf(0L, toVideo(shot.startMs()))))
            ValueRow(t("reizo.clip.length"), ReplayHud.time(shot.lengthMs()))
            ChoiceRow(
                t("reizo.panel.hand_over"),
                SMOOTH_STEPS,
                SMOOTH_STEPS.minBy { kotlin.math.abs(it - shot.smoothOutMs()) },
                { smoothName(it) },
            ) { ms -> setShotSmoothOut(i, ms) }
        }
    }

    /** Adds a title of [preset] at a video time, selects it and shows its settings. */
    fun addTitle(preset: io.github.thexykril.reizo.core.timeline.Title.Preset, videoMs: Long) {
        val start = videoMs.coerceIn(0L, maxOf(0L, videoDuration() - 500))
        val length = minOf(3000L, maxOf(500L, videoDuration() - start))
        var title = preset.make(t("reizo.title.default_text"), start, length)
        if (preset == io.github.thexykril.reizo.core.timeline.Title.Preset.NAME_TAG) {
            // A name tag over the recorded player, with their name.
            val mc = Minecraft.getInstance()
            val who = io.github.thexykril.reizo.fabric.playback.ReplayCamera.find(mc, null)
            title = title.withPin(io.github.thexykril.reizo.core.timeline.Title.PIN_RECORDED)
            if (who != null) title = title.withWords(who.name.string)
        }
        ReplayEditor.setTitles(ReplayEditor.titles() + title, true)
        selectOnly(title = ReplayEditor.titles().size - 1)
        version++
    }

    private fun editTitle(i: Int, record: Boolean = false, change: (io.github.thexykril.reizo.core.timeline.Title) -> io.github.thexykril.reizo.core.timeline.Title) {
        val items = ReplayEditor.titles()
        if (i !in items.indices) return
        val now = System.currentTimeMillis()
        if (record || now - lastTitleEdit > 700) ReplayEditor.recordUndo()
        lastTitleEdit = now
        ReplayEditor.setTitles(items.toMutableList().also { it[i] = change(it[i]) }, false)
        ReplayEditor.changed()
        version++
    }

    private var lastTitleEdit = 0L

    private fun deleteTitle(i: Int) {
        val items = ReplayEditor.titles()
        if (i !in items.indices) return
        ReplayEditor.setTitles(items.filterIndexed { j, _ -> j != i }, true)
        selectedTitle = -1
        version++
    }

    private fun duplicateTitle(i: Int) {
        val items = ReplayEditor.titles()
        if (i !in items.indices) return
        val src = items[i]
        val copy = src.withTiming(minOf(src.endMs(), maxOf(0L, videoDuration() - src.lengthMs())), src.lengthMs())
        ReplayEditor.setTitles(items + copy, true)
        selectOnly(title = ReplayEditor.titles().size - 1)
        version++
    }

    /** Moves the look keyframe at [from] to [to] (replay times). */
    private fun moveLook(from: Long, to: Long): Boolean {
        val track = ReplayEditor.effects()
        if (from == to || track.keyframes().any { it.timeMs() == to }) return false
        val k = track.keyframes().firstOrNull { it.timeMs() == from } ?: return false
        track.remove(from)
        track.put(to, k.grade())
        return true
    }

    /** Keyframed settings shown in the World lane: weather, time and every other setting, but not entity hiding. */
    private fun laneSettingIds(): List<String> =
        ReplayEditor.settings().properties().filter { !it.startsWith(ReplayEntityHider.PREFIX) }

    /** Moves the World-lane keyframes at [from] to [to] (replay times). */
    private fun moveWorld(from: Long, to: Long): Boolean {
        if (from == to) return false
        val tracks = ReplayEditor.settings()
        var moved = false
        for (id in laneSettingIds()) {
            val k = tracks.keyframes(id).firstOrNull { it.timeMs() == from } ?: continue
            if (tracks.keyframes(id).any { it.timeMs() == to }) continue
            tracks.remove(id, from)
            tracks.put(id, k.kind(), to, k.value())
            moved = true
        }
        return moved
    }

    /** World-lane keyframe times (replay), any world or settings value. */
    private fun worldKeys(): List<Long> =
        laneSettingIds().flatMap { id -> ReplayEditor.settings().keyframes(id).map { it.timeMs() } }.distinct().sorted()

    /** Removes every World-lane keyframe at [key] (replay time). */
    private fun deleteWorldKey(key: Long) {
        for (id in laneSettingIds()) ReplayEditor.settings().remove(id, key)
        ReplayEditor.settingsChanged()
    }

    /** Removes the look keyframe at [key] (replay time). */
    private fun deleteLookKey(key: Long) {
        ReplayEditor.effects().remove(key)
        ReplayEditor.effectsChanged()
    }

    private fun deleteSelected(): Boolean {
        when {
            selection.isNotEmpty() -> deleteKeyframes()
            selectedShot in ReplayEditor.shots().shots().indices -> {
                ReplayEditor.setShots(ReplayEditor.shots().remove(selectedShot), true)
                selectedShot = -1
            }
            selectedTitle >= 0 -> deleteTitle(selectedTitle)
            selectedMusic >= 0 -> {
                ReplayEditor.setMusic(ReplayEditor.music().filterIndexed { j, _ -> j != selectedMusic }, true)
                selectedMusic = -1
            }
            selectedLook >= 0 -> {
                ReplayEditor.recordUndo()
                deleteLookKey(selectedLook)
                selectedLook = -1
            }
            selectedWorld >= 0 -> {
                ReplayEditor.recordUndo()
                deleteWorldKey(selectedWorld)
                selectedWorld = -1
            }
            selectedSpeed >= 0 -> {
                deleteSpeedKey(selectedSpeed)
                selectedSpeed = -1
            }
            selectedClip >= 0 -> deleteClip()
            else -> return false
        }
        version++
        return true
    }

    /** Video time of a transition badge's centre for the cut into clip [i]. */
    private fun transitionSpan(i: Int): Pair<Long, Long>? {
        val seq = ReplayEditor.sequence()
        if (i <= 0 || i >= seq.size()) return null
        val tr = seq.transitionInto(i)
        val cut = seq.startOf(i)
        if (tr.isCut()) return cut to cut
        return if (tr.kind().isDip()) (cut - tr.durationMs() / 2) to (cut + tr.durationMs() / 2) else cut to (cut + tr.durationMs())
    }

    /** Sets the transition into clip [i], keeping its length when only the kind changes. */
    private fun setTransition(i: Int, kind: io.github.thexykril.reizo.core.timeline.Transition.Kind) {
        val old = ReplayEditor.sequence().transitionInto(i)
        val next = io.github.thexykril.reizo.core.timeline.Transition(kind, if (old.isCut()) io.github.thexykril.reizo.core.timeline.Transition.DEFAULT_MS else old.durationMs())
        if (ReplayEditor.setTransition(i, next)) version++
    }

    /** The clip whose start is nearest the playhead (for the toolbar's Transition button), or -1. */
    private fun cutNearPlayhead(videoNow: Long): Int {
        val seq = ReplayEditor.sequence()
        if (seq.size() < 2) return -1
        if (selectedClip > 0) return selectedClip
        return (1 until seq.size()).minByOrNull { kotlin.math.abs(seq.startOf(it) - videoNow) } ?: -1
    }

    /**
     * Ruler, markers, clips with their pictures and transitions, titles, camera, look and world
     * keyframes, and music, over video time (the clips in play order, or the whole replay without
     * clips). Click or drag empty space to seek; click a thing to select it; drag it to move it;
     * drag the ends of clips and titles to trim them. Drags snap to edges, the playhead and markers
     * (hold Alt to place freely).
     */
    @Composable
    private fun Timeline(now: Long, edited: () -> Unit, modifier: Modifier) {
        val theme = OneConfigTheme.current
        val accent = OneConfigTheme.accent
        val track = theme.componentBackground
        val line = theme.borderColor
        val text = theme.textColor
        val dim = theme.textColorSecondary
        val seq = ReplayEditor.sequence()
        val duration = videoDuration()
        val markerList = ReplayPlayback.metadata()?.markers ?: listOf()
        val keyframes = ReplayEditor.path().keyframes()
        val clips =
            if (seq.isEmpty) listOf(0L to duration)
            else seq.clips().indices.map { seq.startOf(it) to seq.startOf(it) + seq.clip(it).videoMs() }
        val head = toVideo(now).let { v -> if (v >= 0 && ReplayEditor.holdNow() != null) ReplayEditor.videoNow() else v }
        val music = ReplayEditor.music()
        val titles = ReplayEditor.titles()
        val lookKeys = ReplayEditor.effects().keyframes().map { it.timeMs() }
        val emptyHints = listOf(
            t("reizo.lane.empty.titles", EditorKeys.name(EditorKeys.title)),
            t("reizo.lane.empty.camera", EditorKeys.name(EditorKeys.keyframe)),
            t("reizo.lane.empty.look"),
            t("reizo.lane.empty.world"),
            t("reizo.lane.empty.music"),
        )
        val worldKeys = worldKeys()
        val measurer = rememberTextMeasurer()
        val labelStyle = OneConfigTheme.typography.caption.copy(color = dim)
        val clipLabel = OneConfigTheme.typography.caption.copy(color = Color.White)
        val density = LocalDensity.current
        val dp = density.density
        val hit = 7 * dp
        thumbsVersion.let { }
        hover.let { }

        fun keyframeAt(p: Offset, w: Float, h: Float): Long? {
            if (laneAt(p.y, h, lastDensity) != Lane.CAMERA) return null
            return ReplayEditor.path().keyframes().map { it.timeMs() to toVideo(it.timeMs()) }
                .filter { it.second >= 0 }
                .minByOrNull { kotlin.math.abs(px(it.second, w) - p.x) }
                ?.takeIf { kotlin.math.abs(px(it.second, w) - p.x) <= hitPx() }
                ?.first
        }

        fun keyAt(keys: List<Long>, p: Offset, w: Float): Long? =
            keys.map { it to toVideo(it) }.filter { it.second >= 0 }
                .minByOrNull { kotlin.math.abs(px(it.second, w) - p.x) }
                ?.takeIf { kotlin.math.abs(px(it.second, w) - p.x) <= hitPx() }?.first

        fun clipAt(p: Offset, w: Float, h: Float): Pair<Int, Drag>? {
            val sq = ReplayEditor.sequence()
            if (sq.isEmpty || laneAt(p.y, h, lastDensity) != Lane.VIDEO) return null
            for (i in 0 until sq.size()) {
                val a = px(sq.startOf(i), w)
                val b = px(sq.startOf(i) + sq.clip(i).videoMs(), w)
                if (p.x < a - hitPx() / 2 || p.x > b + hitPx() / 2) continue
                val edge = minOf(hitPx(), (b - a) / 4)
                return i to when {
                    p.x - a <= edge -> Drag.TRIM_IN
                    b - p.x <= edge -> Drag.TRIM_OUT
                    else -> Drag.CLIP
                }
            }
            return null
        }

        /** The cut whose transition badge is under a point (the clip it leads into), or -1. */
        fun transitionAt(p: Offset, w: Float, h: Float): Int {
            val sq = ReplayEditor.sequence()
            val band = bands(h, lastDensity)[Lane.VIDEO] ?: return -1
            if (sq.size() < 2 || p.y < band.top || p.y > band.top + band.height * 0.45f) return -1
            for (i in 1 until sq.size()) {
                val cx = px(sq.startOf(i), w)
                if (kotlin.math.abs(p.x - cx) <= 7 * lastDensity) return i
            }
            return -1
        }

        fun titleAt(p: Offset, w: Float, h: Float): Pair<Int, Drag>? {
            if (laneAt(p.y, h, lastDensity) != Lane.TITLES) return null
            val items = ReplayEditor.titles()
            for (i in items.indices.reversed()) {
                val a = px(items[i].startMs(), w)
                val b = px(items[i].endMs(), w)
                if (p.x < a - hitPx() / 2 || p.x > b + hitPx() / 2) continue
                val edge = minOf(hitPx(), (b - a) / 4)
                return i to when {
                    p.x - a <= edge -> Drag.TITLE_IN
                    b - p.x <= edge -> Drag.TITLE_OUT
                    else -> Drag.TITLE
                }
            }
            return null
        }

        fun shotAt(p: Offset, w: Float, h: Float): Pair<Int, Drag>? {
            if (laneAt(p.y, h, lastDensity) != Lane.SHOTS) return null
            val items = ReplayEditor.shots().shots()
            for (i in items.indices.reversed()) {
                for ((va, ve) in shotPieces(items[i])) {
                    val a = px(va, w)
                    val b = px(ve, w)
                    if (p.x < a - hitPx() / 2 || p.x > b + hitPx() / 2) continue
                    val edge = minOf(hitPx(), (b - a) / 4)
                    return i to when {
                        p.x - a <= edge -> Drag.SHOT_IN
                        b - p.x <= edge -> Drag.SHOT_OUT
                        else -> Drag.SHOT
                    }
                }
            }
            return null
        }

        fun musicAt(p: Offset, w: Float, h: Float): Int? {
            if (laneAt(p.y, h, lastDensity) != Lane.MUSIC) return null
            val items = ReplayEditor.music()
            for (i in items.indices.reversed()) {
                val a = px(items[i].startMs(), w)
                val b = px(items[i].startMs() + playedMs(items[i]), w)
                if (p.x >= a - hitPx() / 2 && p.x <= maxOf(b, a + hitPx()) + hitPx() / 2) return i
            }
            return null
        }

        fun markerAt(p: Offset, w: Float, h: Float): Long? {
            if (laneAt(p.y, h, lastDensity) != Lane.MARKERS) return null
            return markerList.map { it.timeMs.toLong() }.filter { toVideo(it) >= 0 }
                .minByOrNull { kotlin.math.abs(px(toVideo(it), w) - p.x) }
                ?.takeIf { kotlin.math.abs(px(toVideo(it), w) - p.x) <= hitPx() * 1.5f }
        }

        fun seekAt(x: Float, w: Float) {
            ReplayEditor.seekVideo(msAt(x, w).coerceIn(0, videoDuration()))
        }

        lastDensity = dp
        Canvas(
            modifier
                .clipToBounds()
                .onGloballyPositioned { timelineBounds = it.boundsInWindow() }
                .pointerInput(Unit) {
                    // Remembers where a button went down (for the right-click menu) and the hover.
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            when (e.type) {
                                PointerEventType.Press -> {
                                    menuPoint = e.changes.first().position
                                    menuArea = Size(size.width.toFloat(), size.height.toFloat())
                                }
                                PointerEventType.Move -> hover = e.changes.first().position
                                PointerEventType.Exit -> hover = null
                                else -> {}
                            }
                        }
                    }
                }
                .contextMenu {
                    val p = menuPoint
                    val w = menuArea.width
                    val h = menuArea.height
                    val at = msAt(p.x, w).coerceIn(0, videoDuration())
                    fun item(label: String, shortcut: String? = null, enabled: Boolean = true, run: () -> Unit): MenuEntry =
                        MenuAction(label, { run(); version++ }, enabled = enabled, shortcutHint = shortcut)
                    val lane = laneAt(p.y, h, lastDensity)
                    val k = keyframeAt(p, w, h)
                    when {
                        lane == null || lane == Lane.MARKERS -> buildList {
                            add(item(t("reizo.menu_bar.seek_here")) { ReplayEditor.seekVideo(at) })
                            add(item(t("reizo.menu_bar.in_here")) { ReplayEditor.setRegion(true, toReplayTime(at)) })
                            add(item(t("reizo.menu_bar.out_here")) { ReplayEditor.setRegion(false, toReplayTime(at)) })
                            if (lane == Lane.MARKERS) {
                                // Camera shakes (ADR 0038): presets at a moment, from hits, on explosions.
                                add(MenuSeparator)
                                val hit = shakeAt(p, w)
                                if (hit == null) {
                                    for (kind in ShakeHit.Kind.entries) {
                                        add(item(t("reizo.shake.add." + kind.name.lowercase())) { ReplayEditor.addShake(ShakeHit.of(toReplayTime(at), kind)) })
                                    }
                                } else {
                                    for ((label, strength) in listOf("light" to 0.5f, "normal" to 1f, "strong" to 1.6f)) {
                                        add(item(t("reizo.shake.strength." + label), enabled = hit.strength() != strength) {
                                            ReplayEditor.setShakes(ReplayEditor.shakes().map { if (it == hit) ShakeHit(it.timeMs(), it.kind(), strength, it.durationMs()) else it }, true)
                                        })
                                    }
                                    if (hit.kind() == ShakeHit.Kind.FOOTSTEPS) {
                                        for (secs in listOf(2, 4, 8)) {
                                            add(item(t("reizo.shake.length", secs), enabled = hit.durationMs() != secs * 1000L) {
                                                ReplayEditor.setShakes(ReplayEditor.shakes().map { if (it == hit) ShakeHit(it.timeMs(), it.kind(), it.strength(), secs * 1000L) else it }, true)
                                            })
                                        }
                                    }
                                    add(item(t("reizo.menu_bar.delete")) { ReplayEditor.setShakes(ReplayEditor.shakes().filter { it != hit }, true) })
                                }
                                add(MenuSeparator)
                                add(item(t("reizo.shake.auto")) {
                                    val n = ReplayEditor.autoShakes()
                                    RecorderKeys.status(Minecraft.getInstance(), Component.translatable("reizo.shake.auto.done", n))
                                })
                                val boom = ReplayEditor.shakeOnExplosions()
                                add(item(t(if (boom) "reizo.shake.explosions.on" else "reizo.shake.explosions.off")) { ReplayEditor.setShakeOnExplosions(!boom) })
                            }
                        }
                        k != null -> {
                            if (k !in selection) {
                                selection.clear()
                                selection.add(k)
                            }
                            val key = ReplayEditor.path().keyframes().firstOrNull { it.timeMs() == k }
                            buildList {
                                add(item(t("reizo.inspector.goto")) { ReplayPlayback.seekTo(k) })
                                add(item(t("reizo.menu_bar.copy"), "Ctrl+C") { copyKeyframes() })
                                add(item(t("reizo.menu_bar.delete"), "Del") { deleteKeyframes() })
                                if (key != null) {
                                    add(MenuSeparator)
                                    for (c in CURVES) add(item(t("reizo.motion.curve." + c.name.lowercase()), enabled = key.curve() != c) { ReplayEditor.setKeyframeMotion(k, c, key.ease()) })
                                    add(MenuSeparator)
                                    for (e in EASES) add(item(t("reizo.motion.ease." + e.name.lowercase()), enabled = key.ease() != e) { ReplayEditor.setKeyframeMotion(k, key.curve(), e) })
                                }
                            }
                        }
                        lane == Lane.SHOTS -> {
                            val si = shotAt(p, w, h)?.first ?: -1
                            if (si >= 0) selectOnly(shot = si)
                            val replayAt = toReplayTime(at)
                            val players = shotPlayers()
                            buildList {
                                if (si < 0) {
                                    add(item(t("reizo.shot.add.path")) { addShot(CameraShot.Kind.PATH, null, replayAt) })
                                    for (pl in players.take(6)) {
                                        add(item(t("reizo.shot.add.follow", pl.name.string)) { addShot(CameraShot.Kind.FOLLOW, pl, replayAt) })
                                        add(item(t("reizo.shot.add.pov", pl.name.string)) { addShot(CameraShot.Kind.POV, pl, replayAt) })
                                    }
                                } else {
                                    val shot = ReplayEditor.shots().get(si)
                                    add(item(t("reizo.shot.kind.path"), enabled = shot.kind() != CameraShot.Kind.PATH) { setShotCamera(si, CameraShot.Kind.PATH, null) })
                                    for (pl in players.take(6)) {
                                        add(item(t("reizo.shot.add.follow", pl.name.string)) { setShotCamera(si, CameraShot.Kind.FOLLOW, pl) })
                                        add(item(t("reizo.shot.add.pov", pl.name.string)) { setShotCamera(si, CameraShot.Kind.POV, pl) })
                                    }
                                    add(MenuSeparator)
                                    add(item(t("reizo.menu_bar.split_here")) { ReplayEditor.setShots(ReplayEditor.shots().split(replayAt), true) })
                                    add(item(t("reizo.menu_bar.delete"), "Del") { ReplayEditor.setShots(ReplayEditor.shots().remove(si), true); selectOnly() })
                                }
                            }
                        }
                        lane == Lane.CAMERA -> listOf(
                            item(t("reizo.menu_bar.add_key"), "N") { ReplayEditor.addKeyframe(Minecraft.getInstance()) },
                            item(t("reizo.menu_bar.paste"), "Ctrl+V", clipboard.isNotEmpty()) { pasteKeyframes() },
                            item(t("reizo.menu_bar.select_all"), "Ctrl+A") { selectAllKeyframes() },
                            MenuSeparator,
                            item(t("reizo.inspector.smoothing", smoothingName())) { ReplayEditor.cycleSmoothing() },
                        )
                        lane == Lane.TITLES -> {
                            val ti = titleAt(p, w, h)?.first ?: -1
                            if (ti >= 0) selectOnly(title = ti)
                            buildList {
                                for (preset in io.github.thexykril.reizo.core.timeline.Title.Preset.entries) {
                                    add(item(t("reizo.title.add." + preset.name.lowercase()), if (preset == io.github.thexykril.reizo.core.timeline.Title.Preset.TITLE) "T" else null) { addTitle(preset, at) })
                                }
                                // Captions from the recording's chat (ADR 0040).
                                add(MenuSeparator)
                                for ((key, all) in listOf("reizo.captions.chat" to false, "reizo.captions.chat_all" to true)) {
                                    add(item(t(key)) {
                                        val n = ReplayEditor.captionsFromChat(all)
                                        RecorderKeys.status(Minecraft.getInstance(), if (n > 0) Component.translatable("reizo.captions.done", n) else Component.translatable("reizo.captions.none"))
                                    })
                                }
                                if (ti >= 0) {
                                    add(MenuSeparator)
                                    add(item(t("reizo.title.duplicate"), "Ctrl+D") { duplicateTitle(ti) })
                                    add(item(t("reizo.menu_bar.delete"), "Del") { deleteTitle(ti) })
                                }
                            }
                        }
                        lane == Lane.VIDEO -> {
                            val c = clipAt(p, w, h)
                            val clip = c?.first ?: -1
                            if (clip >= 0) selectOnly(clip = clip)
                            val sq = ReplayEditor.sequence()
                            buildList {
                                add(item(t("reizo.menu_bar.split_here"), "C") { splitAt(at) })
                                if (clip >= 0 && sq.size() > 1) {
                                    add(item(t("reizo.menu_bar.delete_clip"), "Del") { deleteClip() })
                                    add(item(t("reizo.menu_bar.clip_left"), enabled = clip > 0) { if (ReplayEditor.editClips({ it.move(clip, clip - 1) })) selectedClip = clip - 1 })
                                    add(item(t("reizo.menu_bar.clip_right"), enabled = clip + 1 < sq.size()) { if (ReplayEditor.editClips({ it.move(clip, clip + 1) })) selectedClip = clip + 1 })
                                }
                                if (clip > 0) {
                                    add(MenuSeparator)
                                    val cur = sq.transitionInto(clip).kind()
                                    for (kind in io.github.thexykril.reizo.core.timeline.Transition.Kind.entries) {
                                        add(item(t("reizo.transition.into", t("reizo.transition." + kind.name.lowercase())), enabled = kind != cur) { setTransition(clip, kind) })
                                    }
                                }
                                // Freeze frames (ADR 0039): hold the picture, zoom in, light the subject.
                                add(MenuSeparator)
                                val replayAt = toReplayTime(at)
                                val fz = freezeAt(p, w, replayAt)
                                if (fz == null) {
                                    add(item(t("reizo.freeze.add"), EditorKeys.name(EditorKeys.freeze).ifEmpty { null }) { addFreeze(replayAt) })
                                } else {
                                    val hold = fz.hold()!!
                                    fun put(h: io.github.thexykril.reizo.core.timeline.SpeedCurve.Hold?) { ReplayEditor.setFreeze(fz.replayMs(), h) }
                                    for (secs in listOf(1, 2, 3, 5)) {
                                        add(item(t("reizo.freeze.length", secs), enabled = hold.ms() != secs * 1000L) { put(hold.withMs(secs * 1000L)) })
                                    }
                                    for (z in listOf(1f, 1.5f, 2f, 3f)) {
                                        add(item(if (z == 1f) t("reizo.freeze.zoom.off") else t("reizo.freeze.zoom", if (z % 1f == 0f) z.toInt().toString() else z.toString()), enabled = hold.zoom() != z) {
                                            put(io.github.thexykril.reizo.core.timeline.SpeedCurve.Hold(hold.ms(), z, hold.highlight(), hold.target()))
                                        })
                                    }
                                    add(item(t(if (hold.highlight()) "reizo.freeze.highlight.on" else "reizo.freeze.highlight.off")) {
                                        put(io.github.thexykril.reizo.core.timeline.SpeedCurve.Hold(hold.ms(), hold.zoom(), !hold.highlight(), hold.target()))
                                    })
                                    add(item(t(if (hold.target() == null) "reizo.freeze.subject.centre" else "reizo.freeze.subject.player")) {
                                        put(io.github.thexykril.reizo.core.timeline.SpeedCurve.Hold(hold.ms(), hold.zoom(), hold.highlight(), if (hold.target() == null) CameraKeyframe.AIM_RECORDED else null))
                                    })
                                    add(item(t("reizo.freeze.remove")) { put(null) })
                                }
                                add(MenuSeparator)
                                // Auto-edit (ADR 0034): a first cut of the highlights, at a few lengths.
                                for (secs in listOf(30, 60, 120)) {
                                    add(item(t("reizo.auto_edit.length", if (secs < 60) "$secs s" else "${secs / 60} min")) { autoEdit(secs * 1000L) })
                                }
                                // Cut to the beat (ADR 0033): every cut onto the music's nearest beat.
                                add(item(t("reizo.beat.cut_to_beat"), enabled = sq.size() > 1 && ReplayEditor.musicBeats().isNotEmpty()) { ReplayEditor.cutToBeat() })
                                add(item(t("reizo.menu_bar.reset_clips"), enabled = !sq.isEmpty) { selectOnly(); ReplayEditor.clearClips() })
                            }
                        }
                        lane == Lane.LOOK || lane == Lane.WORLD -> {
                            val look = lane == Lane.LOOK
                            val key = keyAt(if (look) currentLookKeys() else worldKeys(), p, w)
                            if (key != null) { if (look) selectOnly(look = key) else selectOnly(world = key) }
                            buildList {
                                if (key != null) {
                                    add(item(t("reizo.inspector.goto")) { ReplayPlayback.seekTo(key) })
                                    add(item(t("reizo.menu_bar.delete"), "Del") {
                                        ReplayEditor.recordUndo()
                                        if (look) { deleteLookKey(key); selectedLook = -1 } else { deleteWorldKey(key); selectedWorld = -1 }
                                    })
                                    add(MenuSeparator)
                                }
                                add(item(t("reizo.menu_bar.seek_here")) { ReplayEditor.seekVideo(at) })
                            }
                        }
                        lane == Lane.SPEED -> {
                            val key = keyAt(speedKeys(), p, w)
                            if (key != null) selectOnly(speed = key)
                            buildList {
                                if (key != null) {
                                    add(item(t("reizo.inspector.goto")) { ReplayPlayback.seekTo(key) })
                                    add(item(t("reizo.menu_bar.delete"), "Del") { deleteSpeedKey(key); selectedSpeed = -1 })
                                    add(MenuSeparator)
                                }
                                add(item(t("reizo.speed.add_here")) {
                                    val r = toReplayTime(at)
                                    val c = ReplayEditor.speed()
                                    ReplayEditor.setSpeed(c.with(io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(r, c.speedAt(r.toDouble()))), true)
                                    selectOnly(speed = r)
                                })
                                add(item(t("reizo.menu_bar.seek_here")) { ReplayEditor.seekVideo(at) })
                            }
                        }
                        else -> listOf(item(t("reizo.menu_bar.seek_here")) { ReplayEditor.seekVideo(at) })
                    }
                }
                .pointerInput(Unit) {
                    // Wheel zooms around the cursor; with Shift (or a sideways wheel) it scrolls.
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.type != PointerEventType.Scroll) continue
                            val c = e.changes.first()
                            val d = c.scrollDelta
                            val w = size.width.toFloat()
                            val shift = Minecraft.getInstance().hasShiftDown()
                            if (shift || kotlin.math.abs(d.x) > kotlin.math.abs(d.y)) {
                                pan((if (shift) d.y else d.x) * w * 0.1f, w)
                            } else if (d.y != 0f) {
                                zoom(if (d.y > 0) 1.25 else 0.8, c.position.x, w)
                            }
                            c.consume()
                        }
                    }
                }
                .pointerInput(Unit) {
                    // Taps act at once; a second tap close by soon after is a double-click.
                    // (detectTapGestures' onDoubleTap would hold every single click back.)
                    var lastTapAt = 0L
                    var lastTapPos = Offset.Zero
                    detectTapGestures { p ->
                        val tapAt = System.currentTimeMillis()
                        val double = tapAt - lastTapAt < 350 && (p - lastTapPos).getDistance() < 8 * lastDensity
                        lastTapAt = if (double) 0L else tapAt
                        lastTapPos = p
                        if (double) {
                            // Double-click a title to edit its words; elsewhere, add a keyframe there.
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val ti = titleAt(p, w, h)
                            if (ti != null) {
                                selectOnly(title = ti.first)
                                focusTitleText = true
                            } else if (laneAt(p.y, h, lastDensity) == Lane.SPEED && keyAt(speedKeys(), p, w) == null) {
                                // Double-click the Speed lane: a keyframe there, at the speed shown at that height.
                                val at = msAt(p.x, w).coerceIn(0, videoDuration())
                                val band = bands(h, lastDensity)[Lane.SPEED]!!
                                val replayAt = toReplayTime(at)
                                val v = speedOfLevel(1f - (p.y - band.top) / band.height)
                                ReplayEditor.setSpeed(ReplayEditor.speed().with(io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(replayAt, snapSpeed(v))), true)
                                selectOnly(speed = replayAt)
                            } else if (laneAt(p.y, h, lastDensity) == Lane.CAMERA && keyframeAt(p, w, h) == null) {
                                val at = msAt(p.x, w).coerceIn(0, videoDuration())
                                ReplayEditor.seekVideo(at)
                                pendingKeyframe = toReplayTime(at)
                            }
                            version++
                            return@detectTapGestures
                        }
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val shift = Minecraft.getInstance().hasShiftDown()
                        val k = keyframeAt(p, w, h)
                        if (k != null) {
                            // Shift adds to the selection, like file managers.
                            if (shift) {
                                if (k in selection) selection.remove(k) else selection.add(k)
                            } else {
                                selectOnly()
                                selection.clear()
                                selection.add(k)
                            }
                            ReplayPlayback.seekTo(k)
                            return@detectTapGestures
                        }
                        when (laneAt(p.y, h, lastDensity)) {
                            Lane.SHOTS -> {
                                val sh = shotAt(p, w, h)
                                if (sh != null) {
                                    selectOnly(shot = sh.first)
                                    selection.clear()
                                    seekAt(p.x, w)
                                    return@detectTapGestures
                                }
                                selectOnly()
                            }
                            Lane.MARKERS -> {
                                val m = markerAt(p, w, h)
                                if (m != null) { ReplayPlayback.seekTo(m); return@detectTapGestures }
                            }
                            Lane.VIDEO -> {
                                val tr = transitionAt(p, w, h)
                                if (tr > 0) {
                                    selectOnly(clip = tr)
                                    transitionFocus = true
                                    return@detectTapGestures
                                }
                                val clip = clipAt(p, w, h)
                                if (clip != null) selectOnly(clip = clip.first) else selectOnly()
                            }
                            Lane.TITLES -> {
                                val ti = titleAt(p, w, h)
                                if (ti != null) {
                                    selectOnly(title = ti.first)
                                    // Clicking a title shows it: seek into it when the playhead is outside.
                                    val item = ReplayEditor.titles()[ti.first]
                                    val v = msAt(p.x, w)
                                    if (!item.showsAt(toVideo(now))) ReplayEditor.seekVideo(v.coerceIn(item.startMs(), item.endMs() - 1))
                                    return@detectTapGestures
                                }
                                selectOnly()
                            }
                            Lane.LOOK -> {
                                val key = keyAt(currentLookKeys(), p, w)
                                if (key != null) { selectOnly(look = key); ReplayPlayback.seekTo(key); return@detectTapGestures }
                                selectOnly()
                            }
                            Lane.WORLD -> {
                                val key = keyAt(worldKeys(), p, w)
                                if (key != null) { selectOnly(world = key); ReplayPlayback.seekTo(key); return@detectTapGestures }
                                selectOnly()
                            }
                            Lane.SPEED -> {
                                val key = keyAt(speedKeys(), p, w)
                                if (key != null) { selectOnly(speed = key); ReplayPlayback.seekTo(key); return@detectTapGestures }
                                selectOnly()
                            }
                            Lane.MUSIC -> {
                                val m = musicAt(p, w, h)
                                if (m != null) selectOnly(music = m) else selectOnly()
                            }
                            else -> {}
                        }
                        selection.clear()
                        seekAt(p.x, w)
                    }
                }
                .pointerInput(Unit) {
                    var mode = Drag.SEEK
                    var startX = 0f
                    var lastX = 0f
                    var applied = 0L
                    var recorded = false
                    var item = -1
                    var startA = 0L
                    var startB = 0L
                    var moveKey = -1L
                    var targets = listOf<Long>()
                    fun record() {
                        if (!recorded) {
                            ReplayEditor.recordUndo()
                            recorded = true
                        }
                    }
                    fun finish() {
                        val w = size.width.toFloat()
                        if (mode == Drag.CLIP && kotlin.math.abs(lastX - startX) >= 4 * lastDensity) {
                            val sq = ReplayEditor.sequence()
                            val t = msAt(lastX, w).coerceIn(0, maxOf(0L, sq.durationMs() - 1))
                            val to = sq.indexAt(t).coerceIn(0, sq.size() - 1)
                            val from = item
                            if (to != from && ReplayEditor.editClips({ it.move(from, to) })) selectedClip = to
                            version++
                        } else if (recorded) {
                            when (mode) {
                                Drag.LOOK_KEY -> ReplayEditor.effectsChanged()
                                Drag.WORLD_KEY -> ReplayEditor.settingsChanged()
                                Drag.SPEED_KEY -> ReplayEditor.changed()
                                else -> {}
                            }
                            edited()
                        }
                        dragGhost = -1L
                        mode = Drag.SEEK
                    }
                    detectDragGestures(
                        onDragStart = { _ ->
                            // Where the button went down, not where the drag passed the touch slop:
                            // at small UI scales the slop is wider than a keyframe.
                            val p = menuPoint
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            startX = p.x
                            lastX = p.x
                            applied = 0
                            recorded = false
                            item = -1
                            mode = Drag.SEEK
                            val k = keyframeAt(p, w, h)
                            when {
                                k != null -> {
                                    mode = Drag.KEYFRAMES
                                    if (k !in selection) {
                                        selectOnly()
                                        selection.clear()
                                        selection.add(k)
                                    }
                                }
                                laneAt(p.y, h, lastDensity) == Lane.VIDEO && clipAt(p, w, h) != null -> {
                                    val c = clipAt(p, w, h)!!
                                    mode = c.second
                                    item = c.first
                                    selectOnly(clip = item)
                                    startA = ReplayEditor.sequence().clip(item).inMs()
                                    startB = ReplayEditor.sequence().clip(item).outMs()
                                    if (mode != Drag.CLIP) record()
                                }
                                shotAt(p, w, h) != null -> {
                                    val c = shotAt(p, w, h)!!
                                    mode = c.second
                                    item = c.first
                                    selectOnly(shot = item)
                                    startA = ReplayEditor.shots().get(item).startMs()
                                    startB = ReplayEditor.shots().get(item).endMs()
                                    // Snap targets are video times; shots move in replay time.
                                    targets = snapTargets()
                                }
                                titleAt(p, w, h) != null -> {
                                    val c = titleAt(p, w, h)!!
                                    mode = c.second
                                    item = c.first
                                    selectOnly(title = item)
                                    startA = ReplayEditor.titles()[item].startMs()
                                    startB = ReplayEditor.titles()[item].endMs()
                                    targets = snapTargets(skipTitle = item)
                                }
                                musicAt(p, w, h) != null -> {
                                    mode = Drag.MUSIC
                                    item = musicAt(p, w, h)!!
                                    selectOnly(music = item)
                                    startA = ReplayEditor.music()[item].startMs()
                                    targets = snapTargets(skipMusic = item)
                                }
                                laneAt(p.y, h, lastDensity) == Lane.LOOK && keyAt(currentLookKeys(), p, w) != null -> {
                                    mode = Drag.LOOK_KEY
                                    moveKey = keyAt(currentLookKeys(), p, w)!!
                                    selectOnly(look = moveKey)
                                    targets = snapTargets()
                                }
                                laneAt(p.y, h, lastDensity) == Lane.WORLD && keyAt(worldKeys(), p, w) != null -> {
                                    mode = Drag.WORLD_KEY
                                    moveKey = keyAt(worldKeys(), p, w)!!
                                    selectOnly(world = moveKey)
                                    targets = snapTargets()
                                }
                                laneAt(p.y, h, lastDensity) == Lane.SPEED && keyAt(speedKeys(), p, w) != null -> {
                                    // A speed keyframe: sideways moves it in time, up and down changes the speed.
                                    mode = Drag.SPEED_KEY
                                    moveKey = keyAt(speedKeys(), p, w)!!
                                    selectOnly(speed = moveKey)
                                    targets = snapTargets()
                                    // The timeline's video times move with the curve; hold the mapping the drag started with.
                                    speedDragCurve = ReplayEditor.speed()
                                    speedDragStartY = p.y
                                    speedDragStartLevel = speedLevel(speedDragCurve.points().first { it.replayMs() == moveKey }.speed())
                                }
                            }
                            if (mode == Drag.KEYFRAMES) targets = snapTargets()
                        },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() },
                    ) { change, _ ->
                        lastX = change.position.x
                        val w = size.width.toFloat()
                        val delta = ((lastX - startX) / w * viewSpan()).toLong()
                        when (mode) {
                            Drag.SEEK -> seekAt(lastX, w)
                            Drag.CLIP -> {
                                dragGhost = msAt(lastX, w)
                                version++
                            }
                            Drag.TRIM_IN, Drag.TRIM_OUT -> {
                                val replay = replayDuration()
                                val i = item
                                if (mode == Drag.TRIM_IN) {
                                    ReplayEditor.editClips({ it.trimStart(i, maxOf(0L, startA + delta)) }, false)
                                } else {
                                    ReplayEditor.editClips({ it.trimEnd(i, minOf(replay, startB + delta), replay) }, false)
                                }
                                version++
                            }
                            Drag.MUSIC -> {
                                val items = ReplayEditor.music()
                                if (item in items.indices) {
                                    var start = snap(startA + delta, w, lastDensity, targets)
                                    // Snap the end too.
                                    val len = playedMs(items[item])
                                    val endSnap = snap(start + len, w, lastDensity, targets)
                                    if (endSnap != start + len && start == startA + delta) start = endSnap - len
                                    start = start.coerceIn(0L, videoDuration())
                                    if (start != items[item].startMs()) {
                                        record()
                                        ReplayEditor.setMusic(items.toMutableList().also { it[item] = it[item].withStart(start) }, false)
                                        version++
                                    }
                                }
                            }
                            Drag.TITLE, Drag.TITLE_IN, Drag.TITLE_OUT -> {
                                val items = ReplayEditor.titles()
                                if (item in items.indices) {
                                    val cur = items[item]
                                    val len = startB - startA
                                    val next = when (mode) {
                                        Drag.TITLE -> {
                                            var s = snap(startA + delta, w, lastDensity, targets)
                                            if (s == startA + delta) s = snap(startB + delta, w, lastDensity, targets) - len
                                            s = s.coerceIn(0L, maxOf(0L, videoDuration() - len))
                                            cur.withTiming(s, len)
                                        }
                                        Drag.TITLE_IN -> {
                                            val s = snap(startA + delta, w, lastDensity, targets).coerceIn(0L, startB - io.github.thexykril.reizo.core.timeline.Title.MIN_MS)
                                            cur.withTiming(s, startB - s)
                                        }
                                        else -> {
                                            val e = snap(startB + delta, w, lastDensity, targets).coerceIn(startA + io.github.thexykril.reizo.core.timeline.Title.MIN_MS, videoDuration())
                                            cur.withTiming(startA, e - startA)
                                        }
                                    }
                                    if (next != cur) {
                                        record()
                                        ReplayEditor.setTitles(items.toMutableList().also { it[item] = next }, false)
                                        version++
                                    }
                                }
                            }
                            Drag.SHOT, Drag.SHOT_IN, Drag.SHOT_OUT -> {
                                val track = ReplayEditor.shots()
                                if (item in track.shots().indices) {
                                    val cur = track.get(item)
                                    // Snap the moving edge (or the start) in video time, then back to replay time.
                                    fun snapReplay(replayMs: Long): Long {
                                        val v = toVideo(replayMs)
                                        if (v < 0 || !snapping) return replayMs
                                        val sv = snap(v, w, lastDensity, targets)
                                        return replayMs + (sv - v)
                                    }
                                    val next = when (mode) {
                                        Drag.SHOT -> track.move(item, snapReplay(startA + delta) - cur.startMs(), replayDuration())
                                        Drag.SHOT_IN -> track.trim(item, true, snapReplay(startA + delta), replayDuration())
                                        else -> track.trim(item, false, snapReplay(startB + delta), replayDuration())
                                    }
                                    if (next != track) {
                                        record()
                                        ReplayEditor.setShots(next, false)
                                        version++
                                    }
                                }
                            }
                            Drag.SPEED_KEY -> {
                                val start = speedDragCurve
                                val band = bands(size.height.toFloat(), lastDensity)[Lane.SPEED]
                                val orig = start.points().firstOrNull { it.replayMs() == moveKey }
                                if (band != null && orig != null) {
                                    // Time from the pointer through the mapping the drag started with.
                                    val sq = ReplayEditor.sequence()
                                    val v = snap(msAt(lastX, w), w, lastDensity, targets).coerceIn(0, videoDuration())
                                    val target = if (sq.isEmpty) v else sq.withSpeed(start).toReplay(v)
                                    val level = speedDragStartLevel - (change.position.y - speedDragStartY) / band.height
                                    val speed = snapSpeed(speedOfLevel(level))
                                    val clash = start.points().any { it.replayMs() == target && it.replayMs() != moveKey }
                                    val at = if (clash) moveKey else target
                                    val next = start.without(moveKey).with(io.github.thexykril.reizo.core.timeline.SpeedCurve.Point(at, speed, orig.hold()))
                                    if (next != ReplayEditor.speed()) {
                                        record()
                                        ReplayEditor.setSpeed(next, false)
                                        selectedSpeed = at
                                        version++
                                    }
                                }
                            }
                            Drag.LOOK_KEY, Drag.WORLD_KEY -> {
                                val v = toVideo(moveKey)
                                if (v >= 0) {
                                    val target = toReplayTime(snap(msAt(lastX, w), w, lastDensity, targets).coerceIn(0, videoDuration()))
                                    if (target != moveKey) {
                                        record()
                                        val ok = if (mode == Drag.LOOK_KEY) moveLook(moveKey, target) else moveWorld(moveKey, target)
                                        if (ok) {
                                            moveKey = target
                                            if (mode == Drag.LOOK_KEY) selectedLook = target else selectedWorld = target
                                            version++
                                        }
                                    }
                                }
                            }
                            Drag.KEYFRAMES -> {
                                // Snap the dragged selection's first keyframe.
                                val first = selection.minOrNull() ?: 0L
                                val firstVideo = toVideo(first)
                                var step = delta - applied
                                if (firstVideo >= 0 && snapping) {
                                    val orig = firstVideo - applied
                                    val want = snap(orig + delta, w, lastDensity, targets)
                                    step = want - firstVideo
                                }
                                if (step != 0L) {
                                    record()
                                    val moved = KeyframeEdits.move(ReplayEditor.path(), selection.toSet(), step, replayDuration())
                                    if (moved.isNotEmpty()) {
                                        applied += moved.min() - first
                                        selection.clear()
                                        selection.addAll(moved)
                                        version++
                                    }
                                }
                            }
                        }
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            fun x(ms: Long) = px(ms, w)
            val b = bands(h, dp)
            val rulerH = RULER.toPx()
            val r = 5.dp.toPx()
            // The ruler's band, a step darker than the lanes.
            drawRoundRect(Color.Black.copy(alpha = 0.22f), Offset(0f, 0f), Size(w, rulerH), CornerRadius(r))
            // Lane backgrounds, each faintly in its colour so the lanes read apart.
            for ((lane, band) in b) {
                if (lane == Lane.MARKERS) continue
                drawRoundRect(track.copy(alpha = if (lane == Lane.VIDEO) 0.5f else 0.72f), Offset(0f, band.top), Size(w, band.height), CornerRadius(r))
                drawRoundRect(laneColor(lane).copy(alpha = 0.05f), Offset(0f, band.top), Size(w, band.height), CornerRadius(r))
                // An empty lane says how to fill it.
                val hint = when (lane) {
                    Lane.TITLES -> if (titles.isEmpty()) emptyHints[0] else null
                    Lane.SHOTS -> if (ReplayEditor.shots().isEmpty) t("reizo.lane.empty.shots") else null
                    Lane.CAMERA -> if (ReplayEditor.path().isEmpty) emptyHints[1] else null
                    Lane.LOOK -> if (lookKeys.isEmpty()) emptyHints[2] else null
                    Lane.WORLD -> if (worldKeys.isEmpty()) emptyHints[3] else null
                    Lane.SPEED -> if (ReplayEditor.speed().isNormal) t("reizo.lane.empty.speed") else null
                    Lane.MUSIC -> if (music.isEmpty()) emptyHints[4] else null
                    else -> null
                }
                if (hint != null && band.height >= 12.dp.toPx()) {
                    val laid = measurer.measure(hint, labelStyle.copy(color = text.copy(alpha = 0.38f)), maxLines = 1)
                    drawText(laid, topLeft = Offset(8.dp.toPx(), band.mid - laid.size.height / 2f))
                }
            }
            // Ruler: ticks over the visible span, with a time label every few ticks.
            val span = viewSpan()
            val tick = TICKS.firstOrNull { w * it / span >= 6.dp.toPx() } ?: TICKS.last()
            val labelEvery = TICKS.firstOrNull { it % tick == 0L && w * it / span >= 56.dp.toPx() } ?: (tick * 10)
            var s = viewStart() / tick * tick
            while (s <= minOf(duration, viewStart() + span)) {
                val labelled = s % labelEvery == 0L
                drawLine(if (labelled) dim.copy(alpha = 0.8f) else line, Offset(x(s), if (labelled) rulerH * 0.3f else rulerH * 0.68f), Offset(x(s), rulerH), if (labelled) 1.2f else 1f)
                if (labelled && s < duration && x(s) >= 0f && x(s) < w - 44.dp.toPx()) {
                    drawText(measurer, rulerTime(s, labelEvery), Offset(x(s) + 3.dp.toPx(), -2.dp.toPx()), labelStyle)
                }
                s += tick
            }
            // The export range (In/Out), shaded outside it.
            val inMs = ReplayEditor.inMs()
            val outMs = ReplayEditor.outMs()
            if (seq.isEmpty && (inMs >= 0 || outMs >= 0)) {
                val shade = Color.Black.copy(alpha = 0.35f)
                if (inMs > 0) drawRect(shade, Offset(0f, rulerH), Size(x(inMs).coerceAtLeast(0f), h - rulerH))
                if (outMs in 0 until duration) {
                    val ox = x(outMs).coerceAtMost(w)
                    drawRect(shade, Offset(ox, rulerH), Size(w - ox, h - rulerH))
                }
                for (m in listOf(inMs, outMs)) {
                    if (m >= 0) drawLine(accent.copy(alpha = 0.9f), Offset(x(m), 0f), Offset(x(m), h), 1.5f.dp.toPx())
                }
            }
            // Markers (highlights): flags with their names.
            b[Lane.MARKERS]?.let { band ->
                // Found highlights (ADR 0034): small dots along the bottom, bigger for more action.
                for (hm in ReplayPlayback.highlights()) {
                    if (hm.kind() == io.github.thexykril.reizo.core.timeline.Highlights.Kind.MARKER) continue
                    val v = toVideo(hm.timeMs())
                    if (v < 0) continue
                    val hx = x(v)
                    if (hx < 0f || hx > w) continue
                    val rad = (1.2f + minOf(2f, hm.weight().toFloat())).dp.toPx()
                    drawCircle(MARKER.copy(alpha = 0.55f), rad, Offset(hx, band.bottom - rad - 1.dp.toPx()))
                }
                // Camera shakes (ADR 0038): a zigzag over how long each lasts.
                for (sh in ReplayEditor.shakes()) {
                    val v0 = toVideo(sh.timeMs())
                    if (v0 < 0) continue
                    val v1 = maxOf(v0 + 1, toVideo(sh.endMs()).let { if (it < 0) v0 + sh.durationMs() else it })
                    val x0 = x(v0)
                    val x1 = maxOf(x0 + 4.dp.toPx(), x(v1))
                    if (x1 < 0f || x0 > w) continue
                    val mid = band.top + band.height * 0.55f
                    val amp = band.height * 0.22f * minOf(1.5f, 0.5f + sh.strength() * 0.5f)
                    val zig = Path().apply {
                        moveTo(x0, mid)
                        val step = 3.dp.toPx()
                        var zx = x0
                        var up = true
                        while (zx < x1) {
                            zx = minOf(x1, zx + step)
                            val fade = 1f - (zx - x0) / (x1 - x0)
                            lineTo(zx, mid + (if (up) -amp else amp) * (if (sh.kind() == ShakeHit.Kind.FOOTSTEPS) 0.6f else fade))
                            up = !up
                        }
                    }
                    drawPath(zig, SHAKE, style = androidx.compose.ui.graphics.drawscope.Stroke(1.3f.dp.toPx()))
                    drawCircle(SHAKE, 2.dp.toPx(), Offset(x0, mid))
                }
                for (m in markerList) {
                    val v = toVideo(m.timeMs.toLong())
                    if (v < 0) continue
                    val mx = x(v)
                    val flag = Path().apply {
                        moveTo(mx, band.top)
                        lineTo(mx + 7.dp.toPx(), band.top + band.height * 0.3f)
                        lineTo(mx, band.top + band.height * 0.6f)
                        close()
                    }
                    drawPath(flag, MARKER)
                    drawLine(MARKER, Offset(mx, band.top), Offset(mx, band.bottom), 1.5f)
                    val label = m.label
                    if (!label.isNullOrBlank() && band.height > 9.dp.toPx()) {
                        drawText(measurer, label, Offset(mx + 9.dp.toPx(), band.top - 2.dp.toPx()), labelStyle, maxLines = 1)
                    }
                }
            }
            // Video lane: clips with their pictures, names and transitions.
            b[Lane.VIDEO]?.let { band ->
                val gap = if (clips.size > 1) 1.dp.toPx() else 0f
                for ((i, c) in clips.withIndex()) {
                    val (a, e) = c
                    val left = x(a) + gap
                    val right = x(e) - gap
                    if (right < 0 || left > w) continue
                    val selected = i == selectedClip && !seq.isEmpty
                    val cw = right - left
                    // A soft shadow under the clip, then the clip with a lighter top.
                    drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(left, band.top + 1.5f.dp.toPx()), Size(cw, band.height), CornerRadius(r))
                    drawRoundRect(
                        Brush.verticalGradient(listOf(CLIP_LIGHT.copy(alpha = if (selected) 1f else 0.85f), CLIP.copy(alpha = if (selected) 1f else 0.9f)), band.top, band.bottom),
                        Offset(left, band.top), Size(cw, band.height), CornerRadius(r),
                    )
                    // Pictures along the clip, one per picture width, from the replay time there.
                    val thumbH = band.height - 2.dp.toPx()
                    val thumbW = thumbH * 16f / 9f
                    if (cw > 12.dp.toPx() && thumbH > 8.dp.toPx()) {
                        clipRect(left + 1, band.top + 1.dp.toPx(), right - 1, band.bottom - 1.dp.toPx()) {
                            var tx = maxOf(left, 0f - ((0f - left) % thumbW))
                            if (tx > left) tx = left + ((tx - left) / thumbW).toInt() * thumbW
                            while (tx < minOf(right, w)) {
                                val video = msAt(tx + thumbW / 2, w)
                                val replay = if (seq.isEmpty) video else seq.toReplay(video)
                                val img = Filmstrip.near(replay)
                                if (img != null) {
                                    drawImage(
                                        img,
                                        srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                                        srcSize = androidx.compose.ui.unit.IntSize(img.width, img.height),
                                        dstOffset = androidx.compose.ui.unit.IntOffset(tx.toInt(), (band.top + 1.dp.toPx()).toInt()),
                                        dstSize = androidx.compose.ui.unit.IntSize(thumbW.toInt() + 1, thumbH.toInt()),
                                        alpha = if (selected) 0.95f else 0.82f,
                                    )
                                }
                                tx += thumbW
                            }
                        }
                    }
                    // The clip's edge colour along its top, its sheen, and a fine inner line.
                    clipRect(left, band.top, right, band.bottom) {
                        drawRect(sheen(band.top, band.top + band.height * 0.5f, 0.14f), Offset(left, band.top), Size(cw, band.height * 0.5f))
                        drawRect(CLIP_LIGHT, Offset(left, band.top), Size(cw, 2.dp.toPx()))
                    }
                    drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(left + 0.5f, band.top + 0.5f), Size(cw - 1f, band.height - 1f), CornerRadius(r), style = Stroke(1f))
                    // The name and length in a dark pill at the bottom left, readable over any picture.
                    if (cw > 40.dp.toPx() && band.height > 18.dp.toPx()) {
                        val name = if (seq.isEmpty) t("reizo.timeline.whole_replay", EditorKeys.name(EditorKeys.split)) else t("reizo.timeline.clip_n", i + 1)
                        val laid = measurer.measure(name + "  \u00b7  " + ReplayHud.time(e - a), clipLabel, maxLines = 1)
                        val pw = minOf(laid.size.width + 10.dp.toPx(), cw - 6.dp.toPx())
                        val ph = laid.size.height + 2.dp.toPx()
                        val py = band.bottom - ph - 3.dp.toPx()
                        clipRect(left, band.top, right - 3.dp.toPx(), band.bottom) {
                            drawRoundRect(Color.Black.copy(alpha = 0.55f), Offset(left + 3.dp.toPx(), py), Size(pw, ph), CornerRadius(ph / 2))
                            drawText(laid, topLeft = Offset(left + 8.dp.toPx(), py + 1.dp.toPx()))
                        }
                    }
                    if (selected) {
                        drawRoundRect(accent.copy(alpha = 0.35f), Offset(left - 2.dp.toPx(), band.top - 2.dp.toPx()), Size(cw + 4.dp.toPx(), band.height + 4.dp.toPx()), CornerRadius(r + 2.dp.toPx()), style = Stroke(3.dp.toPx()))
                        drawRoundRect(accent, Offset(left, band.top), Size(cw, band.height), CornerRadius(r), style = Stroke(1.5f.dp.toPx()))
                        // Trim handles: grips at both ends.
                        val hw = 5.dp.toPx()
                        for (hx in listOf(left, right - hw)) {
                            drawRoundRect(accent, Offset(hx, band.top), Size(hw, band.height), CornerRadius(2.dp.toPx()))
                            val gy = band.mid
                            for (k in -1..1) drawLine(Color.White.copy(alpha = 0.85f), Offset(hx + 1.5f.dp.toPx(), gy + k * 3.dp.toPx()), Offset(hx + hw - 1.5f.dp.toPx(), gy + k * 3.dp.toPx()), 1f)
                        }
                    }
                }
                // Transitions: a badge on each cut, spanning the transition.
                for (i in 1 until seq.size()) {
                    val tr = seq.transitionInto(i)
                    val cut = x(seq.startOf(i))
                    val span2 = transitionSpan(i) ?: continue
                    val bh = band.height * 0.42f
                    if (tr.isCut()) {
                        // An empty slot that shows where a transition can go.
                        // An empty slot with a plus: click it to pick a transition.
                        val c = Offset(cut, band.top + bh / 2)
                        val rr = 6.dp.toPx()
                        drawCircle(Color.Black.copy(alpha = 0.6f), rr, c)
                        drawCircle(TRANSITION.copy(alpha = 0.8f), rr, c, style = Stroke(1.dp.toPx()))
                        val arm = rr * 0.5f
                        drawLine(TRANSITION, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 1.5f.dp.toPx())
                        drawLine(TRANSITION, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 1.5f.dp.toPx())
                        continue
                    }
                    val a = x(span2.first)
                    val e = maxOf(x(span2.second), a + 8.dp.toPx())
                    val color = if (tr.kind().isDip()) Color(0xFFE8E8F0) else TRANSITION
                    val bow = Path().apply {
                        moveTo(a, band.top + 1)
                        lineTo(e, band.top + bh)
                        lineTo(e, band.top + 1)
                        lineTo(a, band.top + bh)
                        close()
                    }
                    drawRoundRect(Color.Black.copy(alpha = 0.55f), Offset(a, band.top + 1), Size(e - a, bh - 1), CornerRadius(3.dp.toPx()))
                    drawPath(bow, color.copy(alpha = 0.85f))
                    if (i == selectedClip && transitionFocus) {
                        drawRoundRect(accent, Offset(a, band.top + 1), Size(e - a, bh - 1), CornerRadius(3.dp.toPx()), style = Stroke(1.5f.dp.toPx()))
                    }
                }
                // Where a dragged clip would go.
                if (dragGhost >= 0) {
                    drawLine(accent, Offset(x(dragGhost), band.top), Offset(x(dragGhost), band.bottom), 2.dp.toPx())
                }
            }
            // Freeze frames (ADR 0039): an icy block over the video while the picture holds.
            b[Lane.VIDEO]?.let { band ->
                val sqf = ReplayEditor.sequence()
                for (ci in 0 until sqf.size()) {
                    for (hp in sqf.clip(ci).speed().holds()) {
                        if (hp.replayMs() < sqf.clip(ci).inMs() || hp.replayMs() >= sqf.clip(ci).outMs()) continue
                        val v0 = sqf.toVideo(hp.replayMs())
                        if (v0 < 0) continue
                        val fx0 = x(v0)
                        val fx1 = maxOf(fx0 + 3.dp.toPx(), x(v0 + hp.holdMs()))
                        if (fx1 < 0f || fx0 > w) continue
                        drawRect(FREEZE.copy(alpha = 0.35f), Offset(fx0, band.top), Size(fx1 - fx0, band.height))
                        drawLine(FREEZE, Offset(fx0, band.top), Offset(fx0, band.bottom), 1.5f.dp.toPx())
                        drawLine(FREEZE, Offset(fx1, band.top), Offset(fx1, band.bottom), 1.dp.toPx())
                        if (fx1 - fx0 > 18.dp.toPx() && band.height > 9.dp.toPx()) {
                            drawText(measurer, "❄", Offset(fx0 + 3.dp.toPx(), band.top), labelStyle, maxLines = 1)
                        }
                    }
                }
            }
            // Titles: blocks with their words and fade ramps.
            b[Lane.TITLES]?.let { band ->
                for ((i, item) in titles.withIndex()) {
                    val a = x(item.startMs())
                    val e = maxOf(a + 6.dp.toPx(), x(item.endMs()))
                    if (e < 0 || a > w) continue
                    val selected = i == selectedTitle
                    drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(a, band.top + 1.5f.dp.toPx()), Size(e - a, band.height), CornerRadius(r))
                    drawRoundRect(
                        Brush.verticalGradient(listOf(TITLE_LIGHT.copy(alpha = if (selected) 1f else 0.9f), TITLE.copy(alpha = if (selected) 1f else 0.85f)), band.top, band.bottom),
                        Offset(a, band.top), Size(e - a, band.height), CornerRadius(r),
                    )
                    drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(a + 0.5f, band.top + 0.5f), Size(e - a - 1f, band.height - 1f), CornerRadius(r), style = Stroke(1f))
                    // Fade ramps.
                    val fw = (e - a) * item.fadeMs() / item.lengthMs().toFloat()
                    if (fw > 2) {
                        val rampIn = Path().apply { moveTo(a, band.bottom); lineTo(a + fw, band.top); lineTo(a, band.top); close() }
                        val rampOut = Path().apply { moveTo(e, band.bottom); lineTo(e - fw, band.top); lineTo(e, band.top); close() }
                        drawPath(rampIn, Color.Black.copy(alpha = 0.22f))
                        drawPath(rampOut, Color.Black.copy(alpha = 0.22f))
                    }
                    if (e - a > 24.dp.toPx() && band.height > 10.dp.toPx()) {
                        clipRect(a, band.top, e - 3.dp.toPx(), band.bottom) {
                            val gs = minOf(12.dp.toPx(), band.height - 4.dp.toPx())
                            glyph(Glyph.TEXT, Color.White.copy(alpha = 0.9f), gs, Offset(a + 5.dp.toPx(), band.mid - gs / 2))
                            val laid = measurer.measure(item.words().replace('\n', ' '), clipLabel, maxLines = 1)
                            drawText(laid, topLeft = Offset(a + 8.dp.toPx() + gs, band.mid - laid.size.height / 2f))
                        }
                    }
                    if (selected) {
                        drawRoundRect(TITLE_LIGHT.copy(alpha = 0.4f), Offset(a - 2.dp.toPx(), band.top - 2.dp.toPx()), Size(e - a + 4.dp.toPx(), band.height + 4.dp.toPx()), CornerRadius(r + 2.dp.toPx()), style = Stroke(3.dp.toPx()))
                        drawRoundRect(Color.White, Offset(a, band.top), Size(e - a, band.height), CornerRadius(r), style = Stroke(1.5f.dp.toPx()))
                    }
                }
            }
            // Camera track: which camera films each stretch of the video.
            b[Lane.SHOTS]?.let { band ->
                val shots = ReplayEditor.shots().shots()
                for ((i, shot) in shots.withIndex()) {
                    val color = if (shot.kind() == CameraShot.Kind.PATH) PATH_SHOT else nameColor(shotName(shot))
                    val selected = i == selectedShot
                    val pieces = shotPieces(shot)
                    for ((piece, range) in pieces.withIndex()) {
                        val (va, ve) = range
                        val a = x(va)
                        val e = maxOf(a + 6.dp.toPx(), x(ve))
                        if (e < 0 || a > w) continue
                        drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(a, band.top + 1.5f.dp.toPx()), Size(e - a, band.height), CornerRadius(r))
                        drawRoundRect(
                            Brush.verticalGradient(listOf(color.copy(alpha = if (selected) 1f else 0.9f), color.copy(alpha = if (selected) 0.8f else 0.62f)), band.top, band.bottom),
                            Offset(a, band.top), Size(e - a, band.height), CornerRadius(r),
                        )
                        clipRect(a, band.top, e, band.bottom) {
                            drawRect(sheen(band.top, band.top + band.height * 0.5f, 0.14f), Offset(a, band.top), Size(e - a, band.height * 0.5f))
                        }
                        if (piece == pieces.size - 1 && shot.smoothOutEffectiveMs() > 0) {
                            // The glide into what films next: a ramp over the shot's last part,
                            // ending where the shot ends.
                            val g = maxOf(a, x(ve - shot.smoothOutEffectiveMs()))
                            if (e > g + 1f) {
                                clipRect(g, band.top, e, band.bottom) {
                                    drawRect(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.32f)), g, e), Offset(g, band.top), Size(e - g, band.height))
                                    drawLine(Color.White.copy(alpha = 0.7f), Offset(g, band.top), Offset(e, band.bottom), 1.dp.toPx())
                                }
                            }
                        }
                        drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(a + 0.5f, band.top + 0.5f), Size(e - a - 1f, band.height - 1f), CornerRadius(r), style = Stroke(1f))
                        if (e - a > 22.dp.toPx() && band.height > 10.dp.toPx()) {
                            clipRect(a, band.top, e - 3.dp.toPx(), band.bottom) {
                                val gs = minOf(12.dp.toPx(), band.height - 4.dp.toPx())
                                val g = when (shot.kind()) {
                                    CameraShot.Kind.PATH -> Glyph.KEYFRAME
                                    CameraShot.Kind.FOLLOW -> Glyph.CAMERA
                                    CameraShot.Kind.POV -> Glyph.EYE
                                }
                                glyph(g, Color.White.copy(alpha = 0.95f), gs, Offset(maxOf(a, 0f) + 5.dp.toPx(), band.mid - gs / 2))
                                val laid = measurer.measure(shotLabel(shot), clipLabel, maxLines = 1)
                                drawText(laid, topLeft = Offset(maxOf(a, 0f) + 9.dp.toPx() + gs, band.mid - laid.size.height / 2f))
                            }
                        }
                        if (selected) {
                            drawRoundRect(color.copy(alpha = 0.4f), Offset(a - 2.dp.toPx(), band.top - 2.dp.toPx()), Size(e - a + 4.dp.toPx(), band.height + 4.dp.toPx()), CornerRadius(r + 2.dp.toPx()), style = Stroke(3.dp.toPx()))
                            drawRoundRect(Color.White, Offset(a, band.top), Size(e - a, band.height), CornerRadius(r), style = Stroke(1.5f.dp.toPx()))
                        }
                    }
                }
                // While the track plays, a dim stripe shows where the camera path fills the gaps.
                if (shots.isNotEmpty() && !ReplayEditor.path().isEmpty) {
                    drawLine(PATH_SHOT.copy(alpha = 0.5f), Offset(0f, band.bottom - 1.dp.toPx()), Offset(w, band.bottom - 1.dp.toPx()), 1.dp.toPx())
                }
            }
            // Camera lane: the path between keyframes and the keyframes, shaped by their motion.
            b[Lane.CAMERA]?.let { band ->
                val path = ReplayEditor.path()
                for (j in 0 until keyframes.size - 1) {
                    val a = toVideo(keyframes[j].timeMs())
                    val e = toVideo(keyframes[j + 1].timeMs())
                    if (a < 0 || e < 0 || e < a) continue
                    val curve = path.curveOf(keyframes[j])
                    val ease = path.easeOf(keyframes[j])
                    val y = band.mid
                    when (curve) {
                        io.github.thexykril.reizo.core.camera.CameraKeyframe.Curve.HOLD ->
                            drawLine(dim.copy(alpha = 0.5f), Offset(x(a), y + 4.dp.toPx()), Offset(x(e), y + 4.dp.toPx()), 1.dp.toPx())
                        else -> {
                            // The easing as a curve from the bottom of the lane to its top.
                            val segment = Path()
                            val steps = 16
                            val top = band.top + 3.dp.toPx()
                            val bottom = band.bottom - 3.dp.toPx()
                            for (k in 0..steps) {
                                val f = k / steps.toDouble()
                                val v = ease.apply(f)
                                val px2 = x(a) + ((x(e) - x(a)) * f).toFloat()
                                val py2 = (bottom - (bottom - top) * v).toFloat()
                                if (k == 0) segment.moveTo(px2, py2) else segment.lineTo(px2, py2)
                            }
                            drawPath(segment, accent.copy(alpha = 0.45f), style = Stroke(1.5f.dp.toPx()))
                        }
                    }
                }
                for (k in keyframes) {
                    val v = toVideo(k.timeMs())
                    if (v < 0) continue
                    val c = Offset(x(v), band.mid)
                    val selected = k.timeMs() in selection
                    val size2 = if (selected) 6.5f.dp.toPx() else 5.dp.toPx()
                    val color = if (selected) accent else CAMERA_COLOR
                    // A dark edge so keyframes stand out on any lane, and a glow when selected.
                    if (selected) drawCircle(accent.copy(alpha = 0.25f), size2 * 1.9f, c)
                    diamond(c, size2 + 1.5f.dp.toPx(), Color.Black.copy(alpha = 0.55f))
                    when (path.curveOf(k)) {
                        io.github.thexykril.reizo.core.camera.CameraKeyframe.Curve.HOLD ->
                            drawRect(color, Offset(c.x - size2 * 0.75f, c.y - size2 * 0.75f), Size(size2 * 1.5f, size2 * 1.5f))
                        io.github.thexykril.reizo.core.camera.CameraKeyframe.Curve.LINEAR -> {
                            val tri = Path().apply { moveTo(c.x, c.y - size2); lineTo(c.x + size2, c.y + size2 * 0.8f); lineTo(c.x - size2, c.y + size2 * 0.8f); close() }
                            drawPath(tri, color)
                        }
                        else -> diamond(c, size2, color)
                    }
                    if (selected) diamond(c, 2.dp.toPx(), Color.White)
                }
            }
            // Look and world keyframes.
            b[Lane.LOOK]?.let { band ->
                for (k in lookKeys) {
                    val v = toVideo(k)
                    if (v < 0) continue
                    val rr = if (k == selectedLook) 6.dp.toPx() else 4.5f.dp.toPx()
                    diamond(Offset(x(v), band.mid), rr + 1.5f.dp.toPx(), Color.Black.copy(alpha = 0.55f))
                    diamond(Offset(x(v), band.mid), rr, if (k == selectedLook) accent else LOOK_COLOR)
                }
            }
            b[Lane.WORLD]?.let { band ->
                for (k in worldKeys) {
                    val v = toVideo(k)
                    if (v < 0) continue
                    val rr = if (k == selectedWorld) 6.dp.toPx() else 4.5f.dp.toPx()
                    diamond(Offset(x(v), band.mid), rr + 1.5f.dp.toPx(), Color.Black.copy(alpha = 0.55f))
                    diamond(Offset(x(v), band.mid), rr, if (k == selectedWorld) accent else WORLD_COLOR)
                }
            }
            // Speed lane (ADR 0043): the speed over the video as a line (doubling scale, 1x marked),
            // with its keyframes on it.
            b[Lane.SPEED]?.let { band ->
                val curve = ReplayEditor.speed()
                val pad = 3.dp.toPx()
                fun yOf(speed: Double) = band.bottom - pad - (band.height - 2 * pad) * speedLevel(speed)
                val oneY = yOf(1.0)
                drawLine(SPEED_COLOR.copy(alpha = 0.25f), Offset(0f, oneY), Offset(w, oneY), 1.dp.toPx())
                if (!curve.isNormal) {
                    val sq = ReplayEditor.sequence()
                    val line = Path()
                    val fill = Path()
                    val step = 2.dp.toPx()
                    var px = 0f
                    var first = true
                    while (px <= w) {
                        val vMs = msAt(px, w).coerceIn(0, maxOf(0L, duration - 1))
                        val r = if (sq.isEmpty) vMs else sq.toReplay(vMs)
                        val y = yOf(curve.speedAt(r.toDouble()))
                        if (first) { line.moveTo(px, y); fill.moveTo(px, oneY); fill.lineTo(px, y); first = false } else { line.lineTo(px, y); fill.lineTo(px, y) }
                        px += step
                    }
                    fill.lineTo(w, oneY)
                    fill.close()
                    drawPath(fill, SPEED_COLOR.copy(alpha = 0.16f))
                    drawPath(line, SPEED_COLOR, style = Stroke(width = 1.5f.dp.toPx()))
                    for (pt in curve.points()) {
                        val v = toVideo(pt.replayMs())
                        if (v < 0) continue
                        val sel = pt.replayMs() == selectedSpeed
                        val rr = if (sel) 6.dp.toPx() else 4.5f.dp.toPx()
                        val c = Offset(x(v), yOf(pt.speed()))
                        diamond(c, rr + 1.5f.dp.toPx(), Color.Black.copy(alpha = 0.55f))
                        diamond(c, rr, if (sel) accent else SPEED_COLOR)
                    }
                }
            }
            // Music lane: each item as a block with its waveform.
            b[Lane.MUSIC]?.let { band ->
                for ((i, item) in music.withIndex()) {
                    val a = x(item.startMs())
                    // While the file is still being read, show it to the end of the video.
                    val played = playedMs(item).takeIf { it > 0 } ?: maxOf(0L, duration - item.startMs())
                    val e = maxOf(a + 6.dp.toPx(), x(item.startMs() + played))
                    val selected = i == selectedMusic
                    drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(a, band.top + 1.5f.dp.toPx()), Size(e - a, band.height), CornerRadius(r))
                    drawRoundRect(
                        Brush.verticalGradient(listOf(MUSIC.copy(alpha = if (selected) 0.75f else 0.55f), MUSIC.copy(alpha = if (selected) 0.5f else 0.32f)), band.top, band.bottom),
                        Offset(a, band.top), Size(e - a, band.height), CornerRadius(r),
                    )
                    val info = MusicFiles.info(item.path())
                    if (info != null && info.lengthMs() > 0 && played > 0) {
                        val peaks = info.peaks()
                        val half = band.height / 2 - 3.dp.toPx()
                        val step = 2.dp.toPx()
                        var px2 = maxOf(a, 0f)
                        while (px2 < minOf(e, w)) {
                            val fileMs = item.trimMs() + ((px2 - a) / (e - a) * played).toLong()
                            val peak = peaks[(fileMs * peaks.size / info.lengthMs()).toInt().coerceIn(0, peaks.size - 1)]
                            val v = maxOf(0.5f, peak * minOf(1f, item.volume()) * half)
                            drawLine(Color.White.copy(alpha = 0.75f), Offset(px2, band.mid - v), Offset(px2, band.mid + v), 1.2f.dp.toPx(), StrokeCap.Round)
                            px2 += step
                        }
                    }
                    // The beat (ADR 0033): a tick per beat along the bottom, taller on each bar.
                    if (info != null && !info.beats().isEmpty && played > 0) {
                        val beats = io.github.thexykril.reizo.core.timeline.BeatCuts.inVideo(info.beats().beatsMs(), item.startMs(), item.trimMs(), played)
                        val spacing = if (beats.size > 1) x(beats[1]) - x(beats[0]) else w
                        if (spacing > 3.dp.toPx()) {
                            for ((bi, bt) in beats.withIndex()) {
                                val bx = x(bt)
                                if (bx < 0f || bx > w) continue
                                val tall = if (bi % 4 == 0) 5.dp.toPx() else 2.5f.dp.toPx()
                                drawLine(Color.White.copy(alpha = if (bi % 4 == 0) 0.9f else 0.5f), Offset(bx, band.bottom - tall), Offset(bx, band.bottom), 1.dp.toPx())
                            }
                        }
                    }
                    if (e - a > 40.dp.toPx() && band.height > 12.dp.toPx()) {
                        val name = java.nio.file.Path.of(item.path()).fileName?.toString() ?: item.path()
                        val gs = 10.dp.toPx()
                        glyph(Glyph.MUSIC, Color.White, gs, Offset(maxOf(a, 0f) + 5.dp.toPx(), band.top + 3.dp.toPx()))
                        drawText(measurer, name, Offset(maxOf(a, 0f) + 8.dp.toPx() + gs, band.top), labelStyle.copy(color = Color.White), maxLines = 1)
                    }
                    if (selected) drawRoundRect(text, Offset(a, band.top), Size(e - a, band.height), CornerRadius(r), style = Stroke(1.5f.dp.toPx()))
                }
            }
            // Where the pointer is: a faint line, so it is clear where a click lands.
            hover?.let { p ->
                if (p.x in 0f..w && p.y in 0f..h) {
                    drawLine(text.copy(alpha = 0.18f), Offset(p.x, rulerH), Offset(p.x, h), 1.dp.toPx())
                    if (p.y < rulerH) {
                        val m = measurer.measure(ReplayHud.time(msAt(p.x, w).coerceIn(0, duration)), labelStyle.copy(color = text))
                        val lw = m.size.width + 8.dp.toPx()
                        val lx = (p.x - lw / 2).coerceIn(0f, maxOf(0f, w - lw))
                        drawRoundRect(theme.popupBackground, Offset(lx, 0f), Size(lw, rulerH), CornerRadius(4.dp.toPx()))
                        drawText(m, topLeft = Offset(lx + 4.dp.toPx(), (rulerH - m.size.height) / 2))
                    }
                }
            }
            // Playhead (hidden while the replay shows a moment cut out of the video).
            if (head >= 0) {
                val phx = x(head)
                // A shadow, the line, and a head that points down at the frame, like an editor's.
                drawLine(Color.Black.copy(alpha = 0.4f), Offset(phx + 1.dp.toPx(), rulerH), Offset(phx + 1.dp.toPx(), h), 2.dp.toPx())
                drawLine(accent, Offset(phx, rulerH), Offset(phx, h), 1.5f.dp.toPx())
                val label = ReplayHud.time(head)
                val m = measurer.measure(label, labelStyle.copy(color = theme.accentTextColor))
                val lw = m.size.width + 10.dp.toPx()
                val lx = (phx - lw / 2).coerceIn(0f, maxOf(0f, w - lw))
                val tip = 4.dp.toPx()
                val headPath = Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(lx, 0f, lx + lw, rulerH - tip, CornerRadius(4.dp.toPx())))
                    moveTo(phx - tip, rulerH - tip - 0.5f)
                    lineTo(phx + tip, rulerH - tip - 0.5f)
                    lineTo(phx, rulerH)
                    close()
                }
                drawPath(headPath, accent)
                drawText(m, topLeft = Offset(lx + 5.dp.toPx(), (rulerH - tip - m.size.height) / 2))
            }
        }
    }

    private companion object {
        /** How long the fly hint shows over the picture after the editor opens. */
        const val HINT_MS = 8000L
        /** The framing guides last chosen, shown again when the editor reopens. */
        var lastGuide = FramingGuide.OFF
        // Minecraft's key codes (GLFW's on 1.21.x, its own on 26.3).
        val KEY_SPACE = InputConstants.KEY_SPACE
        val KEY_SLASH = InputConstants.KEY_SLASH
        val KEY_F1 = InputConstants.KEY_F1
        val KEY_A = InputConstants.KEY_A
        val KEY_C = InputConstants.KEY_C
        val KEY_I = InputConstants.KEY_I
        val KEY_N = InputConstants.KEY_N
        val KEY_O = InputConstants.KEY_O
        val KEY_V = InputConstants.KEY_V
        val KEY_Y = InputConstants.KEY_Y
        val KEY_Z = InputConstants.KEY_Z
        val KEY_T = InputConstants.KEY_T
        val KEY_D = InputConstants.KEY_D
        val KEY_J = InputConstants.KEY_J
        val KEY_K = InputConstants.KEY_K
        val KEY_L = InputConstants.KEY_L
        val KEY_HOME = InputConstants.KEY_HOME
        val KEY_END = InputConstants.KEY_END
        val KEY_COMMA = InputConstants.KEY_COMMA
        val KEY_PERIOD = InputConstants.KEY_PERIOD
        val KEY_BACKSPACE = InputConstants.KEY_BACKSPACE
        val KEY_DELETE = InputConstants.KEY_DELETE
        val KEY_RIGHT = InputConstants.KEY_RIGHT
        val KEY_LEFT = InputConstants.KEY_LEFT
        val KEY_UP = InputConstants.KEY_UP
        val KEY_DOWN = InputConstants.KEY_DOWN
        val RULER = 18.dp
        val LANE_GAP = 3.dp
        val SNAP = 7.dp
        val CLIP = Color(0xFF2B4C8C)
        val CLIP_LIGHT = Color(0xFF5B8DEF)
        val CAMERA_COLOR = Color(0xFFE6E8EE)
        val SHOT_COLOR = Color(0xFFEC6A9C)
        val PATH_SHOT = Color(0xFF8A94A8)
        /** The smooth-in choices for a shot, in milliseconds (ADR 0026). */
        val SMOOTH_STEPS = listOf(0L, 500L, 1000L, 2000L)
        val TITLE = Color(0xFF8E5BD6)
        val TITLE_LIGHT = Color(0xFFB08AF0)
        val MUSIC = Color(0xFF3FB984)
        val MARKER = Color(0xFFF5A524)
        val SHAKE = Color(0xFFE8590C)
        val FREEZE = Color(0xFF7FD4FF)
        val TRANSITION = Color(0xFFFFC857)
        val LOOK_COLOR = Color(0xFF4CC9F0)
        val WORLD_COLOR = Color(0xFFF08A4C)
        val SPEED_COLOR = Color(0xFFB892FF)

        /** The Speed lane's range, as powers of two: 0.05x at the bottom to 50x at the top. */
        const val SPEED_LOG_MIN = -4.3219
        const val SPEED_LOG_MAX = 5.6439
        val SWATCHES = intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFD84D.toInt(), 0xFFFF6B6B.toInt(), 0xFF5EC8FF.toInt(), 0xFF7CE38B.toInt(), 0xFFB98CFF.toInt(), 0xFF111111.toInt())
        val CURVES = listOf(CameraKeyframe.Curve.PATH, CameraKeyframe.Curve.SMOOTH, CameraKeyframe.Curve.LINEAR, CameraKeyframe.Curve.HOLD)
        val EASES = listOf(CameraKeyframe.Ease.PATH, CameraKeyframe.Ease.NONE, CameraKeyframe.Ease.IN, CameraKeyframe.Ease.OUT, CameraKeyframe.Ease.IN_OUT)
        const val MIN_SPAN = 1000L
        /** "More" folds and groups that start folded. */
        val MORE_FOLDS = setOf("speed:points", "look:more", "follow:more", "shot")
        /** The whole-clip speeds offered in the Speed list. */
        val SPEED_PRESETS = listOf(0.1, 0.25, 0.5, 1.0, 2.0, 4.0, 10.0, 30.0)
        val WORLD_IDS = listOf("reizo:time_of_day", "reizo:rain", "reizo:thunder")
        val TICKS = longArrayOf(100, 250, 500, 1000, 2000, 5000, 10_000, 30_000, 60_000, 300_000)
    }

    private fun DrawScope.diamond(c: Offset, r: Float, color: Color) {
        val p = Path().apply {
            moveTo(c.x, c.y - r)
            lineTo(c.x + r, c.y)
            lineTo(c.x, c.y + r)
            lineTo(c.x - r, c.y)
            close()
        }
        drawPath(p, color)
    }
}

/** A value OneConfig's slider can draw: never NaN, always inside its range (it rounds the thumb). */
internal fun safeSliderValue(value: Float, min: Float, max: Float): Float =
    if (value.isNaN()) min else value.coerceIn(min, maxOf(min, max))
