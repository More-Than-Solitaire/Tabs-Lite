package com.gbros.tabslite.ui.tab

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.editor.FixLimit
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Asks whether to write a new version of the song from this tab or, less prominently, fix the tab itself (left out if
 * [onSuggestFix] is null). If [onEditOwn] isn't null, it asks between that and a new version instead.
 */
@Composable
fun EditTabChoiceDialog(
    onSuggestFix: (() -> Unit)?,
    onAddNewVersion: () -> Unit,
    onDismiss: () -> Unit,
    /** Whether the choice is what to do with a file the user picked, which the title then asks */
    isImport: Boolean = false,
    /** Change the user's own private or pending tab in place, or null if this isn't one */
    onEditOwn: (() -> Unit)? = null,
    /** What a fix to this tab may change, which the dialog says */
    fixLimit: FixLimit = FixLimit.AnyMistake,
) {
    val title = when {
        isImport -> R.string.title_import_as
        onEditOwn != null -> R.string.title_edit_tab_choice
        else -> R.string.title_make_your_own
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            // a phone held sideways is too short for all of it
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (onEditOwn != null) {
                    EditTabChoice(
                        icon = Icons.Default.EditNote,
                        title = stringResource(id = R.string.action_edit_own_tab),
                        description = stringResource(id = R.string.description_edit_own_tab),
                        onClick = onEditOwn,
                    )
                    EditTabChoice(
                        icon = Icons.Default.LibraryAdd,
                        title = stringResource(id = R.string.action_add_new_version),
                        description = stringResource(id = R.string.description_add_new_version),
                        onClick = onAddNewVersion,
                    )
                } else {
                    NewVersionOrFix(onAddNewVersion = onAddNewVersion, onSuggestFix = onSuggestFix, fixLimit = fixLimit)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.generic_action_close))
            }
        },
    )
}

/** What a new version is for, with its button, and below it a link to fix the tab, saying what [fixLimit] allows */
@Composable
private fun NewVersionOrFix(onAddNewVersion: () -> Unit, onSuggestFix: (() -> Unit)?, fixLimit: FixLimit) {
    Text(stringResource(R.string.description_make_your_own))
    Button(onClick = onAddNewVersion, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(stringResource(R.string.title_new_version))
    }
    if (onSuggestFix != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClick = onSuggestFix)
                .padding(vertical = 8.dp),
        ) {
            Text(stringResource(R.string.action_fix_for_everyone), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(fixLimit.description()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** What a fix may change, for the dialog */
@StringRes
private fun FixLimit.description(): Int = when (this) {
    FixLimit.AnyMistake -> R.string.description_fix_any_mistake
    FixLimit.TextOnly -> R.string.description_fix_text_only
    FixLimit.ObviousTypos -> R.string.description_fix_obvious_typos
    FixLimit.DetailsOnly -> R.string.description_fix_details_only
    FixLimit.NoLimit -> R.string.description_fix_no_limit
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
