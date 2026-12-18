package com.gbros.tabslite.utilities

/** Feedback the user wrote in one of the app's feedback forms */
data class UserFeedback(
    /** What the user wrote */
    val message: String,
    /** Where to reply, or null if the user gave none */
    val email: String?,
    /** Context from [tags]: whether the user is signed in and has Pro, plus the screen's extras */
    val tags: Map<String, String>,
) {
    companion object {
        /** So Pro users' reports can be found and answered first; never who the user is. */
        fun tags(signedIn: Boolean, pro: Boolean, vararg extra: Pair<String, Any?>): Map<String, String> =
            ErrorReports.tags("signed_in" to signedIn, "pro" to pro, *extra)
    }
}

/** Sends the user's feedback */
fun interface FeedbackSender {
    /** False if sending failed, which the user is told. */
    fun send(feedback: UserFeedback, screenshot: Screenshot?): Boolean
}

/** A screenshot sent along with feedback */
fun interface Screenshot {
    /** The screenshot as a JPEG image */
    fun jpeg(): ByteArray
}
