package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.cast.CastCodeNotFoundException
import com.gbros.tabslite.data.cast.CastSignaling
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/**
 * [CastSignaling] through `castPairings/{code}`, which the TV page creates with its `tvUid` and `expiresAt`. The phone
 * adds `offer` and `senderUid`, and the TV adds `answer`. The backend's rules allow only that, once each.
 */
class FirestoreCastSignaling(
    /** Reads and writes the pairing document */
    private val firestore: FirestoreBridge,
    /** The signed-in account, which the rules check has Pro; null if signed out */
    private val signedInUid: () -> String?,
    /** The current time */
    private val clock: Clock = Clock.System,
) : CastSignaling {
    override suspend fun exchange(code: String, offer: String): String {
        val uid = signedInUid() ?: throw IllegalStateException("Casting to a TV page needs an account")
        val path = "$COLLECTION/$code"
        val pairing = try {
            firestore.get(path, serverOnly = true)
        } catch (ex: FirebaseBridgeException) {
            // the rules refuse reading an expired pairing, so it looks the same as a wrong code
            if (ex.code == FirebaseBridgeException.PERMISSION_DENIED) throw CastCodeNotFoundException("Pairing $code can't be read")
            throw ex
        }
        val expiresAt = pairing?.fields?.get("expiresAt") as? Long
        if (pairing == null || expiresAt == null || expiresAt <= clock.now().toEpochMilliseconds()) {
            throw CastCodeNotFoundException("No TV shows $code")
        }
        // another phone got there first, so this TV isn't waiting any more
        if (pairing.fields["offer"] != null) throw CastCodeNotFoundException("$code is taken")
        firestore.update(path, mapOf("offer" to offer, "senderUid" to uid))
        return answers(path).first()
    }

    /** The answer the TV writes into the document at [path], once it's there */
    private fun answers(path: String) = callbackFlow {
        val listener = firestore.listenDocument(
            path,
            object : FirestoreDocumentCallback {
                override fun onDocument(document: FirestoreDocument?) {
                    if (document == null) close(CastCodeNotFoundException("The TV closed its code"))
                    (document?.fields?.get("answer") as? String)?.let { trySend(it) }
                }

                override fun onError(error: FirebaseBridgeError) {
                    close(FirebaseBridgeException(error.code, error.message))
                }
            },
        )
        awaitClose { listener.remove() }
    }

    private companion object {
        /** The collection of pairing documents, named by the TV's code */
        const val COLLECTION = "castPairings"
    }
}
