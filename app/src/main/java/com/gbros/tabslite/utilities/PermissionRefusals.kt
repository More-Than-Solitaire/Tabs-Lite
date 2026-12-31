package com.gbros.tabslite.utilities

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit

// Android doesn't say whether it will still show a permission's dialog, so each permission's own preferences keep what
// the app saw of its requests

/** Remembers Android's [rationale] flag and the time just before a request, for [recordPermissionRefused] */
internal fun SharedPreferences.recordPermissionAsked(rationale: Boolean) = edit {
    putBoolean(KEY_RATIONALE_BEFORE, rationale)
    putLong(KEY_ASKED_AT, SystemClock.elapsedRealtime())
}

/**
 * Saves whether Android will still ask ([KEY_PERMISSION_BLOCKED]) after it answered a request with a refusal, given its
 * [rationale] flag now. Returns whether it refused too fast to have shown its dialog.
 */
internal fun SharedPreferences.recordPermissionRefused(rationale: Boolean): Boolean {
    val askedAt = getLong(KEY_ASKED_AT, -1L)
    val answerMs = if (askedAt < 0) Long.MAX_VALUE else SystemClock.elapsedRealtime() - askedAt
    val rationaleBefore = getBoolean(KEY_RATIONALE_BEFORE, false)
    val unclearRefusals = if (isUnclearRefusal(rationaleBefore, rationale)) getInt(KEY_UNCLEAR_REFUSALS, 0) + 1 else 0
    val blocked = androidStoppedAsking(rationaleBefore = rationaleBefore, rationaleAfter = rationale, answerMs = answerMs, unclearRefusals = unclearRefusals)
    edit {
        putBoolean(KEY_PERMISSION_BLOCKED, blocked)
        putInt(KEY_UNCLEAR_REFUSALS, unclearRefusals)
        remove(KEY_RATIONALE_BEFORE)
        remove(KEY_ASKED_AT)
    }
    return answerMs < NO_DIALOG_ANSWER_MS
}

/**
 * Whether a refusal can't tell a dismissed first dialog from Android refusing without showing one:
 * the rationale flag was false before and after
 */
internal fun isUnclearRefusal(rationaleBefore: Boolean, rationaleAfter: Boolean): Boolean = !rationaleBefore && !rationaleAfter

/**
 * Whether Android won't show its dialog any more, from its rationale flag before and after a refusal, how
 * long ([answerMs]) the answer took and how many refusals in a row, this one included, were unclear ([isUnclearRefusal])
 */
internal fun androidStoppedAsking(rationaleBefore: Boolean, rationaleAfter: Boolean, answerMs: Long, unclearRefusals: Int): Boolean = when {
    // refused once (or dismissed after that): Android will ask once more, after the app explains why
    rationaleAfter -> false
    // refused a second time: Android won't ask again
    rationaleBefore -> true
    // the user dismissed the first dialog, or Android refused without showing one. A second unclear refusal also
    // counts: a user who dismissed it twice can still allow it in settings, while the other mistake leaves a dead button
    else -> answerMs < NO_DIALOG_ANSWER_MS || unclearRefusals >= UNCLEAR_REFUSALS_BLOCKED
}

/** Whether Android has stopped showing its dialog, so the permission can only be allowed in settings */
internal const val KEY_PERMISSION_BLOCKED = "blocked"

/** Android's rationale flag just before the request being answered */
private const val KEY_RATIONALE_BEFORE = "rationale_before"
/** When ([SystemClock.elapsedRealtime] ms) the request being answered was made */
private const val KEY_ASKED_AT = "asked_at"

/**
 * A refusal faster than this came from Android without showing its dialog: no one sees the dialog
 * and dismisses it this quickly
 */
internal const val NO_DIALOG_ANSWER_MS = 500L

/** How many refusals in a row were unclear ([isUnclearRefusal]) */
private const val KEY_UNCLEAR_REFUSALS = "unclear_refusals"

/**
 * This many unclear refusals in a row mean Android has stopped asking
 */
internal const val UNCLEAR_REFUSALS_BLOCKED = 2
