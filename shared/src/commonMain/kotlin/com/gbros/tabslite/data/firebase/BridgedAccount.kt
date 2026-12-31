package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.OwnSponsorship
import com.gbros.tabslite.data.Passkey
import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.TvSignInCode
import com.gbros.tabslite.data.TvSignInPoll
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Told when the signed-in user changes */
interface AuthStateListener {
    /** Called with the newly signed-in user, or null once nobody is */
    fun onUserChanged(user: AccountUser?)
}

/** Told how an [AuthBridge] request ended */
interface AuthCallback {
    /** Called when the request succeeded */
    fun onDone()

    /** Called if the request failed */
    fun onError(error: FirebaseBridgeError)
}

/** Firebase Auth, through the platform's SDK */
interface AuthBridge {
    /** The user signed in now, or null if nobody is */
    fun signedInUser(): AccountUser?

    /** For as long as the app runs */
    fun listen(listener: AuthStateListener)

    /** Signs in with a Google ID token */
    fun signInWithGoogle(idToken: String, callback: AuthCallback)

    /** Signs in with an Apple ID token and the nonce its request was made with */
    fun signInWithApple(idToken: String, rawNonce: String, callback: AuthCallback)

    /** The link opens in the app, continuing to [continueUrl] elsewhere */
    fun sendSignInLinkToEmail(email: String, continueUrl: String, callback: AuthCallback)

    /** Whether [link] is a sign-in link from [sendSignInLinkToEmail] */
    fun isSignInWithEmailLink(link: String): Boolean

    /** Signs in as [email] with the sign-in [link] it was sent */
    fun signInWithEmailLink(email: String, link: String, callback: AuthCallback)

    /** Signs in with a token the backend made for the account, once a TV's code was approved */
    fun signInWithCustomToken(token: String, callback: AuthCallback)

    /** Signs the user out */
    fun signOut()
}

/** Firebase Auth's codes for a sign-in link that has expired, and for one that's used or broken, as the iOS bridge names them */
private val LINK_UNUSABLE_CODES = setOf("AUTH_17029", "AUTH_17030")

/** Firebase Auth's code on iOS for something that isn't an email address, or not the one a link was sent to */
private const val INVALID_EMAIL_CODE = "AUTH_17008"

/** Firebase Auth's code on iOS for too many attempts from this device */
private const val TOO_MANY_REQUESTS_CODE = "AUTH_17010"

/** [AccountAuth] over [AuthBridge] */
class BridgedAccountAuth(private val bridge: AuthBridge) : AccountAuth {
    /** The signed-in user, kept up to date by the bridge's listener */
    private val user = MutableStateFlow(bridge.signedInUser())

    init {
        bridge.listen(
            object : AuthStateListener {
                override fun onUserChanged(user: AccountUser?) {
                    this@BridgedAccountAuth.user.value = user
                }
            },
        )
    }

    override val currentUser: StateFlow<AccountUser?> = user.asStateFlow()

    override suspend fun signInWithGoogleIdToken(idToken: String) = await { bridge.signInWithGoogle(idToken, it) }

    override suspend fun signInWithAppleIdToken(idToken: String, rawNonce: String) = await { bridge.signInWithApple(idToken, rawNonce, it) }

    override suspend fun sendSignInLinkToEmail(email: String, continueUrl: String) = awaitEmail { bridge.sendSignInLinkToEmail(email, continueUrl, it) }

    override suspend fun signInWithCustomToken(token: String) = await { bridge.signInWithCustomToken(token, it) }

    override fun isSignInWithEmailLink(link: String): Boolean = bridge.isSignInWithEmailLink(link)

    override suspend fun signInWithEmailLink(email: String, link: String) = awaitEmail { bridge.signInWithEmailLink(email, link, it) }

    override fun signOut() = bridge.signOut()

    /** [await] for signing in by email, throwing [AccountAuth]'s own exceptions for the failures it has one for */
    private suspend fun awaitEmail(start: (AuthCallback) -> Unit) = try {
        await(start)
    } catch (ex: FirebaseBridgeException) {
        throw when (ex.code) {
            in LINK_UNUSABLE_CODES -> AccountAuth.LinkUnusableException(ex.message, ex)
            INVALID_EMAIL_CODE -> AccountAuth.InvalidEmailException(ex)
            TOO_MANY_REQUESTS_CODE -> AccountAuth.TooManyAttemptsException(ex)
            else -> ex
        }
    }

