package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.cast.CastCodeNotFoundException
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Clock

/** Tests of [FirestoreCastSignaling] */
class FirestoreCastSignalingTest {
    /** The pairing documents */
    private val firestore = FakeFirestoreBridge()

    /** The phone, signed in as pro-user */
    private val phone = FirestoreCastSignaling(firestore, signedInUid = { "pro-user" })

    /** The pairing document of the TV page showing ABC234 */
    private val path = "castPairings/ABC234"

    /** What a TV page writes, valid for another [minutes] */
    private fun pairing(minutes: Int = 10) = mapOf("tvUid" to "tv-anon", "expiresAt" to Clock.System.now().toEpochMilliseconds() + minutes * 60_000L)

    @Test
    fun addsTheOfferThenWaitsForTheAnswer() = runTest {
        firestore.documents[path] = pairing()
        val answer = async { phone.exchange("ABC234", "the offer") }
        testScheduler.runCurrent()
        // exactly what the backend's rules allow
        assertEquals(path to mapOf<String, Any?>("offer" to "the offer", "senderUid" to "pro-user"), firestore.updates.single())

        val listener = firestore.documentListeners.getValue(path)
        listener.onDocument(FirestoreDocument("ABC234", mapOf("offer" to "the offer")))
        listener.onDocument(FirestoreDocument("ABC234", mapOf("offer" to "the offer", "answer" to "the answer")))
        assertEquals("the answer", answer.await())
    }

    @Test
    fun aCodeThatIsWrongExpiredOrTakenIsNotFound() = runTest {
        assertFailsWith<CastCodeNotFoundException> { phone.exchange("ABC234", "the offer") }
        firestore.documents[path] = pairing(minutes = -1)
        assertFailsWith<CastCodeNotFoundException> { phone.exchange("ABC234", "the offer") }
        firestore.documents[path] = pairing() + ("offer" to "another phone's")
        assertFailsWith<CastCodeNotFoundException> { phone.exchange("ABC234", "the offer") }
        firestore.documentError = FirebaseBridgeError(FirebaseBridgeException.PERMISSION_DENIED, "refused")
        assertFailsWith<CastCodeNotFoundException> { phone.exchange("ABC234", "the offer") }
    }
}
