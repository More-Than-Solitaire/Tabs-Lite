package com.gbros.tabslite.ui.search

import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SavedSearch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.search.SavedSearchDetails
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.common.ClearPlayHistoryDialog
import com.gbros.tabslite.ui.common.ConfirmDeleteDialog
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.ListMaxWidth
import com.gbros.tabslite.ui.common.label
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.tryOpenUri

/** What the search results screen tells its [SearchViewModel] about saved searches and the play history */
class SavedSearchActions(
    /** Saves the search under a name */
    val onSave: (name: String) -> Unit = {},
    /** Has the saved search look for what's shown from now on */
    val onUpdate: () -> Unit = {},
    /** Renames the saved search */
    val onRename: (name: String) -> Unit = {},
    /** Deletes the saved search, which the user confirmed */
    val onDelete: () -> Unit = {},
    /** The user closed the dialog that says what saved searches are */
    val onExplained: () -> Unit = {},
    /** Forgets every tab that was opened and played */
    val onClearHistory: () -> Unit = {},
    /** Remembers which tabs are opened and played, or stops */
    val onKeepHistoryChange: (keep: Boolean) -> Unit = {},
    /** Sends feedback from the feedback form; the email is null if the user left it out */
    val onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
)

/** What "Recently played" is called until the user renames it, and [name] otherwise */
@Composable
fun savedSearchName(name: String?): String = name ?: stringResource(R.string.saved_search_recently_played)

/** The chip or filter value's name */
@Composable
fun Recent.label(): String = stringResource(
    when (this) {
        Recent.Opened -> R.string.filter_recent_opened
        Recent.Played -> R.string.filter_recent_played
    }
)

/** What [definition] looks for in a few words, like "oasis · Chords"; empty for nothing */
@Composable
internal fun searchDescription(definition: SearchDefinition, tagNames: List<String>): String = buildList {
    definition.query.trim().takeIf { it.isNotEmpty() }?.let(::add)
    when (definition.recent) {
        Recent.Opened -> add(stringResource(R.string.search_opened_songs))
        Recent.Played -> add(stringResource(R.string.search_played_songs))
        null -> {}
    }
    addAll(tagNames)
    val kinds = definition.kinds.orEmpty()
    for (kind in TabType.entries) if (kind in kinds) add(kind.label())
}.joinToString(" \u00b7 ")

/** One saved search in the list of playlists, with what it looks for under its name */
@Composable
fun SavedSearchListItem(details: SavedSearchDetails, onClick: () -> Unit) {
    Card(modifier = Modifier.clickable(onClick = onClick).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(5.dp).fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(savedSearchName(details.search.name), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(searchDescription(details.definition, details.tagNames), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                imageVector = Icons.Default.SavedSearch,
                contentDescription = stringResource(R.string.saved_search_label),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

/** The name of the saved search that's open, its menu, and what to do with it once the user changed what it looks for */
@Composable
internal fun SavedSearchHeader(state: SearchUiState, saved: SavedSearchUiState, onSaveAsNew: () -> Unit, actions: SavedSearchActions) {
    val name = savedSearchName(saved.name)
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var explaining by rememberSaveable { mutableStateOf(false) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    Column(modifier = Modifier.readableWidth(ListMaxWidth).padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
            )
            Box {
                IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.playlist_menu_more)) }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    MenuItem(R.string.action_rename, onClose = { showMenu = false }) { renaming = true }
                    MenuItem(R.string.generic_action_delete, onClose = { showMenu = false }) { deleting = true }
                    if (state.recent != null) {
                        MenuItem(R.string.play_history_title, onClose = { showMenu = false }, checked = state.keepPlayHistory) {
                            actions.onKeepHistoryChange(!state.keepPlayHistory)
                            if (state.keepPlayHistory) clearing = true
                        }
                        MenuItem(R.string.play_history_clear, onClose = { showMenu = false }) { clearing = true }
                    }
                    MenuItem(R.string.saved_searches_about, onClose = { showMenu = false }) { explaining = true }
                    MenuItem(R.string.menu_action_send_feedback, onClose = { showMenu = false }) {
                        if (state.sendsFeedbackByEmail) {
                            uriHandler.tryOpenUri(supportEmailUri(context, subject = "Tabs Lite feedback", about = "Screen: Saved search"))
                        } else {
                            showFeedbackSheet = true
                        }
                    }
                }
            }
        }
        if (saved.isChanged) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 8.dp)) {
                if (state.canSave) {
                    Button(onClick = actions.onUpdate) { Text(stringResource(R.string.saved_search_update)) }
                    OutlinedButton(onClick = onSaveAsNew) { Text(stringResource(R.string.saved_search_save_as_new)) }
                }
            }
        }
        if (saved.hasMissingTag && !state.hasNothingToFind) {
            Text(stringResource(R.string.saved_search_missing_tag), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
        }
    }

    if (renaming) {
        SearchNameDialog(
            title = stringResource(R.string.saved_search_rename_title),
            initialName = name,
            confirmLabel = stringResource(R.string.action_rename),
            onConfirm = { renaming = false; actions.onRename(it) },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.saved_search_delete_confirm_title),
            text = stringResource(R.string.saved_search_delete_confirm_message),
            onConfirm = { deleting = false; actions.onDelete() },
            onDismiss = { deleting = false },
        )
    }
    if (clearing) ClearPlayHistoryDialog(onClear = { clearing = false; actions.onClearHistory() }, onDismiss = { clearing = false })
    if (state.explainSavedSearches || explaining) {
        SavedSearchesDialog(onDismiss = {
            explaining = false
            actions.onExplained()
        })
    }
    if (showFeedbackSheet) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title),
            defaultEmail = state.accountEmail,
            isPro = state.isPlus,
            onSend = { message, email, screenshot ->
                showFeedbackSheet = false
                actions.onSendFeedback(message, email, screenshot)
            },
            onDismiss = { showFeedbackSheet = false },
        )
    }
}

