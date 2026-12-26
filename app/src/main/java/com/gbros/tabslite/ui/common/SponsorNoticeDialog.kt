package com.gbros.tabslite.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.data.SponsorNotice
import com.gbros.tabslite.ui.theme.AppTheme
import java.text.DateFormat
import java.util.Date
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** Says who sponsors the Pro the user has, the first time they use a Pro feature; the button thanks them */
@Composable
fun SponsorNoticeDialog(notice: SponsorNotice, onThank: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(imageVector = Icons.Default.Favorite, contentDescription = null) },
        title = { Text(text = stringResource(id = R.string.sponsor_notice_title)) },
        text = {
            val message = if (notice.isForAccount) R.string.sponsor_notice_message_account else R.string.sponsor_notice_message
            Text(text = stringResource(id = message, sponsorNames(notice.names), notice.until.formatLongDate()))
        },
        confirmButton = { Button(onClick = onThank) { Text(text = stringResource(id = R.string.sponsor_notice_thanks)) } },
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
