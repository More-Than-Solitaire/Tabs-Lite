package com.gbros.tabslite.ui.home

import com.gbros.tabslite.ui.common.RemovableFilterChip
import com.gbros.tabslite.ui.common.ManageTagsDialog
import com.gbros.tabslite.ui.common.FilterRowAction
import com.gbros.tabslite.data.filter.FilterGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.filter.SearchTextButton
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.ClearFocusWhenKeyboardCloses
import com.gbros.tabslite.ui.common.FilterRow
import com.gbros.tabslite.ui.common.FilterRowGroup
import com.gbros.tabslite.ui.common.FilterRowValue
import com.gbros.tabslite.ui.common.ListMaxWidth
import com.gbros.tabslite.ui.common.SongFilterUiState
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.label
import com.gbros.tabslite.ui.common.tagColor
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.common.withTyped
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.UsageMetrics

/** What the filter of Favorites or Playlists does as the user changes it */
class SongFilterActions(
    /** Opens the filter, with nothing picked */
    val onOpen: () -> Unit = {},
    /** Closes the filter, which shows everything again */
    val onClose: () -> Unit = {},
    /** The user changed the text to find */
    val onTextChange: (text: String) -> Unit = {},
    /** The user picked a value, or unpicked it */
    val onToggle: (FilterValue) -> Unit = {},
    /** Unpicks every value and empties the text */
    val onClear: () -> Unit = {},
)

/**
 * What a page's find field shows, kept in the screen so typing never waits on the ViewModel, and shared by the field at the top and
 * the [FavoritesFilterRow] at the bottom
 */
class FindFieldState(
    /** The text and cursor in the field */
    val value: TextFieldValue,
    /** Whether the field is to take focus, since the user just opened it */
    val takesFocus: Boolean,
    /** Changes the text or cursor */
    val onValueChange: (TextFieldValue) -> Unit,
    /** Opens the filter with an empty field */
    val onOpen: () -> Unit,
    /** The field took focus */
    val onFocused: () -> Unit,
    /** Empties the field and unpicks every value */
    val onClear: () -> Unit,
)

/** The find field's state, which tells [actions] when its text changes */
@Composable
fun rememberFindFieldState(actions: SongFilterActions): FindFieldState {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var takesFocus by remember { mutableStateOf(false) }
    return FindFieldState(
        value = value,
        takesFocus = takesFocus,
        onValueChange = {
            val changed = it.text != value.text
            value = it
            if (changed) actions.onTextChange(it.text)
        },
        onOpen = {
            value = TextFieldValue()
            takesFocus = true
            actions.onOpen()
        },
        onFocused = { takesFocus = false },
        onClear = {
            value = TextFieldValue()
            actions.onClear()
        },
    )
}

/** Above Favorites: how it's sorted and a button to filter it, or the find field while it's filtered. A TV keeps the sort, as it only has the [FavoritesFilterRow]. */
@Composable
fun FavoritesHeader(state: SongListUiState, find: FindFieldState, onSort: (SortBy) -> Unit, actions: SongFilterActions) {
    FilterHeader(
        isOpen = state.filter != null,
        canFilter = !state.isEmpty,
        showsField = !LocalIsTv.current,
        find = find,
        hint = stringResource(R.string.favorites_find_hint),
        onClose = actions.onClose,
    ) { SortByDropdown(state.sortBy, state.sortOptions, { it.label() }, onSort) }
}

/** Above a page of Home: its [sort] and, if it [canFilter], a button to filter it, or the find field in their place while the filter [isOpen] */
@Composable
fun FilterHeader(
    isOpen: Boolean,
    canFilter: Boolean,
    find: FindFieldState,
    /** What the empty field says it finds */
    hint: String,
    /** Closes the filter */
    onClose: () -> Unit,
    /** Whether the open filter has a field, or only what the page shows elsewhere */
    showsField: Boolean = true,
    sort: @Composable () -> Unit,
) {
    if (isOpen && showsField) {
        FindField(find, hint, onClose = onClose, modifier = Modifier.readableWidth(ListMaxWidth))
        return
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.readableWidth(ListMaxWidth),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            sort()
        }
        if (canFilter) {
            FilledTonalButton(onClick = if (isOpen) onClose else find.onOpen, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                Icon(Icons.Default.FilterList, contentDescription = null, modifier = Modifier.padding(end = ButtonDefaults.IconSpacing).size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.action_filter))
            }
        }
    }
}

