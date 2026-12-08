package com.gbros.tabslite.data.media

import android.service.notification.NotificationListenerService

/**
 * Does nothing itself: Android only lets an app see other apps' media sessions (see
 * [MediaSessionNowPlayingSource]) once the user has given a notification listener of the app
 * notification access. Notifications are never read.
 */
class NowPlayingListenerService : NotificationListenerService()
