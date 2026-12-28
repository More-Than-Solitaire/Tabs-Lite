package com.gbros.tabslite.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagChipColors
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.ui.theme.AppTheme

/** What a tag's chip is drawn with, in the app's light or dark theme */
class TagChipStyle(
    /** What the chip is filled with */
    val background: Color,
    /** Its text and icons */
    val content: Color,
)

/** The style of a chip for a tag with the color [hex] ([SongTag.color]) */
@Composable
fun tagChipStyle(hex: String): TagChipStyle {
    // the app's own theme, which can differ from the system's
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(hex, dark) {
        val colors = TagChipColors.of(hex, dark)
        TagChipStyle(Color(OPAQUE or colors.background), Color(OPAQUE or colors.text))
    }
}

/** The alpha of a color without any transparency */
private const val OPAQUE = 0xFF000000.toInt()

/** A small chip that only shows a tag called [name] with the color [color] */
@Composable
fun TagLabel(name: String, color: String, modifier: Modifier = Modifier) {
    val style = tagChipStyle(color)
    Text(
        text = name,
        style = MaterialTheme.typography.labelMedium,
        color = style.content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.background(style.background, MaterialTheme.shapes.small).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** The [tags] of a song in a list, on one line that ends with an ellipsis if there's no room for all of them; screen readers read every one */
@Composable
fun TagLabelLine(tags: List<SongTag>, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.song_tags_description, tags.joinToString { it.name })
    Layout(
        content = {
            Text("\u2026", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (tag in tags) TagLabel(tag.name, tag.color)
        },
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    ) { measurables, constraints ->
        val gap = 4.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val more = measurables.first().measure(loose)
        val chips = measurables.drop(1).map { it.measure(loose) }
        // where each chip ends if they're all shown
        val ends = chips.runningFold(-gap) { end, chip -> end + gap + chip.width }.drop(1)
        val fitsAll = ends.last() <= constraints.maxWidth
        val shown = if (fitsAll) chips.size else ends.count { it + gap + more.width <= constraints.maxWidth }.coerceAtLeast(1)
        val height = chips.maxOf { it.height }
        layout(width = minOf(ends[shown - 1] + if (fitsAll) 0 else gap + more.width, constraints.maxWidth), height = height) {
            chips.take(shown).forEachIndexed { i, chip -> chip.placeRelative(ends[i] - chip.width, (height - chip.height) / 2) }
            if (!fitsAll) more.placeRelative(ends[shown - 1] + gap, (height - more.height) / 2)
        }
    }
}

/**
 * A tag's chip to pick, called [label]. The room for its check mark (a dash if only some of the picked songs have the tag) is always
 * there, so the chips around it don't move when it's picked.
 */
@Composable
fun PickableTagChip(label: String, color: String, state: ToggleableState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val style = tagChipStyle(color)
    Surface(
        color = style.background,
        contentColor = style.content,
        shape = MaterialTheme.shapes.small,
        border = if (state == ToggleableState.Off) null else BorderStroke(1.5.dp, style.content),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(MaterialTheme.shapes.small)
            .triStateToggleable(state, role = Role.Checkbox, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.heightIn(min = 32.dp).padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Box(Modifier.size(18.dp)) {
                when (state) {
                    ToggleableState.On -> Icon(Icons.Default.Check, contentDescription = null)
                    ToggleableState.Indeterminate -> Icon(Icons.Default.Remove, contentDescription = null)
                    ToggleableState.Off -> {}
                }
            }
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The colors to choose from for a tag, with a check mark on [color]; one that isn't among them comes first */
@Composable
fun TagColorPicker(color: String, onPick: (hex: String) -> Unit, modifier: Modifier = Modifier) {
    val custom = color.takeIf { hex -> TagColor.entries.none { it.hex == hex } }
    FlowRow(modifier = modifier.selectableGroup()) {
        if (custom != null) ColorSwatch(custom, stringResource(R.string.tag_color_custom), selected = true, onClick = {})
        for (choice in TagColor.entries) ColorSwatch(choice.hex, choice.label(), selected = choice.hex == color, onClick = { onPick(choice.hex) })
    }
}

/** A round button filled with the color [hex], which screen readers call [name] */
@Composable
private fun ColorSwatch(hex: String, name: String, selected: Boolean, onClick: () -> Unit) {
    val style = tagChipStyle(hex)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .padding(6.dp)
            .background(Color(OPAQUE or hex.drop(1).toInt(16)), CircleShape)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
    ) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = style.content, modifier = Modifier.background(style.background, CircleShape).size(18.dp))
        }
    }
}

/** The color's name */
@Composable
private fun TagColor.label(): String = stringResource(
    when (this) {
        TagColor.Red -> R.string.tag_color_red
        TagColor.Orange -> R.string.tag_color_orange
        TagColor.Yellow -> R.string.tag_color_yellow
        TagColor.Green -> R.string.tag_color_green
        TagColor.Teal -> R.string.tag_color_teal
        TagColor.Blue -> R.string.tag_color_blue
        TagColor.Purple -> R.string.tag_color_purple
        TagColor.Pink -> R.string.tag_color_pink
        TagColor.Brown -> R.string.tag_color_brown
        TagColor.Gray -> R.string.tag_color_gray
    }
)

/** Preview of every color's chip, in each state, and of the color picker */
@Composable @Preview
private fun TagChipsPreview() {
    AppTheme {
        Surface {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagColor.entries.forEachIndexed { i, color -> PickableTagChip(color.label(), color.hex, ToggleableState.entries[i % 3], onClick = {}) }
                }
                TagColorPicker(TagColor.Teal.hex, onPick = {})
            }
        }
    }
}
