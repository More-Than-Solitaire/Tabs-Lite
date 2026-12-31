package com.gbros.tabslite.platform

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.gbros.tabslite.HomeActivity
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.ReviewOutcome
import com.gbros.tabslite.data.tab.ReviewPush

/** The notification that says what moderators decided about the user's tab or fix */
object ReviewNotification {
    /** The channel's ID, which can't change: the user's settings for it would be lost */
    const val CHANNEL_ID = "reviews"

    /** The same for every tab, whose ID is the notification's tag, so another answer about a tab replaces the one before */
    private const val ID = 1

    /** Shows [push], unless the user doesn't allow notifications */
    @SuppressLint("MissingPermission") // areNotificationsEnabled includes it
    fun show(context: Context, push: ReviewPush) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(context.getString(R.string.notification_channel_reviews))
            .setDescription(context.getString(R.string.notification_channel_reviews_description))
            .build()
        manager.createNotificationChannel(channel)
        manager.notify(push.tabId, ID, build(context, push))
    }

    /** The notification, which opens the tab */
    internal fun build(context: Context, push: ReviewPush): Notification {
        val text = text(context, push)
        // to this app by name, so it opens here even if the user has links open in the browser
        val open = Intent(Intent.ACTION_VIEW, "https://tabslite.com/tab/${push.tabId}".toUri(), context, HomeActivity::class.java)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tabslite_guitar)
            .setContentTitle(title(context, push))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .build()
    }

    /** What was decided */
    internal fun title(context: Context, push: ReviewPush): String = context.getString(
        when (push.outcome) {
            ReviewOutcome.FixApproved -> R.string.notification_fix_approved_title
            ReviewOutcome.FixDeclined -> R.string.notification_fix_declined_title
            ReviewOutcome.TabApproved -> if (push.isNewVersion) R.string.notification_fix_new_version_title else R.string.notification_tab_approved_title
            ReviewOutcome.TabDeclined -> R.string.notification_tab_declined_title
        }
    )

    /** The song first, since only one line shows until it's expanded, then what the decision means or why, then what the user changed */
    internal fun text(context: Context, push: ReviewPush): String {
        val song = when {
            push.artistName.isBlank() -> push.songName
            else -> context.getString(R.string.notification_song, push.songName, push.artistName)
        }
        val meaning = when (push.outcome) {
            ReviewOutcome.FixApproved -> context.getString(R.string.notification_fix_approved)
            ReviewOutcome.TabApproved -> context.getString(if (push.isNewVersion) R.string.notification_fix_new_version else R.string.message_tab_approved)
            ReviewOutcome.FixDeclined, ReviewOutcome.TabDeclined -> push.reason.trim().ifEmpty { context.getString(R.string.message_declined_without_reason) }
        }
        val isAboutFix = push.outcome == ReviewOutcome.FixApproved || push.outcome == ReviewOutcome.FixDeclined || push.isNewVersion
        val changed = push.summary.trim().takeIf { isAboutFix && it.isNotEmpty() }?.let { context.getString(R.string.notification_you_changed, it) }
        return listOfNotNull(song.ifBlank { null }, meaning, changed).joinToString("\n")
    }
}
