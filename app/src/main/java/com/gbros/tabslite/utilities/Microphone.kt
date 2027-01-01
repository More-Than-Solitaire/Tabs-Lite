package com.gbros.tabslite.utilities

import android.Manifest
import android.content.Context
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
     * Ask Android directly: the user hasn't refused (or only dismissed Android's dialog)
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
 * How to ask for the microphone permission now. Android's rationale flag is false both before the first request
 * and once it has stopped asking, so what the app saw after its last refusal tells them apart.
 */
fun Context.microphoneRequest(): MicrophoneRequest =
    microphoneRequest(rationale = shouldShowMicrophoneRationale(), blocked = microphonePreferences().getBoolean(KEY_PERMISSION_BLOCKED, false))

/**
 * How to ask for the microphone permission, from Android's rationale flag and whether the app saw
 * Android stop asking
 */
internal fun microphoneRequest(rationale: Boolean, blocked: Boolean): MicrophoneRequest = when {
    rationale -> MicrophoneRequest.ExplainFirst
    blocked -> MicrophoneRequest.OpenSettings
    else -> MicrophoneRequest.Direct
}

/**
 * Remembers Android's rationale flag and the time just before a microphone request; call it before every
 * request, so [onMicrophonePermissionRefused] can tell what a refusal meant
 */
fun Context.recordMicrophonePermissionAsked() =
    microphonePreferences().recordPermissionAsked(rationale = shouldShowMicrophoneRationale())

/**
 * Call when Android answers a request with the microphone not allowed: saves whether Android will still ask,
 * for [microphoneRequest]. Dismissing the dialog is also a refusal, which leaves the rationale flag as it was.
 */
fun Context.onMicrophonePermissionRefused() {
    microphonePreferences().recordPermissionRefused(rationale = shouldShowMicrophoneRationale())
}

/**
 * Forgets what the app saw of earlier refusals once the microphone is granted, so that if it's taken away
 * later the next request goes straight to Android
 */
fun Context.onMicrophonePermissionGranted() {
    val preferences = microphonePreferences()
    if (preferences.all.isNotEmpty()) preferences.edit { clear() }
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

/** Android's rationale flag for the microphone; false without an activity */
private fun Context.shouldShowMicrophoneRationale(): Boolean =
    findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true

/** Where what the app saw of the microphone requests is kept */
private fun Context.microphonePreferences() = applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

/**
 * Loads the microphone permission's preferences from the disk, so reading them on the main thread later (when a
 * screen decides how to ask) doesn't wait for it. Call it off the main thread.
 */
fun Context.loadMicrophonePreferences() {
    microphonePreferences().all
}

/** The name of [microphonePreferences]' file */
private const val PREFERENCES_NAME = "microphone_permission"
