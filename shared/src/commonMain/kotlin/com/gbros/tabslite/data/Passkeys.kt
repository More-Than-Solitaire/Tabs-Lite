package com.gbros.tabslite.data

import kotlin.time.Instant

/**
 * The system's passkey prompts. The options they're given and the answers they give are WebAuthn's JSON, which goes to and
 * from the backend as it is ([AccountFunctions]).
 */
interface Passkeys {
    /** How a prompt ended */
    sealed interface Result {
        /** The passkey's answer; never logged, as it signs in to the account */
        class Answer(val json: String) : Result
        /** The user closed the prompt */
        data object Cancelled : Result
        /** This device has no passkey for Tabs Lite to sign in with */
        data object NoPasskey : Result
        /** This device already has a passkey for the account it was making one for */
        data object AlreadyAdded : Result
        /** This device has no screen lock, which it needs to make a passkey */
        data object NoScreenLock : Result
    }

    /** Whether passkeys can be used in this build and on this device */
    val isAvailable: Boolean

    /** What to call a passkey made on this device, so the user can tell theirs apart */
    val deviceName: String

    /** @throws Exception if it failed for another reason */
    suspend fun create(host: UiHost, optionsJson: String): Result

    /** @throws Exception if it failed for another reason */
    suspend fun get(host: UiHost, optionsJson: String): Result
}

/** No passkeys: [isAvailable] is false */
object NoPasskeys : Passkeys {
    override val isAvailable: Boolean = false

    override val deviceName: String = ""

    override suspend fun create(host: UiHost, optionsJson: String): Passkeys.Result = throw UnsupportedOperationException("No passkeys")

    override suspend fun get(host: UiHost, optionsJson: String): Passkeys.Result = throw UnsupportedOperationException("No passkeys")
}

/** One of the signed in account's passkeys, on this device or another */
data class Passkey(
    /** The backend's ID of it, for [AccountFunctions.deletePasskey] */
    val id: String,
    /** Usually the device or browser it was added on */
    val name: String,
    /** When it was added */
    val createdAt: Instant,
    /** To within a day, or null if it was never used */
    val lastUsedAt: Instant?,
) {
    companion object {
        /** Reads a passkey as the backend's functions return it */
        fun fromMap(fields: Map<*, *>) = Passkey(
            id = fields["id"] as String,
            name = fields["name"] as String,
            createdAt = Instant.fromEpochMilliseconds((fields["createdAt"] as Number).toLong()),
            lastUsedAt = (fields["lastUsedAt"] as? Number)?.let { Instant.fromEpochMilliseconds(it.toLong()) },
        )
    }
}
