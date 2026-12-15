package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * A badge saying who can see a tab that isn't public: Private (with a lock), or Under review for
 * one waiting for a moderator
 *
 * @param [isPrivate] whether the tab is private; otherwise it's waiting for review
 * @param [onClick] what tapping it does, or null for a badge that isn't a button: a tap goes to
 * whatever is behind it (a list item that opens the tab)
 */
@Composable
fun TabStatusChip(isPrivate: Boolean, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val label = stringResource(if (isPrivate) R.string.label_private_tab else R.string.label_tab_under_review)
    val icon = if (isPrivate) Icons.Default.Lock else Icons.Default.HourglassTop
    if (onClick != null) {
        AssistChip(
            onClick = onClick,
            label = { Text(label) },
            leadingIcon = { Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
            modifier = modifier,
        )
    } else {
        // drawn like the chip, but with nothing that handles touches, so they reach the list item
        Surface(
            shape = AssistChipDefaults.shape,
            color = Color.Transparent,
            border = AssistChipDefaults.assistChipBorder(enabled = true),
            modifier = modifier,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                )
                Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable @Preview(showBackground = true)
private fun TabStatusChipPreview() {
    AppTheme {
        Column {
            TabStatusChip(isPrivate = true)
            TabStatusChip(isPrivate = false)
            TabStatusChip(isPrivate = true, onClick = {})
        }
    }
}
