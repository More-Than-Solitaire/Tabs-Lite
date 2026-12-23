package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.tab.Tab
import androidx.compose.material.icons.filled.Info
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
 * A badge saying a tab with [status] is Private, Not approved or (for any other status) Under review; with a null [onClick]
 * it isn't a button, so a tap goes to whatever is behind it (a list item that opens the tab).
 */
@Composable
fun TabStatusChip(status: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val (label, icon) = when (status) {
        Tab.STATUS_PRIVATE -> stringResource(R.string.label_private_tab) to Icons.Default.Lock
        Tab.STATUS_REJECTED -> stringResource(R.string.label_tab_not_approved) to Icons.Default.Info
        else -> stringResource(R.string.label_tab_under_review) to Icons.Default.HourglassTop
    }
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

/** Preview of [TabStatusChip] as a badge and as a button */
@Composable @Preview(showBackground = true)
private fun TabStatusChipPreview() {
    AppTheme {
        Column {
            TabStatusChip(Tab.STATUS_PRIVATE)
            TabStatusChip(Tab.STATUS_PENDING)
            TabStatusChip(Tab.STATUS_REJECTED)
            TabStatusChip(Tab.STATUS_PRIVATE, onClick = {})
        }
    }
}
