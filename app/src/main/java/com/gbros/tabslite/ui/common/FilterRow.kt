package com.gbros.tabslite.ui.common

import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material.icons.filled.Clear
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.filter.FilterGroup
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.filter.SearchTextButton
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.ui.create.label
import com.gbros.tabslite.ui.theme.AppTheme

/** A button of a [FilterRow] that opens a group's values */
class FilterRowGroup(
    /** The group's name */
    val label: String,
    /** The values to pick */
    val values: List<FilterRowValue>,
    /** Whether it's shown as filtering anything */
    val isActive: Boolean = values.any { it.picked },
    /** A button after the values, or null for none */
    val action: FilterRowAction? = null,
)

/** A button after the values of a [FilterRowGroup], called [label] */
class FilterRowAction(val label: String, val onClick: () -> Unit)

/** A value to pick in a [FilterRowGroup] */
class FilterRowValue(
    /** What the user sees, with the number of songs if it's known */
    val label: String,
    /** Whether it's picked */
    val picked: Boolean,
    /** Picks or unpicks it */
    val onClick: () -> Unit,
    /** The color of its chip, if it's a tag ([SongTag.color]) */
    val color: String? = null,
    /** What tells it from the group's other values when they change places, which picking one can do */
    val key: Any = label,
)

/**
 * One scrolling row to filter songs with, to put above the keyboard: [groups], of which a tap swaps the row for the group's values,
 * a button after them that gets more groups ([moreGroups], or null for none), and buttons that type search syntax into the field
 * ([onTextButton], or null to leave them out)
 */
@Composable
fun FilterRow(groups: List<FilterRowGroup>, onTextButton: ((SearchTextButton) -> Unit)?, modifier: Modifier = Modifier, moreGroups: FilterRowAction? = null) {
    var openLabel by rememberSaveable { mutableStateOf<String?>(null) }
    // the group open last, whose button gets the focus back
    var lastLabel by remember { mutableStateOf<String?>(null) }
    var hasFocus by remember { mutableStateOf(false) }
    var movesFocus by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    // the button that was pressed goes away with the others, which would leave a remote or keyboard without a focus
    val show = { label: String? ->
        movesFocus = hasFocus
        if (label != null) lastLabel = label
        openLabel = label
    }
    LaunchedEffect(openLabel) {
        if (movesFocus) focus.requestFocus()
        movesFocus = false
    }
    // the button for more groups goes away once they're there, and then the first of them gets its focus
    var labelsBeforeMore by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(moreGroups == null) {
        val before = labelsBeforeMore
        labelsBeforeMore = null
        if (moreGroups != null || before == null) return@LaunchedEffect
        lastLabel = (groups.firstOrNull { it.label !in before } ?: groups.firstOrNull() ?: return@LaunchedEffect).label
        withFrameNanos { }  // for the group to have the focus requester
        if (openLabel == null) focus.requestFocus()
    }
    val open = groups.firstOrNull { it.label == openLabel }
    BackHandler(enabled = open != null) { show(null) }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth().onFocusChanged { hasFocus = it.hasFocus }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // the row's color goes on under the navigation bar and beside a cutout
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .heightIn(min = 56.dp),
        ) {
            if (open != null) BackButton(onClick = { show(null) })
            // the values start from their first, however far the groups were scrolled
            key(open?.label) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(start = if (open == null) 8.dp else 0.dp, end = 8.dp),
                ) {
                    if (open != null) {
                        open.values.forEachIndexed { index, value ->
                            key(value.key) {
                                val chipModifier = if (index == 0) Modifier.focusRequester(focus) else Modifier
                                if (value.color == null) PickableChip(value.label, value.picked, value.onClick, chipModifier)
                                else PickableTagChip(value.label, value.color, ToggleableState(value.picked), value.onClick, chipModifier)
                            }
                        }
                        open.action?.let { AssistChip(onClick = it.onClick, label = { Text(it.label) }) }
                    } else {
                        for (group in groups) {
                            FilterChip(
                                selected = group.isActive,
                                onClick = { show(group.label) },
                                modifier = if (group.label == lastLabel) Modifier.focusRequester(focus) else Modifier,
                                label = { Text(group.label) },
                                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                            )
                        }
                        if (moreGroups != null) {
                            AssistChip(
                                onClick = {
                                    if (hasFocus) labelsBeforeMore = groups.mapTo(HashSet()) { it.label }
                                    moreGroups.onClick()
                                },
                                label = { Text(moreGroups.label) },
                            )
                        }
                        if (onTextButton != null) {
                            if (groups.isNotEmpty() || moreGroups != null) VerticalDivider(modifier = Modifier.height(24.dp))
                            for (button in SearchTextButton.entries) AssistChip(onClick = { onTextButton(button) }, label = { Text(button.label()) })
                        }
                    }
                }
            }
        }
    }
}

