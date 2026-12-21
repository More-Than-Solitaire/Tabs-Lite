package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.cast.CastAnswerSignaling
import com.gbros.tabslite.data.cast.CastCodeNotFoundException
import com.gbros.tabslite.data.cast.CastLaunchId
import com.gbros.tabslite.data.cast.CastLaunchSignaling
import com.gbros.tabslite.data.cast.CastSignaling
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/** The collection of pairing documents, named by the TV page's code or by a [CastLaunchId] */
private const val COLLECTION = "castPairings"

/**
 * [CastSignaling] and [CastLaunchSignaling] through `castPairings`. For a code: through `castPairings/{code}`, which the TV page creates with its `tvUid` and `expiresAt`. The phone
 * adds `offer` and `senderUid`, and the TV adds `answer`. For a TV app the phone launches, the phone creates
 * `castPairings/{launchId}` with its offer, and the TV adds `answer` and `tvUid`. The backend's rules allow only that, once each.
 */
class FirestoreCastSignaling(
    /** Reads and writes the pairing document */
    private val firestore: FirestoreBridge,
    /** The signed-in account, which the rules check has Pro; null if signed out */
    private val signedInUid: () -> String?,
    /** The current time */
    private val clock: Clock = Clock.System,
) : CastSignaling, CastLaunchSignaling {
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

    override suspend fun offer(offer: String, launch: suspend (launchId: String) -> Unit): String {
        val uid = signedInUid() ?: throw IllegalStateException("Casting to a TV app needs an account")
        val id = CastLaunchId.new()
        val path = "$COLLECTION/$id"
        try {
            firestore.set(
                path,
                mapOf(
                    "senderUid" to uid,
                    "createdAt" to FirestoreFieldValue.ServerTimestamp,
                    "expiresAt" to FirestoreFieldValue.Timestamp(clock.now().toEpochMilliseconds() + LAUNCH_LIFETIME_MS),
                    "offer" to offer,
                ),
            )
            launch(id)
            return answers(path).first()
        } finally {
            // not waited for: the answer shouldn't be, and a document that's left expires anyway
            firestore.deleteDocument(path, IgnoreResult)
        }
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

    /** For a write whose outcome doesn't matter */
    private object IgnoreResult : FirestoreWriteCallback {
        override fun onDone() = Unit
        override fun onError(error: FirebaseBridgeError) = Unit
    }

    private companion object {
        /** How long a launched TV app has to answer, in ms; the rules allow 15 minutes, for a phone whose clock is off */
        const val LAUNCH_LIFETIME_MS = 5 * 60_000L
    }
}

/** The TV app's side of [FirestoreCastSignaling]'s launches */
class FirestoreCastAnswerSignaling(
    /** Reads and writes the pairing document, signed in (anonymously is enough) */
    private val firestore: FirestoreBridge,
    /** Signs in if needed, and returns the uid; throws if it can't */
    private val signIn: suspend () -> String,
) : CastAnswerSignaling {
    override suspend fun offer(launchId: String): String {
        signIn()
        val pairing = try {
            firestore.get("$COLLECTION/$launchId", serverOnly = true)
        } catch (ex: FirebaseBridgeException) {
            // the rules refuse a document that's gone or expired
            if (ex.code == FirebaseBridgeException.PERMISSION_DENIED) throw CastCodeNotFoundException("The offer can't be read")
            throw ex
        }
        return pairing?.fields?.get("offer") as? String ?: throw CastCodeNotFoundException("There's no offer")
    }

    override suspend fun answer(launchId: String, answer: String) =
        firestore.update("$COLLECTION/$launchId", mapOf("answer" to answer, "tvUid" to signIn()))
}
