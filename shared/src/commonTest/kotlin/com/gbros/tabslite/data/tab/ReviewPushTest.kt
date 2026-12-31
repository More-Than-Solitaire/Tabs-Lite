package com.gbros.tabslite.data.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Tests of reading the backend's push messages about reviews ([ReviewPush.fromData]) */
class ReviewPushTest {
    /** A message as the backend sends it, about an approved fix */
    private val data = mapOf(
        "type" to "review", "uid" to "u1", "tabId" to "42", "kind" to "fix", "decision" to "approve", "newVersion" to "",
        "songName" to "Wonderwall", "artistName" to "Oasis", "reason" to "", "summary" to "The chorus…",
    )

    @Test
    fun readsEveryField() {
        assertEquals(
            ReviewPush("u1", "42", ReviewOutcome.FixApproved, isNewVersion = false, songName = "Wonderwall", artistName = "Oasis", reason = "", summary = "The chorus…"),
            ReviewPush.fromData(data),
        )
    }

    @Test
    fun readsEachOutcome() {
        fun outcome(kind: String, decision: String) = ReviewPush.fromData(data + mapOf("kind" to kind, "decision" to decision))?.outcome
        assertEquals(ReviewOutcome.FixDeclined, outcome("fix", "reject"))
        assertEquals(ReviewOutcome.TabApproved, outcome("tab", "approve"))
        assertEquals(ReviewOutcome.TabDeclined, outcome("tab", "reject"))
        assertEquals(true, ReviewPush.fromData(data + mapOf("kind" to "tab", "newVersion" to "true"))?.isNewVersion)
    }

    @Test
    fun ignoresWhatItDoesntKnowOrCantPlace() {
        assertNull(ReviewPush.fromData(data + ("type" to "news")))
        assertNull(ReviewPush.fromData(data + ("decision" to "escalate")))
        assertNull(ReviewPush.fromData(data + ("kind" to "song")))
        assertNull(ReviewPush.fromData(data - "uid"))
        assertNull(ReviewPush.fromData(data + ("tabId" to "")))
        assertNull(ReviewPush.fromData(emptyMap()))
    }
}
