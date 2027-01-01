package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.Passkey
import com.gbros.tabslite.data.Passkeys
import kotlin.time.Instant
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.TvSignInCode
import com.gbros.tabslite.data.TvSignInPoll
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of the bridged account services ([BridgedAccountAuth], [BridgedEntitlementSource] and the like) over fake bridges */
class BridgedAccountTest {
    /** The fake Firestore the services under test use */
    private val firestore = FakeFirestoreBridge()

    @Test
    fun authFollowsTheSignedInUser() = runTest {
        val bridge = FakeAuthBridge()
        val auth = BridgedAccountAuth(bridge)
        assertNull(auth.currentUser.value)

        bridge.listener?.onUserChanged(AccountUser("u1", "someone@example.com"))

        assertEquals("u1", auth.currentUser.value?.uid)
    }

    @Test
    fun appleSignInPassesTheTokenAndNonce() = runTest {
        val bridge = FakeAuthBridge()

        BridgedAccountAuth(bridge).signInWithAppleIdToken("token", "nonce")

        assertEquals(listOf("apple token nonce"), bridge.calls)
    }

    @Test
    fun authErrorsAreThrown() = runTest {
        val bridge = FakeAuthBridge(error = FirebaseBridgeError("INVALID_ARGUMENT", "expired"))

        assertFailsWith<FirebaseBridgeException> { BridgedAccountAuth(bridge).signInWithEmailLink("a@b.c", "link") }
    }

    @Test
    fun emailSignInFailuresTheUserCanFixHaveTheirOwnExceptions() = runTest {
        fun auth(code: String) = BridgedAccountAuth(FakeAuthBridge(error = FirebaseBridgeError(code, "failed")))

        assertFailsWith<AccountAuth.LinkUnusableException> { auth("AUTH_17029").signInWithEmailLink("a@b.c", "link") }
        assertFailsWith<AccountAuth.InvalidEmailException> { auth("AUTH_17008").signInWithEmailLink("a@b.c", "link") }
        assertFailsWith<AccountAuth.InvalidEmailException> { auth("AUTH_17008").sendSignInLinkToEmail("a", "https://tabslite.com") }
        assertFailsWith<AccountAuth.TooManyAttemptsException> { auth("AUTH_17010").sendSignInLinkToEmail("a@b.c", "https://tabslite.com") }
    }

    @Test
    fun googleSignInCancelIsNotAnError() = runTest {
        val google = BridgedGoogleSignIn(
            object : GoogleSignInBridge {
                override val isAvailable = true

                override fun signIn(callback: GoogleSignInCallback) = callback.onCancelled()

                override fun signOut() = Unit
            },
        )

        assertEquals(GoogleSignIn.Result.Cancelled, google.requestIdToken(NoUiHost))
    }

    @Test
    fun entitlementIsTheAccountsDocument() = runTest {
        val source = BridgedEntitlementSource(firestore)
        val updates = mutableListOf<EntitlementSource.Update>()
        val job = launch { source.observe("u1").take(2).toList(updates) }
        runCurrent()

        firestore.documentListeners.getValue("entitlements/u1").onDocument(FirestoreDocument("u1", mapOf("active" to true)))
        firestore.documentListeners.getValue("entitlements/u1").onDocument(null)
        job.join()

        assertEquals<List<EntitlementSource.Update>>(listOf(EntitlementSource.Update.Loaded(mapOf("active" to true)), EntitlementSource.Update.Loaded(null)), updates)
        assertEquals(1, firestore.removedListeners)
    }

    @Test
    fun refusedFunctionKeepsItsCode() = runTest {
        val functions = BridgedAccountFunctions(
            object : FunctionsBridge {
                override fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback) =
                    callback.onError(FirebaseBridgeError(AccountFunctions.FunctionException.ALREADY_EXISTS, "linked elsewhere"))
            },
        )

