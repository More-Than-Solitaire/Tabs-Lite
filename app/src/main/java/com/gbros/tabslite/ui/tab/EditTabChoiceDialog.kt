package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Asks whether the user wants to fix this tab (replacing it once approved) or write a new version
 * of the song starting from it. Importing a file asks the same, with its own [title].
 *
 * @param onSuggestFix null to leave out suggesting a fix (a tab that was taken down can't be fixed)
 */
@Composable
fun EditTabChoiceDialog(
    title: String = stringResource(id = R.string.title_edit_tab_choice),
    onSuggestFix: (() -> Unit)?,
    onAddNewVersion: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (onSuggestFix != null) {
                    EditTabChoice(
                        icon = Icons.Default.Edit,
                        title = stringResource(id = R.string.action_suggest_fix),
                        description = stringResource(id = R.string.description_suggest_fix),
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

@Composable
internal fun EditTabChoice(icon: ImageVector, title: String, description: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        leadingContent = { Icon(imageVector = icon, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable @Preview
private fun EditTabChoiceDialogPreview() {
    AppTheme {
        EditTabChoiceDialog(onSuggestFix = {}, onAddNewVersion = {}, onDismiss = {})
    }
}
