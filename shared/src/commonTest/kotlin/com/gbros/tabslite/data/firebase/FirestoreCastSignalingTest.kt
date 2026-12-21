package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.cast.CastCodeNotFoundException
import com.gbros.tabslite.data.cast.CastLaunchId
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Tests of the launch side of [FirestoreCastSignaling], and of [FirestoreCastAnswerSignaling] */
class FirestoreCastSignalingTest {
    /** The pairing documents */
    private val firestore = FakeFirestoreBridge()

    /** The phone, signed in as pro-user */
    private val phone = FirestoreCastSignaling(firestore, signedInUid = { "pro-user" })

    /** The TV app, signed in anonymously */
    private val tv = FirestoreCastAnswerSignaling(firestore, signIn = { "tv-anon" })

    @Test
    fun aLaunchStoresTheOfferThenWaitsForTheAnswerAndCleansUp() = runTest {
        var launched: String? = null
        val answer = async { phone.offer("the offer") { launched = it } }
        testScheduler.runCurrent()
        val id = launched!!
        assertTrue(CastLaunchId.isValid(id))
        val (path, fields, _) = firestore.sets.single()
        assertEquals("castPairings/$id", path)
        // exactly what the backend's rules allow
        assertEquals(setOf("senderUid", "createdAt", "expiresAt", "offer"), fields.keys)
        assertEquals("pro-user", fields["senderUid"])

        val listener = firestore.documentListeners.getValue(path)
        listener.onDocument(FirestoreDocument(id, mapOf("offer" to "the offer")))
        listener.onDocument(FirestoreDocument(id, mapOf("offer" to "the offer", "answer" to "the answer")))
        assertEquals("the answer", answer.await())
        assertEquals(listOf(path), firestore.deletes)
    }

    @Test
    fun aFailedLaunchDeletesTheOffer() = runTest {
        assertFailsWith<IllegalStateException> { phone.offer("the offer") { error("refused") } }
        assertEquals(1, firestore.deletes.size)
    }

    @Test
    fun theTvReadsTheOfferAndAnswersWithItsUid() = runTest {
        val id = CastLaunchId.new()
        firestore.documents["castPairings/$id"] = mapOf("offer" to "the offer")
        assertEquals("the offer", tv.offer(id))
        tv.answer(id, "the answer")
        assertEquals("castPairings/$id" to mapOf<String, Any?>("answer" to "the answer", "tvUid" to "tv-anon"), firestore.updates.single())
    }

    @Test
    fun anOfferTheRulesRefuseIsGone() = runTest {
        assertFailsWith<CastCodeNotFoundException> { tv.offer(CastLaunchId.new()) }
        firestore.documentError = FirebaseBridgeError(FirebaseBridgeException.PERMISSION_DENIED, "refused")
        assertFailsWith<CastCodeNotFoundException> { tv.offer(CastLaunchId.new()) }
    }
}