        val error = assertFailsWith<AccountFunctions.FunctionException> { functions.linkPlayPurchase("token", "product") }
        assertEquals(AccountFunctions.FunctionException.ALREADY_EXISTS, error.code)
    }

    /** [BridgedAccountFunctions] whose callable functions return [results], by name; each call is added to [calls] with its data */
    private fun functionsReturning(results: Map<String, Any?>, calls: MutableList<Pair<String, Map<String, Any?>?>>) = BridgedAccountFunctions(
        object : FunctionsBridge {
            override fun call(name: String, data: Map<String, Any?>?, callback: FunctionsCallback) {
                calls += name to data
                callback.onResult(results.getValue(name))
            }
        },
    )

    @Test
    fun pushDevicesAndReviewEmailsAreSentAsTheBackendExpects() = runTest {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()
        val functions = functionsReturning(mapOf("registerPushDevice" to null, "unregisterPushDevice" to null, "setReviewEmails" to null), calls)

        functions.registerPushDevice("fid1")
        functions.unregisterPushDevice("fid1")
        functions.setReviewEmails(false)

        assertEquals(
            listOf<Pair<String, Map<String, Any?>?>>(
                "registerPushDevice" to mapOf("fid" to "fid1", "platform" to "android"),
                "unregisterPushDevice" to mapOf("fid" to "fid1"),
                "setReviewEmails" to mapOf("enabled" to false),
            ),
            calls,
        )
    }

    @Test
    fun passkeysPassTheirOptionsAndAnswersAsTheyAre() = runTest {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()
        val passkey = mapOf("id" to "1", "name" to "iPhone", "createdAt" to 1_000.0, "lastUsedAt" to null)
        val functions = functionsReturning(
            mapOf(
                "startPasskeySignIn" to mapOf("options" to "{\"challenge\":\"c\"}"),
                "finishPasskeySignIn" to mapOf("token" to "t"),
                "finishPasskeyRegistration" to mapOf("passkey" to passkey),
                "listPasskeys" to mapOf("passkeys" to listOf(passkey, passkey + ("lastUsedAt" to 2_000L))),
            ),
            calls,
        )

        assertEquals("{\"challenge\":\"c\"}", functions.startPasskeySignIn())
        assertEquals("t", functions.finishPasskeySignIn("answer"))
        val added = functions.finishPasskeyRegistration("made", "iPhone")
        assertEquals(Passkey("1", "iPhone", createdAt = Instant.fromEpochMilliseconds(1_000), lastUsedAt = null), added)
        assertEquals(listOf(null, Instant.fromEpochMilliseconds(2_000)), functions.listPasskeys().map { it.lastUsedAt })
        assertEquals("finishPasskeySignIn" to mapOf("response" to "answer"), calls[1])
        assertEquals("finishPasskeyRegistration" to mapOf("response" to "made", "name" to "iPhone"), calls[2])
    }

    @Test
    fun aPasskeyPromptEndsAsTheBridgeSays() = runTest {
        var end: (PasskeyCallback) -> Unit = {}
        val passkeys = BridgedPasskeys(
            object : PasskeyBridge {
                override val isAvailable = true
                override val deviceName = "iPhone"

                override fun create(optionsJson: String, callback: PasskeyCallback) = end(callback)

                override fun get(optionsJson: String, callback: PasskeyCallback) = end(callback)
            },
        )

        end = { it.onAnswer("answer") }
        assertEquals("answer", (passkeys.get(NoUiHost, "{}") as Passkeys.Result.Answer).json)
        end = { it.onCancelled() }
        assertEquals(Passkeys.Result.Cancelled, passkeys.get(NoUiHost, "{}"))
        end = { it.onAlreadyAdded() }
        assertEquals(Passkeys.Result.AlreadyAdded, passkeys.create(NoUiHost, "{}"))
        end = { it.onError(FirebaseBridgeError("PASSKEY_1004", "failed")) }
        assertFailsWith<FirebaseBridgeException> { passkeys.create(NoUiHost, "{}") }
    }

    @Test
    fun aTvSignsInWithTheCodeItShows() = runTest {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()
        val started = mapOf("secret" to "s3cret", "userCode" to "BCDFGHJK", "expiresInSeconds" to 600L, "pollIntervalSeconds" to 5L)
        val code = functionsReturning(mapOf("startTvSignIn" to started), calls).startTvSignIn()
        assertEquals(TvSignInCode("s3cret", "BCDFGHJK", expiresInSeconds = 600, pollIntervalSeconds = 5), code)

        suspend fun poll(result: Map<String, Any?>) = functionsReturning(mapOf("pollTvSignIn" to result), calls).pollTvSignIn(code.secret)
        assertEquals(TvSignInPoll.Pending, poll(mapOf("status" to "pending")))
        assertEquals(TvSignInPoll.Expired, poll(mapOf("status" to "expired")))
        val approved = assertIs<TvSignInPoll.Approved>(poll(mapOf("status" to "approved", "token" to "t0ken")))
        assertEquals("pollTvSignIn" to mapOf<String, Any?>("secret" to "s3cret"), calls.last())

        val bridge = FakeAuthBridge()
        BridgedAccountAuth(bridge).signInWithCustomToken(approved.token)
        assertEquals(listOf("custom t0ken"), bridge.calls)
    }

    @Test
    fun playlistWritesMergeWithTheServerTime() = runTest {
        BridgedRemotePlaylistStore(firestore).mergeAndWait("p1", mapOf("title" to "Gig"))

        val (path, fields, merge) = firestore.sets.single()
        assertEquals("playlists/p1", path)
        assertTrue(merge)
        assertEquals("Gig", fields["title"])
        assertEquals(FirestoreFieldValue.ServerTimestamp, fields["updatedAt"])
    }

    @Test
    fun favoritesIdIsCreatedOnce() = runTest {
        val store = BridgedRemotePlaylistStore(firestore)

        val first = store.getOrCreateFavoritesId("u1") { "new" }
        val second = store.getOrCreateFavoritesId("u1") { "another" }

        assertEquals("new", first)
        assertEquals("new", second)
        assertEquals(mapOf<String, Any?>("favoritesPlaylistId" to "new"), firestore.documents["users/u1"])
    }

    @Test
    fun ownedPlaylistsIncludeWhetherTheyAreCached() = runTest {
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("p1", mapOf("title" to "Gig"))), isFromCache = true) }

        val snapshot = BridgedRemotePlaylistStore(firestore).observeOwned("u1").first()

        assertEquals(RemotePlaylistStore.Snapshot(listOf(RemotePlaylistStore.Document("p1", mapOf("title" to "Gig"))), isFromCache = true), snapshot)
        assertEquals(FirestoreQuery("playlists", FirestoreFilter.And(listOf(FirestoreFilter.EqualTo("ownerUid", "u1"), FirestoreFilter.EqualTo("deleted", false))), limit = 1000) to true, firestore.queryListeners.single())
    }

    @Test
    fun playlistOthersCantReadIsNull() = runTest {
        firestore.documentError = FirebaseBridgeError(FirebaseBridgeException.PERMISSION_DENIED, "not shared")

        assertNull(BridgedRemotePlaylistStore(firestore).read("p1"))
    }
}

