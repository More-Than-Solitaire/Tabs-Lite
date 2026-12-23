package com.gbros.tabslite.ui.review

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.ReviewOutcome

/** What moderators decided, e.g. "Your fix was approved" */
@Composable
fun ReviewOutcome.title(): String = stringResource(
    when (this) {
        ReviewOutcome.TabApproved -> R.string.title_tab_approved
        ReviewOutcome.TabDeclined -> R.string.label_tab_not_approved
        ReviewOutcome.FixApproved -> R.string.title_fix_approved
        ReviewOutcome.FixDeclined -> R.string.title_fix_not_approved
    }
)

/** What it means for the user: the moderators' [reason] for declining, or what an approval changed */
@Composable
fun ReviewOutcome.message(reason: String): String = when (this) {
    ReviewOutcome.TabApproved -> stringResource(R.string.message_tab_approved)
    ReviewOutcome.FixApproved -> stringResource(R.string.message_fix_approved)
    ReviewOutcome.TabDeclined, ReviewOutcome.FixDeclined -> reason.ifBlank { stringResource(R.string.message_declined_without_reason) }
}
