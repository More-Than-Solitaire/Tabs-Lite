package com.gbros.tabslite.utilities

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.edit

/** Whether notifications that are off can only be turned on in Android's settings, because it won't ask (any more); reads from the disk */
fun Context.areNotificationsBlocked(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notificationPreferences().getBoolean(KEY_PERMISSION_BLOCKED, false)

/**
 * Returns what to call when the user wants notifications: it asks for Android's permission if it's needed (13 and newer),
 * then calls [onAllowed], or [onDenied] with whether Android refused without asking them, so only its settings can help
 */
@Composable
fun rememberNotificationRequest(onAllowed: () -> Unit, onDenied: (withoutAsking: Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            // so if it's taken away later, the next request goes to Android first
            context.notificationPreferences().edit { clear() }
            onAllowed()
        } else {
            onDenied(context.notificationPreferences().recordPermissionRefused(rationale = context.shouldShowNotificationRationale()))
        }
    }
    return {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            onAllowed()
        } else {
            context.notificationPreferences().recordPermissionAsked(rationale = context.shouldShowNotificationRationale())
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Opens Android's settings for this app's notifications */
fun Context.openNotificationSettings() {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    }
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Android's rationale flag for notifications; false before 13, and without an activity */
private fun Context.shouldShowNotificationRationale(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true

/** Where what the app saw of the notification requests is kept */
private fun Context.notificationPreferences() = applicationContext.getSharedPreferences("notification_permission", Context.MODE_PRIVATE)
