package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme
import androidx.compose.ui.res.stringResource

/**
 * A version's title (e.g. "Version 2"). A version that was taken down for legal reasons is struck
 * through and followed by a "Removed" label.
 */
@Composable
fun VersionTitle(
    title: String,
    isTakenDown: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    if (!isTakenDown) {
        Text(text = title, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Text(
            text = title,
            style = style.copy(textDecoration = TextDecoration.LineThrough),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        TakenDownLabel(modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * The "Removed" label shown next to a version that was taken down for legal reasons
 */
@Composable
fun TakenDownLabel(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.tab_version_removed),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.error,
        maxLines = 1,
        modifier = modifier,
    )
}

@Composable @Preview
private fun VersionTitlePreview() {
    AppTheme {
        VersionTitle(title = "Version 3", isTakenDown = true)
    }
}
