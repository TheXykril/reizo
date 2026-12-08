package io.github.thexykril.reizo.fabric.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.Select
import org.polyfrost.oneconfig.api.ui.v1.components.Slider
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/*
 * The editor's inspector (right panel) is built from a few pieces, so that every group lines up
 * the same way, as in the properties panels of design and video tools:
 *
 * - a section is a soft card with a header (fold chevron, icon, title, help, actions);
 * - a property row is a fixed label column, the control, and a narrow trailing column that
 *   holds the row's keyframe diamond or reset button (empty, but kept, when there is none), so
 *   that labels, controls and diamonds each form one straight column down the panel;
 * - many-way choices are drop-down lists, not grids of buttons;
 * - explanations live in a hover tip behind an (i), not in paragraphs under the controls;
 * - rarely used settings wait behind a "More" fold.
 */

/** Sizes shared by every inspector row. */
internal object InspectorMetrics {
    /** The label column: wide enough for "Temperature" or "Smoothness" at the small size. */
    val LABEL: Dp = 80.dp

    /** The trailing column for a keyframe diamond or a reset button. */
    val TRAILING: Dp = 22.dp

    /** The value text after a slider. */
    val VALUE: Dp = 40.dp

    /** The least height of a row, so rows with and without a field line up. */
    val ROW: Dp = 26.dp
}

/** A section of the inspector: a soft card that folds from its header. */
@Composable
internal fun InspectorSection(
    title: String,
    glyph: Glyph?,
    open: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    subtitle: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val theme = OneConfigTheme.current
    // The pointer handler outlives a composition: always call the newest action.
    val toggle by rememberUpdatedState(onToggle)
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(sectionBackground()),
    ) {
        Row(
            Modifier.fillMaxWidth().height(32.dp).pointerInput(Unit) { detectTapGestures { toggle() } }.padding(start = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GlyphIcon(if (open) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT, theme.textColorSecondary, 12.dp)
            if (glyph != null) GlyphIcon(glyph, OneConfigTheme.accent, 14.dp)
            Text(title, style = OneConfigTheme.typography.smallMedium, maxLines = 1)
            if (subtitle != null) {
                FitText(subtitle, Modifier.weight(1f), color = theme.textColorSecondary, style = OneConfigTheme.typography.caption)
            } else {
                Box(Modifier.weight(1f))
            }
            if (help != null) InfoTip(help)
            actions?.invoke(this)
        }
        if (open) {
            Column(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content,
            )
        }
    }
}

/** The card colour of a section: a step up from the panel, in the theme's own colours. */
@Composable
internal fun sectionBackground(): Color = OneConfigTheme.current.componentBackground.copy(alpha = 0.38f)

/** A help tip: an (i) that shows [text] when hovered. */
@Composable
internal fun InfoTip(text: String) {
    org.polyfrost.oneconfig.api.ui.v1.components.TooltipBox(text) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.INFO, OneConfigTheme.current.textColorSecondary.copy(alpha = 0.8f), 13.dp)
        }
    }
}

/**
 * One property: its label, its control, and the trailing column ([trailing], or empty). Rows
 * line up down the whole panel.
 */
@Composable
internal fun PropRow(
    label: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = InspectorMetrics.ROW),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FitText(label, Modifier.width(InspectorMetrics.LABEL), color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.small)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
        Box(Modifier.width(InspectorMetrics.TRAILING), contentAlignment = Alignment.Center) { trailing?.invoke() }
    }
}

/** A slider row: label, slider, the value as text, and the trailing column. */
@Composable
internal fun SliderRow(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    valueText: String,
    trailing: (@Composable () -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    PropRow(label, trailing) {
        Slider(safeSliderValue(value, min, max), onChange, Modifier.weight(1f), min..max, size = ControlSize.Compact)
        Text(
            valueText,
            Modifier.width(InspectorMetrics.VALUE),
            style = OneConfigTheme.typography.small,
            maxLines = 1,
            textAlign = TextAlign.End,
        )
    }
}

/** A drop-down row: label, a list of [options], and the trailing column. */
@Composable
internal fun <T> ChoiceRow(
    label: String,
    options: List<T>,
    selected: T,
    name: (T) -> String,
    trailing: (@Composable () -> Unit)? = null,
    onSelect: (T) -> Unit,
) {
    PropRow(label, trailing) {
        Select(
            selected = selected,
            options = options,
            onSelect = onSelect,
            modifier = Modifier.weight(1f),
            label = name,
            size = ControlSize.Compact,
        )
    }
}

/** A read-only row: label and value. */
@Composable
internal fun ValueRow(label: String, value: String) {
    PropRow(label) {
        Text(value, Modifier.weight(1f), style = OneConfigTheme.typography.small, maxLines = 1, textAlign = TextAlign.End)
    }
}

/**
 * A group of numbers that belong together (a position, a rotation): its label above, then the
 * fields across the whole width, where each has room for its value.
 */
@Composable
internal fun VectorRow(label: String, content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1)
        Row(
            Modifier.fillMaxWidth().padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

/** A quiet heading inside a section, above a few related rows. */
@Composable
internal fun SubHeading(text: String, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp, end = InspectorMetrics.TRAILING + 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text.uppercase(),
            Modifier.weight(1f),
            color = OneConfigTheme.current.textColorSecondary.copy(alpha = 0.75f),
            style = OneConfigTheme.typography.caption,
            maxLines = 1,
        )
        trailing?.invoke(this)
    }
}

/** A "More" fold inside a section, for settings most edits never need. */
@Composable
internal fun MoreFold(label: String, open: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val theme = OneConfigTheme.current
    val toggle by rememberUpdatedState(onToggle)
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp).clip(RoundedCornerShape(6.dp)).pointerInput(Unit) { detectTapGestures { toggle() } }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GlyphIcon(if (open) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT, theme.textColorSecondary, 11.dp)
        Text(label, color = theme.textColorSecondary, style = OneConfigTheme.typography.small, maxLines = 1)
    }
    if (open) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

/** A short line of quiet text inside a section, such as an empty state. */
@Composable
internal fun Hint(text: String) {
    Text(text, Modifier.padding(end = InspectorMetrics.TRAILING), color = OneConfigTheme.current.textColorSecondary, style = OneConfigTheme.typography.caption)
}
