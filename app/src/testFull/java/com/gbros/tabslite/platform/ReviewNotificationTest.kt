package com.gbros.tabslite.platform

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.HomeActivity
import com.gbros.tabslite.data.tab.ReviewPush
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the notification about a review says for each outcome, and what tapping it opens */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32]) // no notification permission to give
class ReviewNotificationTest {
    /** The app context, for its strings and notifications */
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The message the backend sends about Wonderwall */
    private fun push(kind: String, decision: String, newVersion: Boolean = false, reason: String = "", summary: String = "", tabId: String = "123"): ReviewPush = requireNotNull(
        ReviewPush.fromData(
            mapOf(
                "type" to "review", "uid" to "alice", "tabId" to tabId, "kind" to kind, "decision" to decision, "newVersion" to if (newVersion) "true" else "",
                "songName" to "Wonderwall", "artistName" to "Oasis", "reason" to reason, "summary" to summary,
            )
        )
    )

    /** The notification's title and text about [push] */
    private fun words(push: ReviewPush) = ReviewNotification.title(context, push) to ReviewNotification.text(context, push)

    @Test
    fun anApprovedFixSaysWhatChanged() {
        assertEquals(
            "Your fix was approved" to "Wonderwall by Oasis\nEveryone sees it now.\nYou changed: The second chorus",
            words(push("fix", "approve", summary = "The second chorus")),
        )
        assertEquals("Your fix was approved" to "Wonderwall by Oasis\nEveryone sees it now.", words(push("fix", "approve")))
    }

    @Test
    fun aFixMadeANewVersionSaysWhatThatMeans() {
        assertEquals(
            "Your fix is now its own version" to "Wonderwall by Oasis\nIt was different enough to stand on its own, so it's listed next to the original tab, which stays as it was. Everyone can find it now.\nYou changed: All of it",
            words(push("tab", "approve", newVersion = true, summary = "All of it")),
        )
    }

    @Test
    fun aDeclinedFixSaysWhy() {
        val reason = "The F#m in the chorus was right: " + "listen again. ".repeat(60).trim()
        assertEquals(
            "Your fix wasn't approved" to "Wonderwall by Oasis\n$reason\nYou changed: F#m to F",
            words(push("fix", "reject", reason = reason, summary = "F#m to F")),
        )
        assertEquals("Your fix wasn't approved" to "Wonderwall by Oasis\nYou can change it and submit it again.", words(push("fix", "reject")))
    }

    @Test
    fun anApprovedTabSaysWhereItIs() {
        assertEquals("Your tab was approved" to "Wonderwall by Oasis\nEveryone can find it in search now.", words(push("tab", "approve")))
    }

    @Test
    fun aDeclinedTabSaysWhy() {
        assertEquals("Your tab wasn't approved" to "Wonderwall by Oasis\nPlease remove the credit.", words(push("tab", "reject", reason = "Please remove the credit.")))
    }

    @Test
    fun anotherAnswerAboutATabReplacesTheFirstAndAllItsTextShows() {
        ReviewNotification.show(context, push("fix", "reject", reason = "No."))
        ReviewNotification.show(context, push("fix", "approve", summary = "The chorus"))
        ReviewNotification.show(context, push("tab", "approve", tabId = "456"))

        val shown = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(2, shown.size)
        val about123 = shown.single { shadowOf(it.contentIntent).savedIntent.dataString == "https://tabslite.com/tab/123" }
        assertEquals("Your fix was approved", about123.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertEquals("Wonderwall by Oasis\nEveryone sees it now.\nYou changed: The chorus", about123.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString())
        assertEquals(HomeActivity::class.java.name, shadowOf(about123.contentIntent).savedIntent.component?.className)
    }

    @Test
    fun nothingRegistersBeforeTheUserOptsIn() {
        @Suppress("DEPRECATION")
        val metaData = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA).metaData
        assertEquals(true, metaData.getBoolean("firebase_messaging_installation_id_enabled"))
        assertEquals(false, metaData.getBoolean("firebase_messaging_auto_init_enabled", true))
        assertEquals(false, metaData.getBoolean("firebase_analytics_collection_enabled", true))
    }
}
