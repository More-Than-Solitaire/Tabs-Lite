package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Who can see the tab, when it isn't public: a Private badge, or Under review on the user's own tab
 * that's waiting for review, with the action that moves it to the other. Shows nothing for public
 * tabs.
 *
 * @param [status] the tab's status
 * @param [isOwnTab] whether the signed-in user wrote the tab, and so can submit or cancel its review
 * @param [isChangingStatus] whether a submission or cancellation is in progress
 * @param [sharedWithCount] how many people a private tab is shared with, besides its author
 */
@Composable
fun TabStatusRow(
    status: String,
    isOwnTab: Boolean,
    isChangingStatus: Boolean,
    sharedWithCount: Int = 0,
    onSubmitForReview: () -> Unit,
    onCancelReview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPrivate = status == Tab.STATUS_PRIVATE
    // anyone can see a pending tab, so only its author is told it's waiting for review
    if (!isPrivate && !(isOwnTab && status == Tab.STATUS_PENDING)) return

    var confirmSubmit by rememberSaveable { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxWidth()
    ) {
        AssistChip(
            onClick = {},
            enabled = false,
            label = { Text(stringResource(if (isPrivate) R.string.label_private_tab else R.string.label_tab_under_review)) },
            leadingIcon = {
                Icon(
                    imageVector = if (isPrivate) Icons.Default.Lock else Icons.Default.HourglassTop,
                    contentDescription = null,
                    modifier = Modifier.size(AssistChipDefaults.IconSize)
                )
            },
            // shown as a badge, not greyed out
            colors = AssistChipDefaults.assistChipColors(
                disabledLabelColor = AssistChipDefaults.assistChipColors().labelColor,
                disabledLeadingIconContentColor = AssistChipDefaults.assistChipColors().leadingIconContentColor,
            ),
            border = AssistChipDefaults.assistChipBorder(enabled = true),
        )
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

@Preview(showBackground = true)
@Composable
private fun TabStatusRowPrivatePreview() {
    AppTheme {
        TabStatusRow(status = Tab.STATUS_PRIVATE, isOwnTab = true, isChangingStatus = false, onSubmitForReview = {}, onCancelReview = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun TabStatusRowPendingPreview() {
    AppTheme {
        TabStatusRow(status = Tab.STATUS_PENDING, isOwnTab = true, isChangingStatus = false, onSubmitForReview = {}, onCancelReview = {})
    }
}