/** An [AuthBridge] that records each sign-in call and finishes it with [error], or successfully if that's null */
private class FakeAuthBridge(private val error: FirebaseBridgeError? = null) : AuthBridge {
    /** The listener [listen] was given, null until then */
    var listener: AuthStateListener? = null
    /** Each sign-in call made, as a short description, in order */
    val calls = mutableListOf<String>()

    override fun signedInUser(): AccountUser? = null

    override fun listen(listener: AuthStateListener) {
        this.listener = listener
    }

    /** Records [call] and finishes [callback] with [error], or as done if there's none */
    private fun finish(call: String, callback: AuthCallback) {
        calls += call
        error?.let { callback.onError(it) } ?: callback.onDone()
    }

    override fun signInWithGoogle(idToken: String, callback: AuthCallback) = finish("google $idToken", callback)

    override fun signInWithApple(idToken: String, rawNonce: String, callback: AuthCallback) = finish("apple $idToken $rawNonce", callback)

    override fun sendSignInLinkToEmail(email: String, continueUrl: String, callback: AuthCallback) = finish("send", callback)

    override fun isSignInWithEmailLink(link: String): Boolean = true

    override fun signInWithEmailLink(email: String, link: String, callback: AuthCallback) = finish("link", callback)

    override fun signInWithCustomToken(token: String, callback: AuthCallback) = finish("custom $token", callback)

    override fun signOut() = Unit
}
