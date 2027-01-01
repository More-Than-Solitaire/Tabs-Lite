package com.gbros.tabslite.platform

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.gbros.tabslite.data.PushNotifications
import com.gbros.tabslite.data.PushPermission
import com.gbros.tabslite.utilities.areNotificationsBlocked
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

/** [PushNotifications] through Firebase Cloud Messaging, which registers nothing until [register]: the manifest turns its auto-init off */
class FirebasePushNotifications(context: Context) : PushNotifications {
    /** The application's, for the notification settings */
    private val context = context.applicationContext

    override val available: Boolean by lazy {
        GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(this.context) == ConnectionResult.SUCCESS
    }

    override fun permission(): PushPermission {
        val manager = NotificationManagerCompat.from(context)
        return when {
            manager.areNotificationsEnabled() ->
                if (manager.getNotificationChannelCompat(ReviewNotification.CHANNEL_ID)?.importance == NotificationManagerCompat.IMPORTANCE_NONE) PushPermission.Blocked else PushPermission.Allowed
            context.areNotificationsBlocked() -> PushPermission.Blocked
            else -> PushPermission.NeedsAsking
        }
    }

    override suspend fun register() {
        FirebaseMessaging.getInstance().register().await()
    }

    override suspend fun unregister() {
        FirebaseMessaging.getInstance().unregister().await()
    }
}
