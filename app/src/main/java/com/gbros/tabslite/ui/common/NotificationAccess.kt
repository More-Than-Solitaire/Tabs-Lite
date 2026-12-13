package com.gbros.tabslite.ui.common

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.R
import com.gbros.tabslite.data.media.NowPlayingListenerService
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Explains why suggesting the song that's playing needs notification access, before sending the
 * user to the system settings to give it. [onContinue] is called before those settings open.
 */
@Composable
fun NotificationAccessDialog(onContinue: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(imageVector = Icons.Default.MusicNote, contentDescription = null) },
        title = { Text(text = stringResource(id = R.string.now_playing_access_dialog_title)) },
        text = { Text(text = stringResource(id = R.string.now_playing_access_dialog_text)) },
        confirmButton = {
            TextButton(onClick = {
                onContinue()
                openNotificationAccessSettings(context)
            }) {
                Text(text = stringResource(id = R.string.generic_action_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = android.R.string.cancel))
            }
        },
    )
}

@Composable @Preview
private fun NotificationAccessDialogPreview() {
    AppTheme {
        NotificationAccessDialog(onContinue = {}, onDismiss = {})
    }
}

/**
 * Open the system settings where the user gives the app notification access (which suggesting the
 * song that's playing needs): straight to this app's page where Android has one (Android 11+),
 * otherwise the list of apps
 */
private fun openNotificationAccessSettings(context: Context) {
    val intents = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, NowPlayingListenerService::class.java).flattenToString()
                )
            )
        }
        add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
    for (intent in intents) {
        try {
            context.startActivity(intent)
            return
        } catch (ex: ActivityNotFoundException) {
            // some devices (e.g. Android Go) leave these pages out; try the next
            AppLog.i("tabslite.NotificationAccess", "No notification access settings for ${intent.action}: ${ex.message}")
        }
    }
}
