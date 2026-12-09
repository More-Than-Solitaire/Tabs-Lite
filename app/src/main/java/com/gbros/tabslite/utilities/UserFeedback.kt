package com.gbros.tabslite.utilities

import android.graphics.Bitmap
import android.view.View
import androidx.core.view.drawToBitmap
import io.sentry.Attachment
import io.sentry.Hint
import io.sentry.Sentry
import io.sentry.protocol.Feedback
import java.io.ByteArrayOutputStream

/**
 * Feedback the user wrote in the app's Send feedback form
 *
 * @param email where to reply, if the user gave one (never filled in from their account)
 * @param tags searchable context: whether they're signed in and have Pro, and the tab they reported
 */
data class UserFeedback(
    val message: String,
    val email: String?,
    val tags: Map<String, String>,
) {
    companion object {
        /**
         * The tags every piece of feedback has, so Pro users' reports can be found and answered first.
         * Only whether the user is signed in and has Pro is sent, never who they are.
         */
        fun tags(signedIn: Boolean, pro: Boolean, vararg extra: Pair<String, Any?>): Map<String, String> =
            ErrorReports.tags("signed_in" to signedIn, "pro" to pro, *extra)
    }
}

/**
 * Sends the user's feedback to us
 */
fun interface FeedbackSender {
    /**
     * Send [feedback], with [screenshot] of the screen the user was on if they chose to include it.
     * Feedback written offline is kept and sent once the device is online.
     */
    fun send(feedback: UserFeedback, screenshot: Bitmap?)
}

/**
 * Sends feedback to Sentry's User Feedback, next to the issues and breadcrumbs of the same session
 */
object SentryFeedback : FeedbackSender {
    private const val TAG = "SentryFeedback"

    override fun send(feedback: UserFeedback, screenshot: Bitmap?) {
        val outcome = try {
            val sentryFeedback = Feedback(feedback.message).apply {
                contactEmail = feedback.email?.trim()?.takeIf { it.isNotEmpty() }
            }
            val hint = screenshot?.let { Hint.withAttachment(Attachment(it.toJpeg(), "screenshot.jpg", "image/jpeg")) } ?: Hint()
            Sentry.feedback().capture(sentryFeedback, hint) { scope ->
                feedback.tags.forEach { (key, value) -> scope.setTag(key, value) }
            }
            UsageMetrics.Outcome.SUCCESS
        } catch (ex: Exception) {
            // never log the message or the email, which are the user's own words
            ErrorReports.unexpected(TAG, "Couldn't send feedback", ex, what = "feedback.send")
            UsageMetrics.Outcome.ERROR
        }
        UsageMetrics.feedbackSent(hasScreenshot = screenshot != null, hasEmail = !feedback.email.isNullOrBlank(), outcome = outcome)
    }

    private fun Bitmap.toJpeg(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }.toByteArray()

    /** Sharp enough to read a tab's chords, at a fraction of a PNG's size */
    private const val JPEG_QUALITY = 85
}

/**
 * A screenshot of the window [view] is in, or null if it can't be drawn (not laid out yet). Dialogs,
 * menus and bottom sheets are windows of their own, so they aren't in it.
 */
fun captureScreenshot(view: View): Bitmap? = try {
    view.rootView.drawToBitmap()
} catch (ex: IllegalStateException) {
    null
}
