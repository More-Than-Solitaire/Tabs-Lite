package com.gbros.tabslite.ui.create

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.editor.FixLimit
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Says above a fix's editor what [limit] lets it change, and offers to make it a new version instead. In a [compact] one
 * only the heading and the offer are left, on one row.
 */
@Composable
fun FixReminderCard(limit: FixLimit, onMakeNewVersion: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val offer = @Composable {
        TextButton(onClick = onMakeNewVersion, contentPadding = PaddingValues(end = 12.dp)) {
            Text(stringResource(R.string.action_preference_new_version))
        }
    }
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant), modifier = modifier) {
        if (compact) {
            FlowRow(
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(stringResource(R.string.title_fix_reminder), style = MaterialTheme.typography.titleSmall)
                offer()
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                Text(stringResource(R.string.title_fix_reminder), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(limit.reminder()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                offer()
            }
        }
    }
}

/** What a fix may change, for the card */
@StringRes
private fun FixLimit.reminder(): Int = when (this) {
    FixLimit.AnyMistake -> R.string.message_fix_reminder_any_mistake
    FixLimit.TextOnly -> R.string.message_fix_reminder_text_only
    FixLimit.ObviousTypos -> R.string.message_fix_reminder_obvious_typos
    FixLimit.DetailsOnly -> R.string.message_fix_reminder_details_only
    FixLimit.NoLimit -> R.string.message_fix_reminder_no_limit
}

/** Preview of [FixReminderCard] */
@Preview
@Composable
private fun FixReminderCardPreview() {
    AppTheme { FixReminderCard(limit = FixLimit.AnyMistake, onMakeNewVersion = {}) }
}

/** Preview of a compact [FixReminderCard], as on a phone held sideways */
@Preview(widthDp = 700)
@Composable
private fun CompactFixReminderCardPreview() {
    AppTheme { FixReminderCard(limit = FixLimit.AnyMistake, onMakeNewVersion = {}, compact = true) }
}
