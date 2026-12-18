package com.gbros.tabslite.utilities

data class UserFeedback(
    val message: String,
    val email: String?,
    val tags: Map<String, String>,
) {
    companion object {
        /** So Pro users' reports can be found and answered first; never who the user is. */
        fun tags(signedIn: Boolean, pro: Boolean, vararg extra: Pair<String, Any?>): Map<String, String> =
            ErrorReports.tags("signed_in" to signedIn, "pro" to pro, *extra)
    }
}

fun interface FeedbackSender {
    /** False if sending failed, which the user is told. */
    fun send(feedback: UserFeedback, screenshot: Screenshot?): Boolean
}

fun interface Screenshot {
    fun jpeg(): ByteArray
}
