package com.gbros.tabslite.utilities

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
     *
     * @return whether it was sent (or kept to send); false if sending failed, which the user is told
     */
    fun send(feedback: UserFeedback, screenshot: Screenshot?): Boolean
}

/**
 * A screenshot of the screen the user sent feedback from
 */
fun interface Screenshot {
    /** The screenshot as a JPEG image */
    fun jpeg(): ByteArray
}
