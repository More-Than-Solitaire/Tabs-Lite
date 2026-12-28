package com.gbros.tabslite.ui.common

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.DraftKind
import com.gbros.tabslite.data.tab.DraftSummary

/** What a draft of this kind will be, e.g. "New version" */
@Composable
fun DraftKind.label(): String = stringResource(
    when (this) {
        DraftKind.NewTab -> R.string.draft_kind_new_tab
        DraftKind.NewVersion -> R.string.title_new_version
        DraftKind.Fix -> R.string.draft_kind_fix
        DraftKind.OwnTab -> R.string.draft_kind_own_tab
    }
)

/** How long ago the draft was last edited (e.g. "Yesterday"), or null if that isn't known */
@Composable
fun DraftSummary.editedAgo(): String? = editedAt?.let {
    val now = System.currentTimeMillis()
    // Android would say "0 minutes ago"
    if (now - it < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.time_just_now) else DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS).toString()
}
