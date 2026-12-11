package com.gbros.tabslite.utilities

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.edit

/**
 * Whether the app may listen to the microphone (for the tuner and chord following)
 */
fun Context.hasMicrophonePermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/**
 * How to ask for the microphone permission, given what Android will still show
 */
enum class MicrophoneRequest {
    /**
     * Ask Android directly: the app hasn't asked before
     */
    Direct,

    /**
     * Explain why first, then ask Android: the user refused once, and Android will ask once more
     */
    ExplainFirst,

    /**
     * Send the user to the app's settings: the user refused twice, so Android won't ask again
     */
    OpenSettings,
}

/**
 * How to ask for the microphone permission now. Android's rationale flag is false both before the
 * first request and once it has stopped asking, so whether the app asked before tells them apart.
 */
fun Context.microphoneRequest(): MicrophoneRequest {
    val rationale = findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true
    return when {
        rationale -> MicrophoneRequest.ExplainFirst
        microphonePermissionAsked() -> MicrophoneRequest.OpenSettings
        else -> MicrophoneRequest.Direct
    }
}

/**
 * Remember that the app asked Android for the microphone; call it before every request
 */
fun Context.recordMicrophonePermissionAsked() {
    microphonePreferences().edit { putBoolean(KEY_ASKED, true) }
}

/**
 * Forget that the app asked for the microphone once it's granted, so that if it's taken away
 * later (in settings, or when "Only this time" expires) the next request goes straight to Android
 */
fun Context.onMicrophonePermissionGranted() {
    if (microphonePermissionAsked()) microphonePreferences().edit { remove(KEY_ASKED) }
}

/**
 * Open this app's page in Android's settings, where the user can allow the microphone
 */
fun Context.openAppSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun Context.microphonePermissionAsked(): Boolean = microphonePreferences().getBoolean(KEY_ASKED, false)

private fun Context.microphonePreferences() = applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val PREFERENCES_NAME = "microphone_permission"
private const val KEY_ASKED = "asked"
