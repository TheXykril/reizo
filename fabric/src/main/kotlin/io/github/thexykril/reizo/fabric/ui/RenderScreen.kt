/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mojang.blaze3d.platform.InputConstants
import io.github.thexykril.reizo.fabric.export.ExportControls
import io.github.thexykril.reizo.fabric.export.RenderJob
import io.github.thexykril.reizo.fabric.export.RenderProgressView
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.polyfrost.compose.backend.PolyImageBitmap
import org.polyfrost.compose.render.PolyBitmap
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.ProgressBar
import org.polyfrost.oneconfig.api.ui.v1.components.SurfaceKind
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.themedSurface
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigComposeScreen
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/**
 * The render screen (ADR 0027): shown from the moment an export starts until it ends, in place of
 * the editor. Each frame is captured before this screen is drawn, so it never shows in the video.
 * It shows a live picture of the frames, the progress, the time left and the file, and cancels.
 */
class RenderScreen(private val back: Screen?) :
    OneConfigComposeScreen(Component.translatable("reizo.render.title"), back),
    RenderProgressView {

    override val blurBackground: Boolean get() = false
    override val panoramaBackground: Boolean get() = false
    override val dimBackground: Boolean get() = false
    override val pausesGame: Boolean get() = false
    override val closeOnEscape: Boolean get() = false

    /** Follows OneConfig's (OneClient's) UI scale, as its own menu does. */
    override val uiScale: Float get() = UiScale.factor()

    /**
     * The game's blur point sits between the world (with the HUD) and this screen: the export takes
     * its frame there (ExportSession.beforeScreen), and the blur itself is skipped.
     */
    override val underlay: ((GuiGraphics) -> Unit)? = { g ->
        try {
            g.blurBeforeThisStratum()
        } catch (e: IllegalStateException) {
            // Already asked for this frame.
        }
        //? if <1.21.11 {
        /*// Before 1.21.11 the underlay is drawn in a GUI pass of its own, and the game reaches its
        // blur point only when something is drawn after it: an invisible pixel makes sure it does.
        g.fill(0, 0, 1, 1, 0)
        *///?}
    }

    private fun t(key: String, vararg args: Any): String = Component.translatable(key, *args).string

    /** When Cancel was pressed once; a second press within three seconds cancels. */
    private var armedAt = 0L

    /** The phase shown on the last frame, for tests. */
    @Volatile
    var shownPhase: RenderJob.Phase? = null
        private set

    /** The percent shown on the last frame, for tests. */
    @Volatile
    var shownPercent: Int = -1
        private set

    @Composable
    override fun Content() {
        var frame by remember { mutableLongStateOf(0L) }
        var armed by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                withFrameMillis {
                    frame++
                    armed = if (armedAt != 0L && System.currentTimeMillis() - armedAt < 3000) 1 else 0
                }
            }
        }
        frame.let { }
        val job = RenderJob.current() ?: return
        val theme = OneConfigTheme.current
        val phase = job.phase()
        val progress = job.progress().toFloat()
        shownPhase = phase
        shownPercent = (progress * 100).toInt()
        // The whole window, opaque: the world under it is the frame being captured.
        val accent = OneConfigTheme.accent
        // The window's bars around the scaled picture take the page's colour (ExportPresentMixin).
        io.github.thexykril.reizo.fabric.export.ExportSession.windowBarColor(
            theme.pageBackground.copy(alpha = 1f).toArgb())
        Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Rendering larger than the window: the game draws into the export's size and the window
        // shows its bottom-left part, so the screen keeps to that part.
        val shown = ExportControls.visibleFraction()
        Box(
            Modifier.fillMaxWidth(shown[0]).fillMaxHeight(shown[1]).align(Alignment.BottomStart)
                .background(theme.pageBackground.copy(alpha = 1f)),
            contentAlignment = Alignment.Center,
        ) {
            // A soft glow of the accent behind the card.
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width / 2, size.height * 0.42f),
                        radius = size.minDimension * 0.75f,
                    ),
                    radius = size.minDimension * 0.75f,
                    center = Offset(size.width / 2, size.height * 0.42f),
                )
            }
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(24.dp).themedSurface(SurfaceKind.Panel).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // The job is the same object every frame, so each part gets the values it shows:
                // Compose skips a part whose arguments did not change.
                val done = job.framesDone()
                val elapsed = job.elapsedMs()
                Header(job, phase, job.width(), job.part())
                // The preview gives way first when the window is short, so the controls always fit.
                Preview(job, phase, Modifier.fillMaxWidth().weight(1f, fill = false), job.preview()?.version() ?: 0, done)
                ProgressRow(job, phase, progress, job.remainingMs(), elapsed)
                Stats(job, done, elapsed, job.framesPerSecond(), job.bytesWritten(), phase)
                Footer(job, phase, armed == 1)
            }
        }
        }
    }

    @Composable
    private fun Header(job: RenderJob, phase: RenderJob.Phase, width: Int, part: Int) {
        val theme = OneConfigTheme.current
        val tone = when (phase) {
            RenderJob.Phase.DONE -> theme.success
            RenderJob.Phase.FAILED -> theme.error
            RenderJob.Phase.CANCELLED -> theme.warning
            else -> OneConfigTheme.accent
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(listOf(tone, tone.copy(alpha = 0.6f)))),
                contentAlignment = Alignment.Center,
            ) {
                GlyphIcon(
                    when (phase) {
                        RenderJob.Phase.DONE -> Glyph.FILM
                        RenderJob.Phase.FAILED, RenderJob.Phase.CANCELLED -> Glyph.CLOSE
                        else -> Glyph.EXPORT
                    },
                    Color.White,
                    18.dp,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(title(phase), style = OneConfigTheme.typography.titleSmall)
                Text(
                    job.output().fileName.toString(),
                    color = theme.textColorSecondary,
                    style = OneConfigTheme.typography.caption,
                    maxLines = 1,
                )
            }
            if (job.partCount() > 1 && !phase.ended()) {
                Badge(t("reizo.render.clip", part + 1, job.partCount()), glyph = Glyph.FILM)
            }
            val size = if (width > 0) "${job.width()}×${job.height()}" else null
            Badge(listOfNotNull(size, "${job.fps()} fps", job.format()).joinToString("  ·  "))
        }
    }

    private fun title(phase: RenderJob.Phase): String = t(
        when (phase) {
            RenderJob.Phase.PREPARING -> "reizo.render.preparing"
            RenderJob.Phase.RENDERING -> "reizo.render.rendering"
            RenderJob.Phase.FINISHING -> "reizo.render.finishing"
            RenderJob.Phase.JOINING -> "reizo.render.joining"
            RenderJob.Phase.MUSIC -> "reizo.render.music"
            RenderJob.Phase.DONE -> "reizo.render.done"
            RenderJob.Phase.FAILED -> "reizo.render.failed"
            RenderJob.Phase.CANCELLED -> "reizo.render.cancelled"
        },
    )

    private var previewVersion = -1
    private var previewImage: ImageBitmap? = null

    /** The last rendered frame as an image, made again when a newer one arrives. */
    private fun previewImage(job: RenderJob, version: Int): ImageBitmap? {
        val p = job.preview() ?: return previewImage
        if (version != previewVersion) {
            previewVersion = p.version()
            previewImage = try {
                PolyImageBitmap(PolyBitmap(p.width(), p.height(), p.rgba()))
            } catch (e: Throwable) {
                null
            }
        }
        return previewImage
    }

    /** The last rendered frame, as it goes into the video, with a live mark while rendering. */
    @Composable
    private fun Preview(job: RenderJob, phase: RenderJob.Phase, modifier: Modifier, version: Int, done: Long) {
        val theme = OneConfigTheme.current
        val image = previewImage(job, version)
        val aspect = when {
            job.width() > 0 -> job.width().toFloat() / job.height()
            image != null -> image.width.toFloat() / image.height
            else -> 16f / 9f
        }.coerceIn(0.4f, 3f)
        Box(
            modifier.heightIn(max = 300.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.aspectRatio(aspect).clip(RoundedCornerShape(10.dp)).background(Color.Black)
                    .border(1.dp, theme.borderColor, RoundedCornerShape(10.dp)),
            ) {
                if (image != null) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawImage(
                            image,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(image.width, image.height),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(size.width.toInt() + 1, size.height.toInt() + 1),
                        )
                    }
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        ProgressBar(null, Modifier.width(120.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(t("reizo.render.waiting"), color = Color.White.copy(alpha = 0.7f), style = OneConfigTheme.typography.small)
                    }
                }
                if (phase == RenderJob.Phase.RENDERING) {
                    // A pulsing dot, as a camera's record light.
                    val pulse = 0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(System.currentTimeMillis() / 420.0)).toFloat()
                    Row(
                        Modifier.padding(10.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFF4D4D).copy(alpha = pulse)))
                        Spacer(Modifier.width(6.dp))
                        Text(t("reizo.render.live"), color = Color.White, style = OneConfigTheme.typography.captionMedium)
                    }
                    Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text(videoTime(job, done), color = Color.White, style = OneConfigTheme.typography.captionMedium)
                    }
                }
            }
        }
    }

    /** Where in the video the render is: time rendered so far over the video's length. */
    private fun videoTime(job: RenderJob, done: Long): String {
        val fps = maxOf(1, job.fps())
        val total = job.totalFrames() * 1000 / fps
        return ReplayHud.time(done * 1000 / fps) + " / " + ReplayHud.time(total)
    }

    @Composable
    private fun ProgressRow(job: RenderJob, phase: RenderJob.Phase, progress: Float, left: Long, elapsed: Long) {
        val theme = OneConfigTheme.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${(progress * 100).toInt()}%", style = OneConfigTheme.typography.display)
                Spacer(Modifier.weight(1f))
                Text(
                    when {
                        phase == RenderJob.Phase.DONE -> t("reizo.render.took", duration(elapsed))
                        phase.ended() -> ""
                        phase == RenderJob.Phase.PREPARING -> t("reizo.render.starting")
                        left < 0 -> t("reizo.render.estimating")
                        else -> t("reizo.render.left", duration(left))
                    },
                    color = theme.textColorSecondary,
                    style = OneConfigTheme.typography.body,
                )
            }
            val tint = when (phase) {
                RenderJob.Phase.DONE -> theme.success
                RenderJob.Phase.FAILED -> theme.error
                RenderJob.Phase.CANCELLED -> theme.warning
                else -> OneConfigTheme.accent
            }
            ProgressBar(
                if (phase == RenderJob.Phase.JOINING || phase == RenderJob.Phase.MUSIC) null else progress,
                Modifier.fillMaxWidth(),
                tint = tint,
                thickness = 8.dp,
            )
        }
    }

    @Composable
    private fun Stats(job: RenderJob, done: Long, elapsed: Long, fps: Double, written: Long, phase: RenderJob.Phase) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(Glyph.FILM, t("reizo.render.frames"), "%,d / %,d".format(done, job.totalFrames()))
            Stat(Glyph.CLOCK, t("reizo.render.elapsed"), duration(elapsed))
            Stat(
                Glyph.PLAY,
                t("reizo.render.speed"),
                if (fps <= 0 || phase.ended()) "—" else "%.1f fps  ·  %.2f×".format(fps, fps / maxOf(1, job.fps())),
            )
            Stat(Glyph.DISK, t("reizo.render.size"), bytes(written))
        }
    }

    @Composable
    private fun RowScope.Stat(glyph: Glyph, label: String, value: String) {
        val theme = OneConfigTheme.current
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(theme.componentBackground.copy(alpha = 0.45f)).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlyphIcon(glyph, theme.textColorSecondary, 12.dp)
                Text(label.uppercase(), color = theme.textColorSecondary, style = OneConfigTheme.typography.eyebrow, maxLines = 1)
            }
            Text(value, style = OneConfigTheme.typography.bodyMedium, maxLines = 1)
        }
    }

    @Composable
    private fun Footer(job: RenderJob, phase: RenderJob.Phase, armed: Boolean) {
        val theme = OneConfigTheme.current
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val note = when {
                phase == RenderJob.Phase.FAILED -> job.error() ?: ""
                phase == RenderJob.Phase.DONE -> t("reizo.render.saved")
                phase.ended() -> ""
                armed -> t("reizo.render.cancel_again")
                else -> t("reizo.render.hint")
            }
            Text(
                note,
                Modifier.weight(1f),
                color = if (phase == RenderJob.Phase.FAILED || armed) theme.error else theme.textColorSecondary,
                style = OneConfigTheme.typography.small,
                maxLines = 2,
            )
            if (phase.ended()) {
                TextButton(
                    t("reizo.render.open_folder"),
                    { openFolder() },
                    leading = { GlyphIcon(Glyph.FOLDER, theme.textColor, 14.dp) },
                )
                TextButton(
                    t(if (back is EditorView) "reizo.render.back_editor" else "gui.done"),
                    { close() },
                    style = ControlStyle.Primary,
                )
            } else {
                TextButton(
                    t(if (armed) "reizo.render.cancel_confirm" else "gui.cancel"),
                    { pressCancel() },
                    style = if (armed) ControlStyle.DangerFilled else ControlStyle.Danger,
                    leading = { GlyphIcon(Glyph.CLOSE, if (armed) Color.White else theme.error, 14.dp) },
                )
            }
        }
    }

    /** First press arms, a second within three seconds cancels: an hour's render is not lost to a slip. */
    fun pressCancel() {
        val now = System.currentTimeMillis()
        if (armedAt != 0L && now - armedAt < 3000) {
            armedAt = 0L
            ExportControls.cancel()
            close()
        } else {
            armedAt = now
        }
    }

    /** Back to the editor (or the game). */
    fun close() {
        val job = RenderJob.current()
        if (job != null && !job.phase().ended()) return
        val mc = Minecraft.getInstance()
        val reizo = back != null && back.javaClass.name.startsWith("io.github.thexykril.reizo.")
        mc.setScreen(if (reizo && ReplayPlayback.isActive()) back else null)
    }

    private fun openFolder() {
        ExportControls.openFolder()
    }

    override fun handleKeyPressed(keyCode: Int, modifiers: Int): Boolean {
        if (keyCode == InputConstants.KEY_ESCAPE) {
            val job = RenderJob.current()
            if (job == null || job.phase().ended()) close() else pressCancel()
            return true
        }
        return super.handleKeyPressed(keyCode, modifiers)
    }

    private companion object {
        fun duration(ms: Long): String {
            val s = maxOf(0L, ms / 1000)
            return when {
                s >= 3600 -> "%d h %02d min".format(s / 3600, s / 60 % 60)
                s >= 60 -> "%d min %02d s".format(s / 60, s % 60)
                else -> "$s s"
            }
        }

        fun bytes(b: Long): String = when {
            b <= 0 -> "—"
            b >= 1L shl 30 -> "%.2f GB".format(b / 1073741824.0)
            b >= 1L shl 20 -> "%.1f MB".format(b / 1048576.0)
            else -> "%d KB".format(maxOf(1L, b / 1024))
        }
    }
}
