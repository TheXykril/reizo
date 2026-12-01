/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.thexykril.reizo.core.storage.RecordingStorage
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.polyfrost.oneconfig.api.ui.v1.components.ConfirmDialog
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.SurfaceKind
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextPromptDialog
import org.polyfrost.oneconfig.api.ui.v1.components.selectableRow
import org.polyfrost.oneconfig.api.ui.v1.components.themedSurface
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigComposeScreen
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.slf4j.LoggerFactory
import java.io.IOException

/**
 * The replay browser on OneConfig's Compose UI (ADR 0017): lists saved recordings and plays,
 * renames or deletes them.
 */
class ComposeBrowserScreen(private val parent: Screen?) :
    OneConfigComposeScreen(Component.translatable("reizo.browser.title"), parent),
    ReplayBrowserView {

    private val log = LoggerFactory.getLogger("Reizo/Browser")
    private val rows = mutableStateListOf<RecordingStorage.Entry>()
    private var selected by mutableIntStateOf(-1)
    private var error by mutableStateOf<String?>(null)
    private var renaming by mutableStateOf<RecordingStorage.Entry?>(null)
    private var deleting by mutableStateOf<RecordingStorage.Entry?>(null)
    private var lastClick = 0L
    private var lastClickRow = -1

    init {
        reload()
    }

    private fun t(key: String, vararg args: Any): String = Component.translatable(key, *args).string

    private fun reload() {
        val keep = selectedEntry()?.path()
        val entries = try {
            Replays.storage().listRecordings()
        } catch (e: IOException) {
            log.warn("Could not list recordings", e)
            error = t("reizo.browser.list_failed")
            listOf()
        }
        rows.clear()
        rows.addAll(entries)
        selected = entries.indexOfFirst { it.path() == keep }
    }

    private fun selectedEntry(): RecordingStorage.Entry? = rows.getOrNull(selected)

    override fun entries(): List<RecordingStorage.Entry> = rows.toList()

    override fun select(index: Int) {
        selected = index
    }

    override fun pressPlay() = play()

    /** Follows OneConfig's (OneClient's) UI scale, as its own menu does. */
    override val uiScale: Float get() = UiScale.factor()

    @Composable
    override fun Content() {
        val theme = OneConfigTheme.current
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 980.dp).fillMaxWidth().fillMaxHeight().themedSurface(SurfaceKind.Panel).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header: the library's name and count, then its tools.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(OneConfigTheme.accent, OneConfigTheme.accent.copy(alpha = 0.6f)))),
                        contentAlignment = Alignment.Center,
                    ) { GlyphIcon(Glyph.FILM, Color.White, 16.dp) }
                    Column(Modifier.weight(1f)) {
                        Text(t("reizo.browser.title"), style = OneConfigTheme.typography.titleSmall)
                        Text(t("reizo.browser.count", rows.size), color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
                    }
                    ToolButton(Glyph.FOLDER, t("reizo.browser.open_folder"), { Replays.openFolder() })
                    ToolButton(Glyph.SETTINGS, t("reizo.browser.settings"), { Replays.openSettings() })
                    ToolDivider()
                    ToolButton(Glyph.CLOSE, t("gui.done"), { dismiss() })
                }

                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    // The list of recordings.
                    Box(Modifier.weight(1.25f).fillMaxHeight()) {
                        if (rows.isEmpty()) {
                            EmptyState(t("reizo.browser.empty"), Modifier.fillMaxSize())
                        } else {
                            val state = rememberLazyListState()
                            ScrollContainer(state, Modifier.fillMaxSize()) {
                                LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    itemsIndexed(rows, key = { _, e -> e.path().toString() }) { index, entry ->
                                        RecordingRow(entry, index == selected) { click(index) }
                                    }
                                }
                            }
                        }
                    }
                    // What is selected, with its actions.
                    Details(Modifier.weight(1f).fillMaxHeight())
                }

                error?.let { Text(it, color = theme.error, style = OneConfigTheme.typography.small) }
            }
        }

        renaming?.let { entry ->
            TextPromptDialog(
                title = t("reizo.browser.rename"),
                initial = entry.metadata().name,
                onConfirm = { name ->
                    renaming = null
                    try {
                        Replays.storage().rename(entry.path(), name)
                    } catch (e: Exception) {
                        log.warn("Rename failed", e)
                        error = t("reizo.browser.rename_failed")
                    }
                    reload()
                },
                onDismiss = { renaming = null },
                validate = { if (it.isBlank()) "" else null },
            )
        }
        deleting?.let { entry ->
            ConfirmDialog(
                title = t("reizo.browser.delete_question"),
                text = t("reizo.browser.delete_warning", entry.metadata().name),
                confirmLabel = t("reizo.browser.delete"),
                onConfirm = {
                    deleting = null
                    try {
                        Replays.storage().delete(entry.path())
                    } catch (e: Exception) {
                        log.warn("Delete failed", e)
                        error = t("reizo.browser.delete_failed")
                    }
                    reload()
                },
                onDismiss = { deleting = null },
                danger = true,
            )
        }
    }

    /** One recording: its tile, name, when and where, and length. */
    @Composable
    private fun RecordingRow(entry: RecordingStorage.Entry, isSelected: Boolean, onClick: () -> Unit) {
        val theme = OneConfigTheme.current
        val m = entry.metadata()
        Row(
            Modifier.fillMaxWidth()
                .selectableRow(isSelected, onClick, m.name)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Tile(entry, Modifier.width(112.dp).height(63.dp), small = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(m.name, style = OneConfigTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    Replays.recordedLine(m),
                    color = theme.textColorSecondary,
                    style = OneConfigTheme.typography.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (Replays.playable(entry)) {
                    Text(Replays.detailsLine(entry), color = theme.textColorSecondary, style = OneConfigTheme.typography.caption, maxLines = 1)
                } else {
                    Text(t("reizo.browser.other_version", m.minecraftVersion), color = theme.error, style = OneConfigTheme.typography.caption, maxLines = 1)
                }
            }
        }
    }

    /**
     * A recording's tile: a gradient picked from its name (so each keeps its look), the film mark,
     * and its length in the corner, like a media bin.
     */
    @Composable
    private fun Tile(entry: RecordingStorage.Entry, modifier: Modifier, small: Boolean) {
        val m = entry.metadata()
        val hue = ((m.name.hashCode() % 360) + 360) % 360
        val a = Color.hsv(hue.toFloat(), 0.55f, 0.55f)
        val b = Color.hsv(((hue + 40) % 360).toFloat(), 0.65f, 0.28f)
        Box(modifier.clip(RoundedCornerShape(if (small) 6.dp else 10.dp)).background(Brush.linearGradient(listOf(a, b)))) {
            Canvas(Modifier.matchParentSize()) {
                // Soft light from the top, and the film mark in the middle.
                drawRect(sheen(0f, size.height, 0.18f))
                val side = size.minDimension * if (small) 0.42f else 0.3f
                glyph(Glyph.FILM, Color.White.copy(alpha = 0.85f), side, Offset((size.width - side) / 2, (size.height - side) / 2))
            }
            Text(
                Replays.duration(m.durationMs),
                Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White,
                style = OneConfigTheme.typography.caption,
            )
            if (m.markers.isNotEmpty()) {
                Row(
                    Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlyphIcon(Glyph.FLAG, Color(0xFFF5A524), 10.dp)
                    Text(" " + m.markers.size, color = Color.White, style = OneConfigTheme.typography.caption)
                }
            }
        }
    }

    /** The selected recording, large, with its facts and actions. */
    @Composable
    private fun Details(modifier: Modifier) {
        val theme = OneConfigTheme.current
        val row = selectedEntry()
        Column(
            modifier.clip(RoundedCornerShape(10.dp)).background(theme.componentBackground.copy(alpha = 0.5f)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (row == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlyphIcon(Glyph.FILM, theme.textColorSecondary.copy(alpha = 0.6f), 32.dp)
                        Text(t("reizo.browser.pick"), color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
                    }
                }
            } else {
                val m = row.metadata()
                Tile(row, Modifier.fillMaxWidth().aspectRatio(16f / 9f), small = false)
                Text(m.name, style = OneConfigTheme.typography.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Fact(Glyph.CLOCK, t("reizo.browser.fact.length"), Replays.duration(m.durationMs))
                Fact(Glyph.WORLD, t("reizo.browser.fact.where"), Replays.recordedLine(m))
                Fact(Glyph.DISK, t("reizo.browser.fact.size"), Replays.size(row.sizeBytes()) + "  \u00b7  " + m.minecraftVersion)
                Fact(Glyph.FLAG, t("reizo.browser.fact.markers"), m.markers.size.toString())
                Spacer(Modifier.weight(1f))
                if (!Replays.playable(row)) {
                    Text(t("reizo.browser.other_version", m.minecraftVersion), color = theme.error, style = OneConfigTheme.typography.small)
                }
                TextButton(
                    t("reizo.browser.play"),
                    { play() },
                    Modifier.fillMaxWidth(),
                    style = ControlStyle.Primary,
                    enabled = Replays.playable(row),
                    fillWidth = true,
                    leading = { GlyphIcon(Glyph.PLAY, theme.accentTextColor, 13.dp) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        t("reizo.browser.rename"),
                        { renaming = row },
                        Modifier.weight(1f),
                        fillWidth = true,
                        leading = { GlyphIcon(Glyph.PENCIL, theme.textColor, 13.dp) },
                    )
                    TextButton(
                        t("reizo.browser.delete"),
                        { deleting = row },
                        Modifier.weight(1f),
                        style = ControlStyle.Danger,
                        fillWidth = true,
                        leading = { GlyphIcon(Glyph.TRASH, theme.error, 13.dp) },
                    )
                }
            }
        }
    }

    @Composable
    private fun Fact(glyph: Glyph, label: String, value: String) {
        val theme = OneConfigTheme.current
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlyphIcon(glyph, theme.textColorSecondary, 13.dp)
            Text(label, Modifier.width(70.dp), color = theme.textColorSecondary, style = OneConfigTheme.typography.small)
            Text(value, Modifier.weight(1f), style = OneConfigTheme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    /** Selects a row; a second click on the same row within 250 ms plays it. */
    private fun click(index: Int) {
        val now = System.currentTimeMillis()
        val again = index == lastClickRow && now - lastClick < 250
        selected = index
        lastClick = now
        lastClickRow = index
        if (again) play()
    }

    private fun play() {
        val entry = selectedEntry() ?: return
        if (!Replays.playable(entry)) return
        val mc = Minecraft.getInstance()
        try {
            ReplayPlayback.start(mc, entry.path())
        } catch (e: Exception) {
            log.warn("Could not play {}", entry.path(), e)
            error = t("reizo.browser.play_failed", e.message.toString())
            mc.setScreen(this)
        }
    }
}
