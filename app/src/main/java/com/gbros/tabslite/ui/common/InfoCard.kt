package com.gbros.tabslite.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Card showing [text] with an info icon, and an optional [action] at the end */
@Composable
fun InfoCard(text: String, action: (@Composable () -> Unit)? = null) {
    GenericInformationCard(
        text = text,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant),
        icon = Icons.Default.Info,
        iconContentDescription = stringResource(id = R.string.info),
        action = action,
    )
}

/** Preview of [InfoCard] */
@Composable @Preview
private fun InfoCardPreview() {
    AppTheme {
        InfoCard(text = "Add songs to your playlist by finding the song you'd like and selecting the three dot menu at the top right of the screen.")
    }
}