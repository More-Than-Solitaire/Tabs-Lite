package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.MarkPrivateWhileShown

/**
 * Who a private tab or playlist is shared with, for its owner, with a button to remove each;
 * [people] is null until loaded, with [error] and a button to try again if that failed, and [removing] holds the
 * uids being removed.
 */
@Composable
fun PeopleWithAccess(
    people: List<SharingRules.Access>?,
    removing: Set<String>,
    onRemove: (uid: String) -> Unit,
    error: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // names and email addresses aren't sent in error reports' screenshots
    MarkPrivateWhileShown()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = stringResource(R.string.label_people_with_access), style = MaterialTheme.typography.titleSmall)
        // also when a list loaded earlier couldn't be refreshed
        if (error != null) {
            Text(text = error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.generic_action_try_again)) }
        }
        when {
            people == null && error != null -> Unit
            people == null -> CircularProgressIndicator(modifier = Modifier.padding(8.dp).size(24.dp), strokeWidth = 2.dp)
            people.isEmpty() -> Text(
                text = stringResource(R.string.people_with_access_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> people.forEach { person ->
                val name = person.name.ifBlank { stringResource(R.string.person_without_name) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (person.uid in removing) {
                        CircularProgressIndicator(modifier = Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = { onRemove(person.uid) }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_remove_person, name))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Asks before removing someone from a private tab ([isTab]) or playlist. While invite links still work, which
 * could let them back in, it offers cancelling them, replacing them with a new one (Pro), or keeping them.
 */
@Composable
fun RemovePersonDialog(
    state: RemovePersonUiState,
    isTab: Boolean,
    onConfirm: (links: InviteLinksChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val name = state.person.name.ifBlank { stringResource(R.string.person_without_name) }
    AlertDialog(
        icon = { Icon(Icons.Default.PersonRemove, contentDescription = null) },
        title = { Text(stringResource(R.string.remove_person_title, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (isTab) R.string.remove_person_tab else R.string.remove_person_playlist))
                if (isTab && state.person.playlist != null) Text(stringResource(R.string.remove_person_through_playlist))
                when {
                    state.checkFailed -> Text(stringResource(R.string.remove_person_check_failed), color = MaterialTheme.colorScheme.error)
                    state.hasLiveInvites == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.remove_person_checking_links))
                    }
                    state.hasLiveInvites == true -> Text(stringResource(R.string.remove_person_live_links))
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            // stacked, since there can be four
            Column(horizontalAlignment = Alignment.End) {
                when (state.hasLiveInvites) {
                    true -> {
                        TextButton(onClick = { onConfirm(InviteLinksChoice.Cancel) }) {
                            Text(stringResource(R.string.action_remove_cancel_links), color = MaterialTheme.colorScheme.error)
                        }
                        if (state.canMakeNewLink) {
                            TextButton(onClick = { onConfirm(InviteLinksChoice.Replace) }) { Text(stringResource(R.string.action_remove_new_link)) }
                        }
                        TextButton(onClick = { onConfirm(InviteLinksChoice.Keep) }) { Text(stringResource(R.string.action_remove_keep_links)) }
                    }
                    false -> TextButton(onClick = { onConfirm(InviteLinksChoice.Keep) }) {
                        Text(stringResource(R.string.action_remove_person_confirm), color = MaterialTheme.colorScheme.error)
                    }
                    null -> Unit
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_cancel)) }
            }
        },
    )
}

/** Preview of [RemovePersonDialog] while invite links still work */
@Composable @Preview
private fun RemovePersonDialogWithLinksPreview() {
    AppTheme {
        RemovePersonDialog(
            state = RemovePersonUiState(SharingRules.Access("1", "Ada", 0, null), hasLiveInvites = true, canMakeNewLink = true),
            isTab = false,
            onConfirm = {},
            onDismiss = {},
        )
    }
}

/** Preview of [PeopleWithAccess] with one person being removed */
@Composable @Preview(showBackground = true)
private fun PeopleWithAccessPreview() {
    AppTheme {
        PeopleWithAccess(
            people = listOf(SharingRules.Access("1", "Ada", 0, null), SharingRules.Access("2", "Grace", 0, "p"), SharingRules.Access("3", "", 0, null)),
            removing = setOf("2"),
            onRemove = {},
            error = null,
            onRetry = {},
        )
    }
}

/** Preview of [PeopleWithAccess] when loading failed */
@Composable @Preview(showBackground = true)
private fun PeopleWithAccessErrorPreview() {
    AppTheme {
        PeopleWithAccess(people = null, removing = emptySet(), onRemove = {}, error = stringResource(R.string.message_people_load_failed), onRetry = {})
    }
}
