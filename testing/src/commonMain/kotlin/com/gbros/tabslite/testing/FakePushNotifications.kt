package com.gbros.tabslite.testing

import com.gbros.tabslite.data.PushNotifications
import com.gbros.tabslite.data.PushPermission

/** The device's push notifications: [register] gives [installationId] to [onRegistered], as Firebase does */
class FakePushNotifications : PushNotifications {
    override var available = true

    /** What the system's settings say, which the user's answer to its prompt changes */
    var allowed = PushPermission.NeedsAsking

    /** This device's ID; a test changes it as Firebase can */
    var installationId = "device-1"

    /** Whether the push service can't be reached */
    var unreachable = false

    /** Whether push messages arrive on this device */
    var isRegistered = false
        private set

    /** Told the ID each time the device is registered */
    var onRegistered: suspend (installationId: String) -> Unit = {}

    override fun permission(): PushPermission = allowed

    override suspend fun register() {
        check(!unreachable) { "Fake push service: unreachable" }
        isRegistered = true
        onRegistered(installationId)
    }

    override suspend fun unregister() {
        check(!unreachable) { "Fake push service: unreachable" }
        isRegistered = false
    }
}
