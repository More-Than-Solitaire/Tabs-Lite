package com.gbros.tabslite.testing

import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.UiHost

/** The passkeys on the device. What they answer is their ID, which [FakeAccountServer] knows them by. */
class FakePasskeys : Passkeys {
    /** The passkeys saved on this device, oldest first; the user picks the newest to sign in */
    val saved = mutableListOf<String>()

    /** Whether the user closes the prompts */
    var userCancels = false

    /** Whether the device has a screen lock, without which it can't make a passkey */
    var hasScreenLock = true

    override var isAvailable: Boolean = true

    override val deviceName: String = "Test Phone"

    override suspend fun create(host: UiHost, optionsJson: String): Passkeys.Result {
        if (userCancels) return Passkeys.Result.Cancelled
        if (!hasScreenLock) return Passkeys.Result.NoScreenLock
        if (saved.any { it in optionsJson }) return Passkeys.Result.AlreadyAdded
        val id = "passkey-${saved.size}"
        saved += id
        return Passkeys.Result.Answer(id)
    }

    override suspend fun get(host: UiHost, optionsJson: String): Passkeys.Result = when {
        userCancels -> Passkeys.Result.Cancelled
        saved.isEmpty() -> Passkeys.Result.NoPasskey
        else -> Passkeys.Result.Answer(saved.last())
    }
}
