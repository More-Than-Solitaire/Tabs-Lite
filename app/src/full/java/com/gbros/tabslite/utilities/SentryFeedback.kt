package com.gbros.tabslite.utilities

import io.sentry.Attachment
import io.sentry.Hint
import io.sentry.Sentry
import io.sentry.protocol.Feedback

/**
 * Sends feedback to Sentry's User Feedback, next to the issues and breadcrumbs of the same session
 */
object SentryFeedback : FeedbackSender {
    /** The log tag */
    private const val TAG = "SentryFeedback"

    override fun send(feedback: UserFeedback, screenshot: Screenshot?): Boolean {
        val outcome = try {
            val sentryFeedback = Feedback(feedback.message).apply {
                contactEmail = feedback.email?.trim()?.takeIf { it.isNotEmpty() }
            }
            val hint = screenshot?.let { Hint.withAttachment(Attachment(it.jpeg(), "screenshot.jpg", "image/jpeg")) } ?: Hint()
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
        return outcome == UsageMetrics.Outcome.SUCCESS
    }
}
