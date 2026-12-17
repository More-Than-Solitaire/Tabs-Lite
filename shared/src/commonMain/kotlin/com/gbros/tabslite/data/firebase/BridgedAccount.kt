package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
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

// Accounts over the platform's Firebase SDK, for the iOS app: the counterparts of the Android app's
// FirebaseAccountAuth, CredentialManagerGoogleSignIn, FirestoreEntitlementSource and
// FirebaseAccountFunctions (app/src/full/java/.../platform/).

interface AuthStateListener {
    fun onUserChanged(user: AccountUser?)
}

interface AuthCallback {
    fun onDone()

    fun onError(error: FirebaseBridgeError)
}

/**
 * Firebase Auth, through the platform's SDK
 */
interface AuthBridge {
    /**
     * The signed in user right now, or null
     */
    fun signedInUser(): AccountUser?

    /**
     * Call [listener] whenever the signed in user changes, for as long as the app runs
     */
    fun listen(listener: AuthStateListener)

    fun signInWithGoogle(idToken: String, callback: AuthCallback)

    fun signInWithApple(idToken: String, rawNonce: String, callback: AuthCallback)

    /**
     * Email a sign-in link that opens in the app, continuing to [continueUrl] elsewhere
     */
    fun sendSignInLinkToEmail(email: String, continueUrl: String, callback: AuthCallback)

    fun isSignInWithEmailLink(link: String): Boolean

    fun signInWithEmailLink(email: String, link: String, callback: AuthCallback)

    fun signOut()
}

/** Firebase Auth's codes for a sign-in link that has expired, and for one that's used or broken, as the iOS bridge names them */
private val LINK_UNUSABLE_CODES = setOf("AUTH_17029", "AUTH_17030")

/**
 * [AccountAuth] over [AuthBridge]
 */
class BridgedAccountAuth(private val bridge: AuthBridge) : AccountAuth {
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

    override suspend fun sendSignInLinkToEmail(email: String, continueUrl: String) = await { bridge.sendSignInLinkToEmail(email, continueUrl, it) }

    override fun isSignInWithEmailLink(link: String): Boolean = bridge.isSignInWithEmailLink(link)

    override suspend fun signInWithEmailLink(email: String, link: String) = try {
        await { bridge.signInWithEmailLink(email, link, it) }
    } catch (ex: FirebaseBridgeException) {
        throw if (ex.code in LINK_UNUSABLE_CODES) AccountAuth.LinkUnusableException(ex.message, ex) else ex
    }

    override fun signOut() = bridge.signOut()

    private suspend fun await(start: (AuthCallback) -> Unit) = suspendCancellableCoroutine { continuation ->
        start(
            object : AuthCallback {
                override fun onDone() = continuation.resume(Unit)

                override fun onError(error: FirebaseBridgeError) = continuation.resumeWithException(FirebaseBridgeException(error.code, error.message))
            },
        )
    }
}

interface GoogleSignInCallback {
    fun onToken(idToken: String)

    /** The user closed the sign-in sheet */
    fun onCancelled()

    fun onError(error: FirebaseBridgeError)
}

/**
 * Google's sign-in sheet, through the platform's SDK (GoogleSignIn-iOS)
 */
interface GoogleSignInBridge {
    /** Whether Google sign-in is set up in this build (it needs an OAuth client ID) */
    val isAvailable: Boolean

    fun signIn(callback: GoogleSignInCallback)

    fun signOut()
}

/**
 * [GoogleSignIn] over [GoogleSignInBridge]. The bridge shows its sheet over the app's own window, so
 * the [UiHost] isn't used.
 */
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

/**
 * The platform has no window object to pass as a [UiHost]: its bridges find their own
 */
object NoUiHost : UiHost

/**
 * [EntitlementSource] over [FirestoreBridge]: listens to `entitlements/{uid}`, which Firestore caches
 * so Pro keeps working offline
 */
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

/**
 * [AccountFunctions] over [FunctionsBridge]
 */
class BridgedAccountFunctions(private val functions: FunctionsBridge) : AccountFunctions {
    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String) {
        call("linkPlayPurchase", mapOf("purchaseToken" to purchaseToken, "productId" to productId))
    }

    override suspend fun linkAppStorePurchase(signedTransaction: String) {
        call("linkAppStorePurchase", mapOf("signedTransaction" to signedTransaction))
    }

    override suspend fun deleteAccount() {
        call("deleteAccount", null)
    }

    private suspend fun call(name: String, data: Map<String, Any?>?): Any? = try {
        functions.call(name, data)
    } catch (ex: FirebaseBridgeException) {
        throw AccountFunctions.FunctionException(ex.code, ex.message, ex)
    }
}