/** An item of the saved search's menu, which closes it; one that's turned on and off has a check mark while [checked] */
@Composable
private fun MenuItem(label: Int, onClose: () -> Unit, checked: Boolean? = null, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        trailingIcon = if (checked == true) {
            { Icon(Icons.Default.Check, contentDescription = null) }
        } else null,
        modifier = if (checked == null) Modifier else Modifier.semantics { toggleableState = ToggleableState(checked) },
        onClick = { onClose(); onClick() },
    )
}

/** Asks what to call a search; it can't be confirmed without a name */
@Composable
internal fun SearchNameDialog(title: String, initialName: String, confirmLabel: String, onConfirm: (name: String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName.take(SavedSearch.MAX_NAME_LENGTH)) }
    AlertDialog(
        title = { Text(title) },
        text = {
            TextField(
                value = name,
                onValueChange = { name = it.take(SavedSearch.MAX_NAME_LENGTH) },
                label = { Text(stringResource(R.string.saved_search_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) } },
    )
}

/** Says what saved searches are and how to make one */
@Composable
internal fun SavedSearchesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        icon = { Icon(Icons.Default.SavedSearch, contentDescription = null) },
        title = { Text(stringResource(R.string.saved_searches_title)) },
        text = {
            Text(stringResource(R.string.saved_searches_explanation), modifier = Modifier.verticalScroll(rememberScrollState()))
        },
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_ok)) } },
    )
}

/** Preview of [SavedSearchHeader] after its filters changed */
@Composable @Preview(showBackground = true)
private fun SavedSearchHeaderPreview() {
    AppTheme {
        val saved = SavedSearchUiState(id = 1, name = null, isChanged = true)
        SavedSearchHeader(SearchUiState(recent = Recent.Played, isLocal = true, saved = saved, canSave = true), saved, onSaveAsNew = {}, actions = SavedSearchActions())
    }
}

/** Preview of [SavedSearchListItem] */
@Composable @Preview
private fun SavedSearchListItemPreview() {
    AppTheme { SavedSearchListItem(SavedSearchDetails.of(SavedSearch.recentlyPlayed(now = 0), emptyList())) {} }
}

/** Preview of [SavedSearchesDialog] */
@Composable @Preview
private fun SavedSearchesDialogPreview() {
    AppTheme { SavedSearchesDialog(onDismiss = {}) }
}
