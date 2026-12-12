package com.gbros.tabslite.utilities

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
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
 * How to ask for the microphone permission now. Android's rationale flag is false both before the
 * first request and once it has stopped asking, so what the app saw after its last refusal
 * ([onMicrophonePermissionRefused]) tells them apart.
 */
fun Context.microphoneRequest(): MicrophoneRequest =
    microphoneRequest(rationale = shouldShowMicrophoneRationale(), blocked = microphonePreferences().getBoolean(KEY_BLOCKED, false))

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
 * Remember what Android showed just before the app asks it for the microphone; call it before
 * every request, so that [onMicrophonePermissionRefused] can tell what a refusal meant
 */
fun Context.recordMicrophonePermissionAsked() {
    microphonePreferences().edit {
        putBoolean(KEY_RATIONALE_BEFORE, shouldShowMicrophoneRationale())
        putLong(KEY_ASKED_AT, SystemClock.elapsedRealtime())
    }
}

/**
 * Call when Android answers a request with the microphone not allowed, to work out whether
 * Android will still ask. Dismissing Android's dialog (Back, or tapping outside it) is also a
 * refusal, but leaves the rationale flag as it was, so the next request asks again.
 */
fun Context.onMicrophonePermissionRefused() {
    val preferences = microphonePreferences()
    val askedAt = preferences.getLong(KEY_ASKED_AT, -1L)
    val rationaleBefore = preferences.getBoolean(KEY_RATIONALE_BEFORE, false)
    val rationaleAfter = shouldShowMicrophoneRationale()
    val unclearRefusals =
        if (isUnclearRefusal(rationaleBefore, rationaleAfter)) preferences.getInt(KEY_UNCLEAR_REFUSALS, 0) + 1 else 0
    val blocked = androidStoppedAsking(
        rationaleBefore = rationaleBefore,
        rationaleAfter = rationaleAfter,
        answerMs = if (askedAt < 0) Long.MAX_VALUE else SystemClock.elapsedRealtime() - askedAt,
        unclearRefusals = unclearRefusals,
    )
    preferences.edit {
        putBoolean(KEY_BLOCKED, blocked)
        putInt(KEY_UNCLEAR_REFUSALS, unclearRefusals)
        remove(KEY_RATIONALE_BEFORE)
        remove(KEY_ASKED_AT)
    }
}

/**
 * Whether a refusal can't tell a dismissed first dialog from Android refusing without showing one:
 * the rationale flag was false before and after
 */
internal fun isUnclearRefusal(rationaleBefore: Boolean, rationaleAfter: Boolean): Boolean = !rationaleBefore && !rationaleAfter

/**
 * Whether Android won't show its microphone dialog any more, after a request was refused
 *
 * @param rationaleBefore Android's rationale flag just before the request
 * @param rationaleAfter Android's rationale flag after the refusal
 * @param answerMs how long the answer took
 * @param unclearRefusals how many refusals in a row, this one included, were unclear ([isUnclearRefusal])
 */
internal fun androidStoppedAsking(rationaleBefore: Boolean, rationaleAfter: Boolean, answerMs: Long, unclearRefusals: Int): Boolean = when {
    // refused once (or dismissed after that): Android will ask once more, after the app explains why
    rationaleAfter -> false
    // refused a second time: Android won't ask again
    rationaleBefore -> true
    // the flag stayed false: either the user dismissed the first dialog, or Android refused without
    // showing anything (it had already stopped asking before the app saw it happen, e.g. in an older
    // app version). No one dismisses a dialog faster than they can see it, but Android can be slow
    // to refuse on a busy phone, so a second unclear refusal in a row also counts as Android having
    // stopped asking: a user who really did dismiss it twice can still allow it in settings, while
    // the other mistake would leave a button that silently does nothing.
    else -> answerMs < NO_DIALOG_ANSWER_MS || unclearRefusals >= UNCLEAR_REFUSALS_BLOCKED
}

/**
 * Forget what the app saw of earlier refusals once the microphone is granted, so that if it's
 * taken away later (in settings, or when "Only this time" expires) the next request goes straight
 * to Android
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

private fun Context.shouldShowMicrophoneRationale(): Boolean =
    findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true

private fun Context.microphonePreferences() = applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

/**
 * Load the microphone permission's preferences from the disk, so that reading them on the main
 * thread later (when a screen decides how to ask for the microphone) doesn't wait for the disk.
 * Call it off the main thread.
 */
fun Context.loadMicrophonePreferences() {
    microphonePreferences().all
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val PREFERENCES_NAME = "microphone_permission"

// whether Android has stopped showing its dialog, so the microphone can only be allowed in settings
private const val KEY_BLOCKED = "blocked"

// Android's rationale flag and the time just before the request being answered
private const val KEY_RATIONALE_BEFORE = "rationale_before"
private const val KEY_ASKED_AT = "asked_at"

/**
 * A refusal faster than this came from Android without showing its dialog: no one sees the dialog
 * and dismisses it this quickly
 */
internal const val NO_DIALOG_ANSWER_MS = 500L

// how many refusals in a row were unclear (see isUnclearRefusal)
private const val KEY_UNCLEAR_REFUSALS = "unclear_refusals"

/**
 * This many unclear refusals in a row mean Android has stopped asking
 */
internal const val UNCLEAR_REFUSALS_BLOCKED = 2
