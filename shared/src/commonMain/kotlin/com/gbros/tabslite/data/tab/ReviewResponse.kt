package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gbros.tabslite.data.servertypes.TabEditRequestType

/** What moderators decided about a tab the user submitted or a fix they suggested */
enum class ReviewOutcome { TabApproved, TabDeclined, FixApproved, FixDeclined }

/**
 * The moderators' latest answer to a tab the user submitted or a fix they suggested, as last fetched from
 * `reviewResponses/{uid}/tabs/{tabId}`. There's at most one per tab.
 */
@Entity(tableName = "review_response")
data class ReviewResponse(
    /** The tab the answer is about */
    @PrimaryKey @ColumnInfo(name = "tab_id") val tabId: String,
    /** The uid of the account it's to */
    @ColumnInfo(name = "account_uid") val accountUid: String,
    /** Whether it's about a fix the user suggested, rather than their own tab */
    @ColumnInfo(name = "is_fix") val isFix: Boolean,
    /** Whether the tab or fix was approved, rather than declined */
    @ColumnInfo(name = "is_approved") val isApproved: Boolean,
    /** Whether nothing is decided yet and a person has to, which takes longer than normal; then it isn't approved, but not declined either */
    @ColumnInfo(name = "is_escalated", defaultValue = "0") val isEscalated: Boolean = false,
    /** Why it was declined, in the moderators' words; empty for an approval */
    @ColumnInfo(name = "reason") val reason: String = "",
    /** When it was reviewed, in epoch milliseconds */
    @ColumnInfo(name = "reviewed_at") val reviewedAt: Long = 0,
    /** Whether the user has seen it */
    @ColumnInfo(name = "is_read") val isRead: Boolean = false,
    /** The song's name, for listing the answer when its tab isn't stored */
    @ColumnInfo(name = "song_name") val songName: String = "",
    /** The song's artist */
    @ColumnInfo(name = "artist_name") val artistName: String = "",
    /** The declined fix as the user wrote it, to start from when they try again; null for anything else */
    @Embedded(prefix = "fix_") val fix: TabEditRequestType? = null,
) {
    /** What was decided about what; only for an answer that isn't [isEscalated] */
    val outcome: ReviewOutcome get() = when {
        isFix -> if (isApproved) ReviewOutcome.FixApproved else ReviewOutcome.FixDeclined
        else -> if (isApproved) ReviewOutcome.TabApproved else ReviewOutcome.TabDeclined
    }
}