    /** Runs [start] with a callback, returning once it succeeds; throws [FirebaseBridgeException] if it fails */
    private suspend fun await(start: (AuthCallback) -> Unit) = suspendCancellableCoroutine { continuation ->
        start(
            object : AuthCallback {
                override fun onDone() = continuation.resume(Unit)

                override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(FirebaseBridgeException(error.code, error.message))
            },
        )
    }
}

/** Told how a Google sign-in ended */
interface GoogleSignInCallback {
    /** Called with the Google ID token once the user signed in */
    fun onToken(idToken: String)

    /** Called if the user closed the sign-in sheet */
    fun onCancelled()

    /** Called if the sign-in failed */
    fun onError(error: FirebaseBridgeError)
}

/** Google's sign-in sheet, through the platform's SDK */
interface GoogleSignInBridge {
    /** Google sign-in needs an OAuth client ID, which a build may not have */
    val isAvailable: Boolean

    /** Shows the sign-in sheet */
    fun signIn(callback: GoogleSignInCallback)

    /** Signs out of Google, for [GoogleSignIn.clearCredentials] */
    fun signOut()
}

/** The bridge shows its sheet over the app's own window, so the [UiHost] isn't used. */
class BridgedGoogleSignIn(private val bridge: GoogleSignInBridge) : GoogleSignIn {
    override val isAvailable: Boolean get() = bridge.isAvailable

    override suspend fun requestIdToken(host: UiHost): GoogleSignIn.Result = suspendCancellableCoroutine { continuation ->
        bridge.signIn(
            object : GoogleSignInCallback {
                override fun onToken(idToken: String) = continuation.resume(GoogleSignIn.Result.Token(idToken))

                override fun onCancelled() = continuation.resume(GoogleSignIn.Result.Cancelled)

                override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(FirebaseBridgeException(error.code, error.message))
            },
        )
    }

    override suspend fun clearCredentials() = bridge.signOut()
}

/** Told how a passkey prompt ended */
interface PasskeyCallback {
    /** Called with the passkey's answer, as WebAuthn's JSON */
    fun onAnswer(json: String)

    /** Called if the user closed the prompt; iOS says the same if there's no passkey to sign in with */
    fun onCancelled()

    /** Called if this device already has a passkey for the account */
    fun onAlreadyAdded()

    /** Called if it failed for another reason */
    fun onError(error: FirebaseBridgeError)
}

/** The platform's passkey prompts */
interface PasskeyBridge {
    /** Passkeys need the app to be associated with tabslite.com, which a build may not be */
    val isAvailable: Boolean

    /** What to call a passkey made on this device */
    val deviceName: String

    /** Shows the prompt that makes a passkey for WebAuthn's creation options */
    fun create(optionsJson: String, callback: PasskeyCallback)

    /** Shows the prompt that picks a passkey for WebAuthn's request options */
    fun get(optionsJson: String, callback: PasskeyCallback)
}

/** [Passkeys] over [PasskeyBridge], which shows its prompts over the app's own window, so the [UiHost] isn't used */
class BridgedPasskeys(private val bridge: PasskeyBridge) : Passkeys {
    override val isAvailable: Boolean get() = bridge.isAvailable

    override val deviceName: String get() = bridge.deviceName

    override suspend fun create(host: UiHost, optionsJson: String): Passkeys.Result = await { bridge.create(optionsJson, it) }

    override suspend fun get(host: UiHost, optionsJson: String): Passkeys.Result = await { bridge.get(optionsJson, it) }

    /** Runs [start] with a callback and returns how it ended; throws [FirebaseBridgeException] if it fails */
    private suspend fun await(start: (PasskeyCallback) -> Unit): Passkeys.Result = suspendCancellableCoroutine { continuation ->
        start(
            object : PasskeyCallback {
                override fun onAnswer(json: String) = continuation.resume(Passkeys.Result.Answer(json))

                override fun onCancelled() = continuation.resume(Passkeys.Result.Cancelled)

                override fun onAlreadyAdded() = continuation.resume(Passkeys.Result.AlreadyAdded)

                override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(FirebaseBridgeException(error.code, error.message))
            },
        )
    }
}

/** The platform has no window object to pass as a [UiHost]: its bridges find their own */
object NoUiHost : UiHost

