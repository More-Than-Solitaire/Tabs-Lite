package com.gbros.tabslite.data.tab

/** A push message saying what moderators decided, with all there is to say, so nothing has to be fetched to show it */
data class ReviewPush(
    /** The account it's for, which may no longer be the one signed in */
    val uid: String,
    /** The tab it's about */
    val tabId: String,
    /** What was decided about what */
    val outcome: ReviewOutcome,
    /** Whether the user's fix was published as a version of its own instead of changing the tab; then [outcome] is [ReviewOutcome.TabApproved] */
    val isNewVersion: Boolean,
    /** The song's name */
    val songName: String,
    /** The song's artist */
    val artistName: String,
    /** Why it was declined; may be empty, or shortened to end in "…" */
    val reason: String,
    /** What the user said their fix changed; may be empty, or shortened as [reason] */
    val summary: String,
) {
    companion object {
        /** The message in [data], as the backend's `onReviewResponse` sends it, or null if it's another kind or incomplete */
        fun fromData(data: Map<String, String>): ReviewPush? {
            if (data["type"] != "review") return null
            val isFix = when (data["kind"]) {
                "fix" -> true
                "tab" -> false
                else -> return null
            }
            val outcome = when (data["decision"]) {
                "approve" -> if (isFix) ReviewOutcome.FixApproved else ReviewOutcome.TabApproved
                "reject" -> if (isFix) ReviewOutcome.FixDeclined else ReviewOutcome.TabDeclined
                else -> return null
            }
            return ReviewPush(
                uid = data["uid"]?.ifEmpty { null } ?: return null,
                tabId = data["tabId"]?.ifEmpty { null } ?: return null,
                outcome = outcome,
                isNewVersion = outcome == ReviewOutcome.TabApproved && data["newVersion"] == "true",
                songName = data["songName"].orEmpty(),
                artistName = data["artistName"].orEmpty(),
                reason = data["reason"].orEmpty(),
                summary = data["summary"].orEmpty(),
            )
        }
    }
}
