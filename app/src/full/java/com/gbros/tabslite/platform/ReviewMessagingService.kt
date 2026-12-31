package com.gbros.tabslite.platform

import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.tab.ReviewPush
import com.gbros.tabslite.utilities.AppLog
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking

/** Receives the backend's push messages about reviews, also while the app is closed. Firebase calls it on a background thread, and the process may stop once it returns. */
class ReviewMessagingService : FirebaseMessagingService() {
    override fun onRegistered(installationId: String) = runBlocking { appContainer.reviewNotifications.onDeviceRegistered(installationId) }

    override fun onMessageReceived(message: RemoteMessage) {
        val push = ReviewPush.fromData(message.data)
        if (push == null) {
            AppLog.w(TAG, "Ignored a push message this version doesn't know")
            return
        }
        runBlocking {
            if (!appContainer.reviewNotifications.isForThisDevice(push.uid)) return@runBlocking
            // does nothing unless the app is running, and otherwise it fetches the answers when it starts
            appContainer.reviews.refreshNow()
            ReviewNotification.show(applicationContext, push)
        }
    }

    private companion object {
        /** The log tag */
        const val TAG = "ReviewMessagingService"
    }
}
