package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.TabStatusChip
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * A Private badge (with [sharedWithCount], people besides the author), or Under review if [isOwnTab] is pending,
 * with the author's action moving it to the other (a spinner while [isChangingStatus]). Not approved, with what that
 * means, if [isOwnTab] was declined; otherwise nothing.
 */
@Composable
fun TabStatusRow(
    status: String,
    isOwnTab: Boolean,
    isChangingStatus: Boolean,
    sharedWithCount: Int = 0,
    onSubmitForReview: () -> Unit,
    onCancelReview: () -> Unit,
    onDelete: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (isOwnTab && status == Tab.STATUS_REJECTED) return NotApprovedRow(modifier)
    val isPrivate = status == Tab.STATUS_PRIVATE
    // anyone can see a pending tab, so only its author is told it's waiting for review
    if (!isPrivate && !(isOwnTab && status == Tab.STATUS_PENDING)) return

    var confirmSubmit by rememberSaveable { mutableStateOf(false) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxWidth()
    ) {
        TabStatusChip(isPrivate = isPrivate, onClick = { showInfo = true })
        if (isPrivate && sharedWithCount > 0) {
            AssistChip(
                onClick = {},
                enabled = false,
                label = { Text(pluralStringResource(R.plurals.label_shared_with_count, sharedWithCount, sharedWithCount)) },
                leadingIcon = { Icon(Icons.Default.Group, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                colors = AssistChipDefaults.assistChipColors(
                    disabledLabelColor = AssistChipDefaults.assistChipColors().labelColor,
                    disabledLeadingIconContentColor = AssistChipDefaults.assistChipColors().leadingIconContentColor,
                ),
                border = AssistChipDefaults.assistChipBorder(enabled = true),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (isOwnTab) {
            if (isChangingStatus) {
                CircularProgressIndicator(modifier = Modifier.padding(start = 16.dp).size(18.dp), strokeWidth = 2.dp)
            } else {
                TextButton(
                    onClick = { if (isPrivate) confirmSubmit = true else onCancelReview() },
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text(stringResource(if (isPrivate) R.string.action_submit_for_review else R.string.action_cancel_review))
                }
            }
        }
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(if (isPrivate) R.string.title_private_tab_info else R.string.title_tab_under_review_info)) },
            text = {
                Text(
                    stringResource(
                        when {
                            !isPrivate -> R.string.message_tab_under_review_info
                            isOwnTab -> R.string.message_private_tab_info_own
                            else -> R.string.message_private_tab_info_shared
                        }
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = if (isPrivate && isOwnTab) {
                {
                    TextButton(onClick = { showInfo = false; confirmDelete = true }) {
                        Text(stringResource(R.string.action_delete_tab), color = MaterialTheme.colorScheme.error)
                    }
                }
            } else null,
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.title_delete_tab)) },
            text = { Text(stringResource(R.string.message_delete_tab)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) {
                    Text(stringResource(R.string.action_delete_tab), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (confirmSubmit) {
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text(stringResource(R.string.title_submit_for_review)) },
            text = { Text(stringResource(R.string.message_submit_for_review)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSubmit = false
                    onSubmitForReview()
                }) {
                    Text(stringResource(R.string.action_submit_for_review))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSubmit = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

/** A Not approved badge that explains, when tapped, that only this device still has the user's tab */
@Composable
private fun NotApprovedRow(modifier: Modifier = Modifier) {
    var showInfo by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.Center, modifier = modifier.fillMaxWidth()) {
        AssistChip(
            onClick = { showInfo = true },
            label = { Text(stringResource(R.string.label_tab_not_approved)) },
            leadingIcon = { Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        )
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(R.string.label_tab_not_approved)) },
            text = { Text(stringResource(R.string.message_tab_not_approved_info)) },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}

/** Preview of the user's own private tab. */
@Preview(showBackground = true)
@Composable
private fun TabStatusRowPrivatePreview() {
    AppTheme {
        TabStatusRow(status = Tab.STATUS_PRIVATE, isOwnTab = true, isChangingStatus = false, onSubmitForReview = {}, onCancelReview = {})
    }
}

/** Preview of the user's own tab under review. */
@Preview(showBackground = true)
@Composable
private fun TabStatusRowPendingPreview() {
    AppTheme {
        TabStatusRow(status = Tab.STATUS_PENDING, isOwnTab = true, isChangingStatus = false, onSubmitForReview = {}, onCancelReview = {})
    }
}

/** Preview of the user's own tab once moderators declined it. */
@Preview(showBackground = true)
@Composable
private fun TabStatusRowNotApprovedPreview() {
    AppTheme {
        TabStatusRow(status = Tab.STATUS_REJECTED, isOwnTab = true, isChangingStatus = false, onSubmitForReview = {}, onCancelReview = {})
    }
}
