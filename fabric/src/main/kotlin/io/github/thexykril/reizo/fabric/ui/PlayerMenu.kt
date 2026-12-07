/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.thexykril.reizo.core.camera.CameraShot
import io.github.thexykril.reizo.fabric.playback.ReplayCamera
import io.github.thexykril.reizo.fabric.playback.ReplayEntityHider
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import org.polyfrost.oneconfig.api.ui.v1.components.SurfaceKind
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.themedSurface
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigComposeScreen
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

private fun tr(key: String, vararg args: Any): String = Component.translatable(key, *args).string

/**
 * The right-click menu on a player in a replay (ADR 0025): follow them, look through their eyes,
 * hide them, or put a shot of them on the camera track. [onDone] runs after any choice.
 */
@Composable
internal fun PlayerMenuCard(player: Player, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val mc = Minecraft.getInstance()
    val theme = OneConfigTheme.current
    val accent = OneConfigTheme.accent
    val recorded = ReplayCamera.isRecordedPlayer(mc, player)
    val name = PlayerActions.name(player)
    val following = PlayerActions.isOn(mc, player, ReplayCamera.Mode.FOLLOW)
    val viewing = PlayerActions.isOn(mc, player, ReplayCamera.Mode.POV)
    val hidden = ReplayEntityHider.isHidden(player)
    fun run(action: () -> Unit): () -> Unit = { action(); onDone() }
    Column(
        modifier.width(244.dp).themedSurface(SurfaceKind.Popup).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        // Who: a coloured initial (players tell apart at a glance), the name and what they are.
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(nameColor(name)),
                contentAlignment = Alignment.Center,
            ) {
                Text(name.take(1).uppercase(), color = Color.White, style = OneConfigTheme.typography.smallMedium)
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                FitText(name, color = theme.textColor, style = OneConfigTheme.typography.bodyMedium)
                Text(
                    if (recorded) tr("reizo.player.recorded") else tr("reizo.player.distance", "%.0f".format(distance(mc, player))),
                    color = theme.textColorSecondary,
                    style = OneConfigTheme.typography.caption,
                    maxLines = 1,
                )
            }
        }
        MenuLine()
        MenuItem(Glyph.CAMERA, tr("reizo.player.follow"), checked = following, onClick = run { PlayerActions.view(mc, player, ReplayCamera.Mode.FOLLOW) })
        MenuItem(Glyph.EYE, tr("reizo.player.pov"), checked = viewing, onClick = run { PlayerActions.view(mc, player, ReplayCamera.Mode.POV) })
        MenuItem(Glyph.EYE_OFF, if (hidden) tr("reizo.player.show") else tr("reizo.player.hide"), onClick = run { PlayerActions.toggleHidden(mc, player) })
        MenuLine()
        Text(
            tr("reizo.player.track"),
            Modifier.padding(start = 10.dp, top = 4.dp, bottom = 2.dp),
            color = theme.textColorSecondary,
            style = OneConfigTheme.typography.caption,
        )
        MenuItem(Glyph.PLUS, tr("reizo.player.shot.follow"), tint = accent, onClick = run { PlayerActions.addShot(mc, player, CameraShot.Kind.FOLLOW) })
        MenuItem(Glyph.PLUS, tr("reizo.player.shot.pov"), tint = accent, onClick = run { PlayerActions.addShot(mc, player, CameraShot.Kind.POV) })
        MenuItem(Glyph.TEXT, tr("reizo.player.name_tag"), tint = accent, onClick = run { PlayerActions.addPlayerTitle(mc, player, io.github.thexykril.reizo.core.timeline.Title.Preset.NAME_TAG) })
        MenuItem(Glyph.TEXT, tr("reizo.player.lower_third"), tint = accent, onClick = run { PlayerActions.addPlayerTitle(mc, player, io.github.thexykril.reizo.core.timeline.Title.Preset.LOWER_THIRD) })
        MenuLine()
        Text(
            tr("reizo.move.section"),
            Modifier.padding(start = 10.dp, top = 4.dp, bottom = 2.dp),
            color = theme.textColorSecondary,
            style = OneConfigTheme.typography.caption,
        )
        CameraMoveGrid(onPick = { move -> PlayerActions.addMove(mc, player, move); onDone() })
        if (ReplayCamera.wanted() != ReplayCamera.Mode.FREE) {
            MenuLine()
            MenuItem(Glyph.CLOSE, tr("reizo.player.free"), hint = "Shift", onClick = run { PlayerActions.free(mc) })
        }
    }
}

/**
 * The ready-made camera moves (ADR 0028) as a grid of small buttons; [onPick] gets the chosen one.
 */
