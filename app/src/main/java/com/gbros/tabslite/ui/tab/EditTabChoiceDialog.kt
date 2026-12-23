package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Asks whether to suggest a fix to this tab (left out if [onSuggestFix] is null) or, if [onEditOwn] isn't null, edit
 * the user's own tab in place, or write a new version of the song from it.
 */
@Composable
fun EditTabChoiceDialog(
    title: String = stringResource(id = R.string.title_edit_tab_choice),
    onSuggestFix: (() -> Unit)?,
    onAddNewVersion: () -> Unit,
    onDismiss: () -> Unit,
    /** Change the user's own private or pending tab in place, or null if this isn't one */
    onEditOwn: (() -> Unit)? = null,
    /** Whether a fix is published without review, as a moderator's */
    publishes: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (onEditOwn != null) {
                    EditTabChoice(
                        icon = Icons.Default.EditNote,
                        title = stringResource(id = R.string.action_edit_own_tab),
                        description = stringResource(id = R.string.description_edit_own_tab),
                        onClick = onEditOwn,
                    )
                } else if (onSuggestFix != null) {
                    EditTabChoice(
                        icon = Icons.Default.Edit,
                        title = stringResource(id = R.string.action_suggest_fix),
                        description = stringResource(id = if (publishes) R.string.description_publish_fix else R.string.description_suggest_fix),
                        onClick = onSuggestFix,
                    )
                }
                EditTabChoice(
                    icon = Icons.Default.LibraryAdd,
                    title = stringResource(id = R.string.action_add_new_version),
                    description = stringResource(id = R.string.description_add_new_version),
                    onClick = onAddNewVersion,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.generic_action_close))
            }
        },
    )
}

/** How opaque Material draws a disabled control */
private const val DISABLED_ALPHA = 0.38f

/** One choice in an edit or import dialog, calling [onClick] when tapped; dimmed if it isn't [enabled]. */
@Composable
internal fun EditTabChoice(icon: ImageVector, title: String, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        leadingContent = { Icon(imageVector = icon, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).alpha(if (enabled) 1f else DISABLED_ALPHA),
    )
}

/** Preview of the dialog for someone else's tab. */
@Composable @Preview
private fun EditTabChoiceDialogPreview() {
    AppTheme {
        EditTabChoiceDialog(onSuggestFix = {}, onAddNewVersion = {}, onDismiss = {})
    }
}

/** Preview of the dialog for the user's own tab. */
@Composable @Preview
private fun EditOwnTabChoiceDialogPreview() {
    AppTheme {
        EditTabChoiceDialog(onSuggestFix = {}, onAddNewVersion = {}, onDismiss = {}, onEditOwn = {})
    }
}
