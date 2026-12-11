package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * A badge saying who can see a tab that isn't public: Private (with a lock), or Under review for
 * one waiting for a moderator
 *
 * @param [isPrivate] whether the tab is private; otherwise it's waiting for review
 */
@Composable
fun TabStatusChip(isPrivate: Boolean, modifier: Modifier = Modifier) {
    AssistChip(
        onClick = {},
        enabled = false,
        label = { Text(stringResource(if (isPrivate) R.string.label_private_tab else R.string.label_tab_under_review)) },
        leadingIcon = {
            Icon(
                imageVector = if (isPrivate) Icons.Default.Lock else Icons.Default.HourglassTop,
                contentDescription = null,
                modifier = Modifier.size(AssistChipDefaults.IconSize)
            )
        },
        // shown as a badge, not greyed out
        colors = AssistChipDefaults.assistChipColors(
            disabledLabelColor = AssistChipDefaults.assistChipColors().labelColor,
            disabledLeadingIconContentColor = AssistChipDefaults.assistChipColors().leadingIconContentColor,
        ),
        border = AssistChipDefaults.assistChipBorder(enabled = true),
        modifier = modifier,
    )
}

@Composable @Preview(showBackground = true)
private fun TabStatusChipPreview() {
    AppTheme {
        Column {
            TabStatusChip(isPrivate = true)
            TabStatusChip(isPrivate = false)
        }
    }
}
