package com.gbros.tabslite.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Shown on the home screen while the device storage is full: the app works on an in-memory copy of the saved
 * data, so nothing the user changes is saved. [onTryAgain] restarts the app if storage has been freed.
 */
@Composable
fun StorageFullBanner(onTryAgain: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(imageVector = Icons.Default.Warning, contentDescription = null)
                Text(text = stringResource(id = R.string.message_storage_full_changes_not_saved), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onTryAgain, modifier = Modifier.align(Alignment.End)) {
                Text(text = stringResource(id = R.string.generic_action_try_again))
            }
        }
    }
}

/** Preview of [StorageFullBanner] */
@Composable
@Preview
private fun StorageFullBannerPreview() {
    AppTheme {
        StorageFullBanner(onTryAgain = {})
    }
}