@Composable
internal fun CameraMoveGrid(onPick: (io.github.thexykril.reizo.core.camera.CameraMoves.Move) -> Unit, modifier: Modifier = Modifier) {
    val moves = io.github.thexykril.reizo.core.camera.CameraMoves.Move.entries
    Column(modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for (row in moves.chunked(3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (m in row) MoveChip(tr("reizo.move." + m.name.lowercase()), Modifier.weight(1f)) { onPick(m) }
            }
        }
    }
}

@Composable
private fun MoveChip(label: String, modifier: Modifier, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    var hover by remember { mutableStateOf(false) }
    Box(
        modifier.height(26.dp).clip(RoundedCornerShape(6.dp))
            .background(if (hover) OneConfigTheme.accent.copy(alpha = 0.35f) else theme.componentBackground)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        when (e.type) {
                            PointerEventType.Enter -> hover = true
                            PointerEventType.Exit -> hover = false
                            else -> {}
                        }
                    }
                }
            }
            .pointerInput(onClick) { detectTapGestures { onClick() } },
        contentAlignment = Alignment.Center,
    ) {
        FitText(label, Modifier.padding(horizontal = 4.dp), color = theme.textColor, style = OneConfigTheme.typography.caption)
    }
}

/** One menu row: a glyph, the label, a check or a key hint; highlighted under the pointer. */
@Composable
private fun MenuItem(glyph: Glyph, label: String, checked: Boolean = false, hint: String? = null, tint: Color? = null, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    var hover by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(6.dp))
            .background(if (hover) theme.componentBackground else Color.Transparent)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        when (e.type) {
                            PointerEventType.Enter -> hover = true
                            PointerEventType.Exit -> hover = false
                            else -> {}
                        }
                    }
                }
            }
            .pointerInput(onClick) { detectTapGestures { onClick() } }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphIcon(glyph, tint ?: if (checked) OneConfigTheme.accent else theme.textColorSecondary, 14.dp)
        Spacer(Modifier.width(10.dp))
        FitText(label, Modifier.weight(1f), color = theme.textColor, style = OneConfigTheme.typography.small)
        if (checked) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(OneConfigTheme.accent))
        } else if (hint != null) {
            Text(hint, color = theme.textColorSecondary, style = OneConfigTheme.typography.caption, maxLines = 1)
        }
    }
}

@Composable
private fun MenuLine() {
    Box(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(1.dp).background(OneConfigTheme.current.borderColor))
}

private fun distance(mc: Minecraft, player: Player): Double {
    val pose = io.github.thexykril.reizo.fabric.compat.Compat.cameraPose(mc) ?: return 0.0
    return player.position().distanceTo(net.minecraft.world.phys.Vec3(pose[0], pose[1], pose[2]))
}

/** A steady colour per name, so the same player always looks the same on menus and the track. */
internal fun nameColor(name: String): Color {
    val hue = ((name.hashCode() and 0x7fffffff) % 360).toFloat()
    return Color.hsl(hue, 0.55f, 0.48f)
}

/**
 * A player menu placed at a point of the screen ([at], window pixels), kept inside it. A click
 * anywhere else closes it.
 */
@Composable
internal fun PlayerMenuOverlay(player: Player, at: IntOffset, onClose: () -> Unit) {
    var menuSize by remember { mutableStateOf(IntSize.Zero) }
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } },
    ) {
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        val x = at.x.coerceIn(0, maxOf(0, maxW - menuSize.width))
        val y = at.y.coerceIn(0, maxOf(0, maxH - menuSize.height))
        PlayerMenuCard(
            player,
            onClose,
            Modifier.offset { IntOffset(x, y) }.onSizeChanged { menuSize = it }
                // Clicks on the card stay on the card.
                .pointerInput(Unit) { detectTapGestures { } },
        )
    }
}

/**
 * The player menu over the replay itself (no editor): opened by right-clicking a player, at the
 * crosshair. The world keeps playing behind it.
 */
class PlayerMenuScreen(private val player: Player) :
    OneConfigComposeScreen(Component.translatable("reizo.player.menu"), null) {
    override val blurBackground: Boolean get() = false
    override val panoramaBackground: Boolean get() = false
    override val dimBackground: Boolean get() = false
    override val pausesGame: Boolean get() = false
    override val uiScale: Float get() = UiScale.factor()

    @Composable
    override fun Content() {
        if (ReplayPlayback.current() == null || !player.isAlive) {
            dismiss()
            return
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Just right of and below the crosshair, like a context menu at the pointer.
            val at = IntOffset(constraints.maxWidth / 2 + 12, constraints.maxHeight / 2 + 12)
            PlayerMenuOverlay(player, at) { dismiss() }
        }
    }
}
