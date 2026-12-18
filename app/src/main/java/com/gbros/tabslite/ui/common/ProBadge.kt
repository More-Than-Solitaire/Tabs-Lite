package com.gbros.tabslite.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Marks a Tabs Lite Pro feature: "Pro" with a star when the account has Pro, or with a lock when
 * it doesn't. Matches the web UI's ProBadge.
 */
@Composable
fun ProBadge(isPlus: Boolean, modifier: Modifier = Modifier) {
    val description = stringResource(id = if (isPlus) R.string.plus_badge_unlocked_description else R.string.plus_setting_locked)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isPlus) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (isPlus) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        border = if (isPlus) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.clearAndSetSemantics { contentDescription = description }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(text = stringResource(id = R.string.plus_badge), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Icon(imageVector = if (isPlus) Icons.Default.Star else Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
        }
    }
}

/** Preview of [ProBadge] with and without Pro */
@Composable @Preview
private fun ProBadgePreview() {
    AppTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(8.dp)) {
            ProBadge(isPlus = true)
            ProBadge(isPlus = false)
        }
    }
}
