package com.gbros.tabslite.data

/** Whether the app may show notifications */
enum class PushPermission {
    /** It may */
    Allowed,

    /** The user has to be asked, with the system's prompt */
    NeedsAsking,

    /** They're turned off, and only the system's settings can turn them on */
    Blocked,
}

/**
 * Push notifications on this device. It's known by its Firebase installation ID, which the platform passes to
 * [ReviewNotificationRepository.onDeviceRegistered] after [register], and whenever it changes.
 */
interface PushNotifications {
    /** Whether this build and device can get them at all */
    val available: Boolean

    /** Whether they'd be shown now; may read from the disk. The UI asks for it, since only it can show the system's prompt. */
    fun permission(): PushPermission

    /** Starts getting them, or makes sure they still arrive; throws if the push service can't be reached */
    suspend fun register()

    /** Stops them arriving on this device, whoever they're for; throws if the push service can't be reached */
    suspend fun unregister()
}

/** No push notifications: the foss edition, Fire TV, iOS for now, and tests */
object NoPushNotifications : PushNotifications {
    override val available = false

    override fun permission() = PushPermission.Blocked

    override suspend fun register() = Unit

    override suspend fun unregister() = Unit
}