/** Listens to `entitlements/{uid}`, which Firestore caches so Pro keeps working offline */
class BridgedEntitlementSource(private val firestore: FirestoreBridge) : EntitlementSource {
    override fun observe(uid: String): Flow<EntitlementSource.Update> = callbackFlow {
        val listener = firestore.listenDocument(
            "entitlements/$uid",
            object : FirestoreDocumentCallback {
                override fun onDocument(document: FirestoreDocument?) {
                    trySend(EntitlementSource.Update.Loaded(document?.fields))
                }

                override fun onError(error: FirebaseBridgeError) {
                    AppLog.w(TAG, "Couldn't load the Pro entitlement (${error.code})")
                    trySend(EntitlementSource.Update.Failed)
                }
            },
        )
        awaitClose { listener.remove() }
    }
}

/** [AccountFunctions] over [FunctionsBridge] */
class BridgedAccountFunctions(private val functions: FunctionsBridge) : AccountFunctions {
    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String) {
        call("linkPlayPurchase", mapOf("purchaseToken" to purchaseToken, "productId" to productId))
    }

    override suspend fun linkAppStorePurchase(signedTransaction: String) {
        call("linkAppStorePurchase", mapOf("signedTransaction" to signedTransaction))
    }

    override suspend fun linkPlaySponsorship(purchaseToken: String, productId: String, name: String) {
        call("linkPlaySponsorship", mapOf("purchaseToken" to purchaseToken, "productId" to productId, "name" to name))
    }

    override suspend fun mySponsorships(): List<OwnSponsorship> {
        val data = call("mySponsorship", null) as Map<*, *>
        return (data["sponsorships"] as List<*>).map { OwnSponsorship.fromMap(it as Map<*, *>) }
    }

    override suspend fun claimSponsoredPro() {
        call("claimSponsoredPro", null)
    }

    override suspend fun deleteAccount() {
        call("deleteAccount", null)
    }

    override suspend fun startTvSignIn(): TvSignInCode {
        val data = call("startTvSignIn", null) as Map<*, *>
        return TvSignInCode(
            secret = data["secret"] as String,
            userCode = data["userCode"] as String,
            expiresInSeconds = (data["expiresInSeconds"] as Number).toLong(),
            pollIntervalSeconds = (data["pollIntervalSeconds"] as Number).toLong(),
        )
    }

    override suspend fun pollTvSignIn(secret: String): TvSignInPoll {
        val data = call("pollTvSignIn", mapOf("secret" to secret)) as Map<*, *>
        return when (data["status"]) {
            "approved" -> TvSignInPoll.Approved(data["token"] as String)
            "expired" -> TvSignInPoll.Expired
            else -> TvSignInPoll.Pending
        }
    }

    override suspend fun startPasskeySignIn(): String = (call("startPasskeySignIn", null) as Map<*, *>)["options"] as String

    override suspend fun finishPasskeySignIn(answer: String): String =
        (call("finishPasskeySignIn", mapOf("response" to answer)) as Map<*, *>)["token"] as String

    override suspend fun startPasskeyRegistration(): String = (call("startPasskeyRegistration", null) as Map<*, *>)["options"] as String

    override suspend fun finishPasskeyRegistration(answer: String, name: String): Passkey {
        val data = call("finishPasskeyRegistration", mapOf("response" to answer, "name" to name)) as Map<*, *>
        return Passkey.fromMap(data["passkey"] as Map<*, *>)
    }

    override suspend fun listPasskeys(): List<Passkey> =
        ((call("listPasskeys", null) as Map<*, *>)["passkeys"] as List<*>).map { Passkey.fromMap(it as Map<*, *>) }

    override suspend fun deletePasskey(id: String) {
        call("deletePasskey", mapOf("id" to id))
    }

    // Android is the only app with push notifications so far
    override suspend fun registerPushDevice(installationId: String) {
        call("registerPushDevice", mapOf("fid" to installationId, "platform" to "android"))
    }

    override suspend fun unregisterPushDevice(installationId: String) {
        call("unregisterPushDevice", mapOf("fid" to installationId))
    }

    override suspend fun setReviewEmails(enabled: Boolean) {
        call("setReviewEmails", mapOf("enabled" to enabled))
    }

    override suspend fun approveTvSignIn(userCode: String) {
        call("approveTvSignIn", mapOf("userCode" to userCode))
    }

    /** What the callable function [name] returned; throws [AccountFunctions.FunctionException] if it fails */
    private suspend fun call(name: String, data: Map<String, Any?>?): Any? = try {
        functions.call(name, data)
    } catch (ex: FirebaseBridgeException) {
        throw AccountFunctions.FunctionException(ex.code, ex.message, ex)
    }
}