/** A chip with a check mark while it's [picked] */
@Composable
private fun PickableChip(label: String, picked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        modifier = modifier,
        selected = picked,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (picked) {
            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else null,
    )
}

/** Something a list is filtered by, called [label], with an X that stops it; [tagColor] is the color of a tag ([SongTag.color]) */
@Composable
fun RemovableFilterChip(label: String, onRemove: () -> Unit, tagColor: String? = null) {
    val description = stringResource(R.string.action_remove_filter, label)
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label) },
        trailingIcon = { Icon(Icons.Default.Clear, contentDescription = description, modifier = Modifier.size(InputChipDefaults.IconSize)) },
        colors = tagColor?.let { tagChipStyle(it) }?.let { style ->
            InputChipDefaults.inputChipColors(selectedContainerColor = style.background, selectedLabelColor = style.content, selectedTrailingIconColor = style.content)
        } ?: InputChipDefaults.inputChipColors(),
    )
}

/** This field after a tap on [button], with the cursor where the user types on */
fun TextFieldValue.withTyped(button: SearchTextButton): TextFieldValue =
    button.type(text, selection.start, selection.end).let { TextFieldValue(it.text, TextRange(it.cursor)) }

/** The button's name */
@Composable
private fun SearchTextButton.label(): String = stringResource(
    when (this) {
        SearchTextButton.Song -> R.string.search_text_song
        SearchTextButton.Artist -> R.string.search_text_artist
        SearchTextButton.Lyrics -> R.string.search_text_lyrics
        SearchTextButton.Phrase -> R.string.search_text_phrase
        SearchTextButton.LeaveOut -> R.string.search_text_leave_out
    }
)

/** The group's name */
@Composable
fun FilterGroup.label(): String = stringResource(
    when (this) {
        FilterGroup.Tags -> R.string.title_tags
        FilterGroup.Playlists -> R.string.title_add_to_playlist_dialog
        FilterGroup.Kind -> R.string.filter_kind
        FilterGroup.Difficulty -> R.string.label_create_tab_difficulty
        FilterGroup.Capo -> R.string.label_create_tab_capo
        FilterGroup.Tuning -> R.string.label_create_tab_tuning
    }
)

/** The value's name; [playlistTitles] and [tags] have the user's playlists and tags by ID */
@Composable
fun FilterValue.label(playlistTitles: Map<Int, String>, tags: Map<Int, SongTag>): String = when (this) {
    is FilterValue.WithTag -> tags[tagId]?.name.orEmpty()
    is FilterValue.InPlaylist -> playlistTitles[playlistId].orEmpty()
    is FilterValue.OfKind -> type.label()
    is FilterValue.OfDifficulty -> difficulty.label()
    is FilterValue.WithCapo -> if (fret == 0) stringResource(R.string.filter_no_capo) else stringResource(R.string.song_version_capo, fret)
    is FilterValue.InTuning -> TabTuning.entries.firstOrNull { it.notes == notes }?.label() ?: notes
}

/** The color of the tag this filters by, given the user's [tags] by ID, or null if it's something else */
fun FilterValue.tagColor(tags: Map<Int, SongTag>): String? = (this as? FilterValue.WithTag)?.let { tags[it.tagId]?.color }

/** Preview of [FilterRow] with a group that has a value picked */
@Composable @Preview
private fun FilterRowPreview() {
    AppTheme {
        FilterRow(
            groups = listOf(
                FilterRowGroup("Kind", listOf(FilterRowValue("Chords", picked = true, onClick = {}))),
                FilterRowGroup("Capo", listOf(FilterRowValue("Capo 2", picked = false, onClick = {}))),
            ),
            onTextButton = {},
        )
    }
}
