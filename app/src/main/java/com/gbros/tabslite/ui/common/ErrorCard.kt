package com.gbros.tabslite.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Card showing [text] with a warning icon on the error container color, and an optional [action] at the end */
@Composable
fun ErrorCard(text: String, action: (@Composable () -> Unit)? = null) {
    GenericInformationCard(
        text = text,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        icon = Icons.Default.Warning,
        iconContentDescription = stringResource(id = R.string.error),
        action = action,
    )
}

/** Preview of [ErrorCard] */
@Composable @Preview
private fun ErrorCardPreview() {
    AppTheme {
        ErrorCard(text = "Error!  Something bad happened and now we need to show this message.")
    }
}