/** The field to find things on a page in, as tall as the button it's in place of; [hint] shows while it's empty */
@Composable
private fun FindField(state: FindFieldState, hint: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(state.takesFocus) {
        if (state.takesFocus) {
            focus.requestFocus()
            state.onFocused()
        }
    }
    // closing the keyboard is done typing: the filter stays, and the next Back closes it
    ClearFocusWhenKeyboardCloses(focused)
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            BackButton(onClick = onClose)
            BasicTextField(
                value = state.value,
                onValueChange = state.onValueChange,
                singleLine = true,
                textStyle = LocalTextStyle.current.merge(MaterialTheme.typography.bodyLarge).copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (state.value.text.isEmpty()) {
                            Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        field()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = hint },
            )
            if (state.value.text.isNotEmpty()) {
                IconButton(onClick = { state.onValueChange(TextFieldValue()) }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.generic_action_clear))
                }
            }
        }
    }
}

/** Above the filtered favorites, on one line since the keyboard leaves little room: how many match, what they're filtered by, and Clear */
@Composable
fun FavoritesFilterSummary(filter: SongFilterUiState, onToggle: (FilterValue) -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        ) {
            for (value in filter.picked) {
                RemovableFilterChip(value.label(filter.playlistTitles, filter.tags), onRemove = { onToggle(value) }, tagColor = value.tagColor(filter.tags))
            }
            Text(
                text = pluralStringResource(R.plurals.favorites_filter_count, filter.totalCount, filter.shownCount, filter.totalCount),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        TextButton(onClick = onClear) { Text(stringResource(R.string.generic_action_clear)) }
    }
}

/** Below the favorites that are in the picked playlist: how many of its songs aren't favorites, and a button that opens it */
@Composable
fun MoreInPlaylist(more: SongFilterUiState.MoreInPlaylist, onOpenPlaylist: (playlistId: Int) -> Unit, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Text(
            text = pluralStringResource(R.plurals.favorites_filter_more_in_playlist, more.count, more.count, more.title),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        TextButton(onClick = { onOpenPlaylist(more.playlistId) }) { Text(stringResource(R.string.action_open_playlist)) }
    }
}

/** The row to filter Favorites with, to put above the keyboard; a TV has no field for the text buttons to type in */
@Composable
fun FavoritesFilterRow(filter: SongFilterUiState, find: FindFieldState, onToggle: (FilterValue) -> Unit, modifier: Modifier = Modifier) {
    var managingTags by rememberSaveable { mutableStateOf(false) }
    if (managingTags) ManageTagsDialog(onDismiss = { managingTags = false })
    val manageTags = FilterRowAction(stringResource(R.string.action_manage_tags), onClick = { managingTags = true })
    val groups = filter.options.map { (group, options) ->
        FilterRowGroup(
            label = group.label(),
            values = options.map { option ->
                FilterRowValue(
                    label = stringResource(R.string.filter_value_with_count, option.value.label(filter.playlistTitles, filter.tags), option.count),
                    picked = option.picked,
                    onClick = { onToggle(option.value) },
                    color = option.value.tagColor(filter.tags),
                    key = option.value,
                )
            },
            action = manageTags.takeIf { group == FilterGroup.Tags },
        )
    }
    val type = { button: SearchTextButton ->
        UsageMetrics.searchTextButtonUsed("favorites", button.metricName)
        find.onValueChange(find.value.withTyped(button))
    }
    FilterRow(groups, onTextButton = if (LocalIsTv.current) null else type, modifier = modifier)
}
