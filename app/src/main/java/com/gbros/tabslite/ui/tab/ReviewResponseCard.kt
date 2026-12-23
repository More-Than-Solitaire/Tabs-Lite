package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.ReviewOutcome
import com.gbros.tabslite.ui.review.message
import com.gbros.tabslite.ui.review.title
import com.gbros.tabslite.ui.theme.AppTheme

/** What moderators answered about the tab or the user's fix to it, with what the user can do next (a spinner while [isBusy]) */
@Composable
fun ReviewResponseCard(
    card: ReviewCardUiState,
    isBusy: Boolean,
    /** Called when the card appears, and again if the answer changes */
    onShown: () -> Unit,
    /** Opens the declined tab or fix in the editor */
    onResubmit: () -> Unit,
    /** Makes the declined tab private */
    onKeepPrivate: () -> Unit,
    /** Deletes the declined fix, once the user has confirmed it */
    onDiscardFix: () -> Unit,
    /** Closes the card about an approval */
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the tab is shown with the declined fix, which the card then says */
    showsOwnFix: Boolean = false,
) {
    LaunchedEffect(card) { onShown() }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val approved = card.outcome == ReviewOutcome.TabApproved || card.outcome == ReviewOutcome.FixApproved
    Card(
        colors = CardDefaults.cardColors(if (approved) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            Icon(if (approved) Icons.Default.CheckCircle else Icons.Default.Info, contentDescription = null)
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text(card.outcome.title(), style = MaterialTheme.typography.titleMedium)
                Text(card.outcome.message(card.reason), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                if (showsOwnFix) {
                    Text(stringResource(R.string.message_own_fix_declined), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(8.dp),
        ) {
            when {
                approved -> TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_close)) }
                isBusy -> CircularProgressIndicator(modifier = Modifier.padding(12.dp).size(18.dp), strokeWidth = 2.dp)
                else -> {
                    if (card.outcome == ReviewOutcome.TabDeclined) {
                        TextButton(onClick = onKeepPrivate) { Text(stringResource(R.string.action_keep_tab_private)) }
                    } else {
                        TextButton(onClick = { confirmDiscard = true }) { Text(stringResource(R.string.action_discard_fix)) }
                    }
                    Button(onClick = onResubmit) { Text(stringResource(R.string.action_edit_and_resubmit)) }
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.title_discard_fix)) },
            text = { Text(stringResource(R.string.message_discard_fix)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDiscardFix() }) {
                    Text(stringResource(R.string.action_discard_fix), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

/** Preview of [ReviewResponseCard] for each outcome */
@Preview(showBackground = true)
@Composable
private fun ReviewResponseCardPreview() {
    AppTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (outcome in ReviewOutcome.entries) {
                ReviewResponseCard(
                    card = ReviewCardUiState(outcome, reason = "Please move the notes at the top into the description and submit again."),
                    isBusy = false, onShown = {}, onResubmit = {}, onKeepPrivate = {}, onDiscardFix = {}, onDismiss = {},
                    showsOwnFix = outcome == ReviewOutcome.FixDeclined,
                )
            }
        }
    }
}
