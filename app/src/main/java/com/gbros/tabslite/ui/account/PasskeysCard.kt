package com.gbros.tabslite.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.Passkey
import com.gbros.tabslite.ui.common.formatLongDate
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.time.Clock

/** The account's [passkeys] (null while they aren't loaded, or if that [failed]), with adding and removing them */
@Composable
fun PasskeysCard(passkeys: List<Passkey>?, failed: Boolean, enabled: Boolean, onAdd: () -> Unit, onRemove: (id: String) -> Unit) {
    var removing by remember { mutableStateOf<Passkey?>(null) }

    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = stringResource(id = R.string.passkeys_title), style = MaterialTheme.typography.titleMedium)
            Text(text = stringResource(id = R.string.passkeys_about))
            if (failed) Text(text = stringResource(id = R.string.passkeys_load_failed), color = MaterialTheme.colorScheme.error)
            passkeys?.forEach { passkey -> PasskeyRow(passkey, enabled, onRemove = { removing = passkey }) }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onAdd, enabled = enabled) {
                Text(text = stringResource(id = R.string.passkeys_action_add))
            }
        }
    }

    removing?.let { passkey ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(text = stringResource(id = R.string.passkeys_remove_title)) },
            text = { Text(text = stringResource(id = R.string.passkeys_remove_message, passkey.name)) },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    onRemove(passkey.id)
                }) {
                    Text(text = stringResource(id = R.string.generic_action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) { Text(text = stringResource(id = R.string.generic_action_close)) }
            }
        )
    }
}

/** A passkey's name and dates, with a button to remove it */
@Composable
private fun PasskeyRow(passkey: Passkey, enabled: Boolean, onRemove: () -> Unit) {
    val added = passkey.createdAt.formatLongDate()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = passkey.name)
            Text(
                text = passkey.lastUsedAt?.let { stringResource(id = R.string.passkeys_added_and_used, added, it.formatLongDate()) }
                    ?: stringResource(id = R.string.passkeys_added, added),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(imageVector = Icons.Default.Delete, contentDescription = stringResource(id = R.string.passkeys_remove, passkey.name))
        }
    }
}

/** Preview of [PasskeysCard] with two passkeys */
@Composable @Preview
private fun PasskeysCardPreview() {
    val now = Clock.System.now()
    AppTheme {
        PasskeysCard(listOf(Passkey("1", "Google Pixel 10", now, now), Passkey("2", "Chrome on Windows", now, null)), failed = false, enabled = true, onAdd = {}, onRemove = {})
    }
}
