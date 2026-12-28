package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.SponsorNotice
import com.gbros.tabslite.ui.theme.AppTheme
import java.text.DateFormat
import java.util.Date
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** Says who sponsors the Pro the user has, with a button that thanks them, and one that lists what Pro adds if it's for only their account */
@Composable
fun SponsorNoticeDialog(notice: SponsorNotice, onThank: () -> Unit, onDismiss: () -> Unit) {
    var showBenefits by rememberSaveable(notice.sponsorshipIds) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(imageVector = Icons.Default.Favorite, contentDescription = null) },
        title = { Text(text = stringResource(id = if (notice.isForAccount) R.string.sponsor_notice_title_account else R.string.sponsor_notice_title)) },
        text = {
            val message = if (notice.isForAccount) R.string.sponsor_notice_message_account else R.string.sponsor_notice_message
            // scrolls, as the list is taller than a phone on its side
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(text = stringResource(id = message, sponsorNames(notice.names), notice.until.formatLongDate()))
                if (showBenefits) PlusBenefitList()
            }
        },
        confirmButton = { Button(onClick = onThank) { Text(text = stringResource(id = R.string.sponsor_notice_thanks)) } },
        dismissButton = if (notice.isForAccount && !showBenefits) {
            { TextButton(onClick = { showBenefits = true }) { Text(text = stringResource(id = R.string.sponsor_notice_whats_included)) } }
        } else null,
    )
}

/** [names] as a list in the user's language: "Sam", "Sam and Kim", "Sam, Kim and Lee" */
@Composable
fun sponsorNames(names: List<String>): String =
    if (names.size < 2) names.joinToString()
    else stringResource(id = R.string.sponsor_names_and, names.dropLast(1).joinToString(), names.last())

/** The date in the user's language and time zone, such as December 24, 2027 */
fun Instant.formatLongDate(): String = DateFormat.getDateInstance(DateFormat.LONG).format(Date(toEpochMilliseconds()))

/** Preview of [SponsorNoticeDialog] with two sponsors */
@Composable @Preview
private fun SponsorNoticeDialogPreview() {
    AppTheme {
        SponsorNoticeDialog(SponsorNotice(listOf("Sam", "The Kims"), Clock.System.now() + 300.days, listOf("1", "2")), onThank = {}, onDismiss = {})
    }
}

/** Preview of [SponsorNoticeDialog] for Pro sponsored for only this account */
@Composable @Preview
private fun AccountSponsorNoticeDialogPreview() {
    AppTheme {
        SponsorNoticeDialog(SponsorNotice(listOf("Tabs Lite staff"), Clock.System.now() + 300.days, listOf("1"), isForAccount = true), onThank = {}, onDismiss = {})
    }
}
