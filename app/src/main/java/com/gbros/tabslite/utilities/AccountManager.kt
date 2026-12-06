package com.gbros.tabslite.utilities

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.ActionCodeSettings
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.Date

/**
 * Tabs Lite Plus accounts: Firebase sign-in, the account's Plus entitlement, and linking a Play
 * purchase to the account.
 *
 * Anyone can sign in for free; Plus only gates features. The backend writes `entitlements/{uid}`
 * after verifying a purchase (`linkPlayPurchase` for Play; other stores later), and [isPlus] is the
 * gate every Plus feature checks. When a subscription ends the account stays, it just loses Plus.
 */
object AccountManager {
    /**
     * The domain Firebase hosts email sign-in links on. Dynamic Links was shut down, so email link
     * sign-in goes through Firebase Hosting instead.
     */
    private const val EMAIL_LINK_DOMAIN = "tabslite.firebaseapp.com"

    /**
     * Where an email sign-in link continues to. Must be an authorized domain in Firebase Auth.
     */
    private const val EMAIL_LINK_CONTINUE_URL = "https://tabslite.com/account"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val auth by lazy { Firebase.auth }
    private var entitlementListener: ListenerRegistration? = null
    private var initialized = false
    private val attemptedPurchaseTokens = mutableSetOf<String>()

    /**
     * The Plus entitlement stored by the backend for the signed in account
     */
    data class Entitlement(
        val active: Boolean,
        val expiresAt: Date?,
        /**
         * Whether Plus was granted manually with no end date (`sources.manual.unlimited` on the backend)
         */
        val hasNoEndDate: Boolean = false,
        /**
         * Whether the account has a Google Play subscription, current or lapsed, that Play can manage
         */
        val hasPlaySubscription: Boolean = false,
    ) {
        /**
         * Whether this entitlement grants Plus right now
         */
        val isCurrent: Boolean get() = active && (expiresAt?.after(Date()) ?: false)
    }

    /**
     * Progress of linking this device's Play purchase to the signed in account
     */
    sealed class LinkState {
        data object Idle : LinkState()
        data object Linking : LinkState()
        data object Linked : LinkState()

        /**
         * The purchase is already linked to a different account
         */
        data object BelongsToAnotherAccount : LinkState()

        /**
         * Linking failed for another reason (e.g. no internet). It's retried on the next app start
         * or sign-in.
         */
        data class Failed(val message: String?) : LinkState()
    }

    private val _currentUser = MutableStateFlow<FirebaseUser?>(null)

    /**
     * The signed in Firebase user, or null if signed out
     */
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _entitlement = MutableStateFlow<Entitlement?>(null)

    /**
     * The signed in account's Plus entitlement, or null if there's none or nobody is signed in
     */
    val entitlement: StateFlow<Entitlement?> = _entitlement.asStateFlow()

    private val _isPlus = MutableStateFlow(false)

    /**
     * Whether the signed in account has an active Tabs Lite Plus subscription. Gate Plus features on
     * this.
     */
    val isPlus: StateFlow<Boolean> = _isPlus.asStateFlow()

    /**
     * Whether the signed in account's entitlement has loaded (from the server or Firestore's cache)
     */
    private val entitlementLoaded = MutableStateFlow(false)

    private val _linkState = MutableStateFlow<LinkState>(LinkState.Idle)

    /**
     * Progress of linking this device's Play purchase to the signed in account
     */
    val linkState: StateFlow<LinkState> = _linkState.asStateFlow()

    /**
     * Start watching the signed in user and their entitlement, and link any unlinked Play purchase
     * once someone is signed in. Safe to call more than once.
     */
    fun init(context: Context) {
        if (initialized) return
        initialized = true

        BillingManager.init(context)

        auth.addAuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            if (user?.uid != _currentUser.value?.uid) {
                watchEntitlement(user)
            }
            _currentUser.value = user
        }

        // link this device's purchase to the account whenever both exist and the account doesn't
        // have Plus yet. This covers buying before signing in, signing in later, and app restarts.
        scope.launch {
            combine(currentUser, BillingManager.purchase, isPlus, entitlementLoaded) { user, purchase, plus, loaded ->
                if (user != null && purchase != null && !plus && loaded) purchase else null
            }.collect { purchase ->
                // wait for the entitlement to load so already-linked accounts aren't re-linked on every start
                if (purchase != null && purchase.purchaseToken !in attemptedPurchaseTokens) {
                    attemptedPurchaseTokens.add(purchase.purchaseToken)
                    linkPlayPurchase(purchase.purchaseToken)
                }
            }
        }
    }

    private fun watchEntitlement(user: FirebaseUser?) {
        entitlementListener?.remove()
        entitlementListener = null
        _entitlement.value = null
        _isPlus.value = false
        entitlementLoaded.value = false
        if (user == null) return

        // Firestore caches this document, so Plus keeps working offline
        entitlementListener = Firebase.firestore.collection("entitlements").document(user.uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Couldn't load the Plus entitlement", error)
                    entitlementLoaded.value = true
                    return@addSnapshotListener
                }
                val entitlement = if (snapshot != null && snapshot.exists()) {
                    val sources = snapshot.get("sources") as? Map<*, *>
                    val manual = sources?.get("manual") as? Map<*, *>
                    Entitlement(
                        active = snapshot.getBoolean("active") ?: false,
                        expiresAt = snapshot.getTimestamp("expiresAt")?.toDate(),
                        hasNoEndDate = manual?.get("active") == true && manual["unlimited"] == true,
                        hasPlaySubscription = sources?.containsKey("google_play") == true,
                    )
                } else null
                _entitlement.value = entitlement
                _isPlus.value = entitlement?.isCurrent ?: false
                entitlementLoaded.value = true
            }
    }

    /**
     * Whether Google sign-in is configured in this build. It needs an OAuth client in
     * google-services.json, which generates the `default_web_client_id` string.
     */
    fun isGoogleSignInAvailable(context: Context): Boolean = googleWebClientId(context) != null

    /**
     * Look up the Google web client ID generated from google-services.json. Looked up by name so the
     * app still builds before an OAuth client has been added to the Firebase project.
     */
    @SuppressLint("DiscouragedApi")
    private fun googleWebClientId(context: Context): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (id != 0) context.getString(id) else null
    }

    /**
     * Sign in with a Google account using Credential Manager
     *
     * @param activityContext An activity context, which Credential Manager needs to show its UI
     * @return null on success or if the user cancelled, otherwise an error message
     */
    suspend fun signInWithGoogle(activityContext: Context): String? {
        val webClientId = googleWebClientId(activityContext) ?: return "Google sign-in isn't set up in this build"
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()

        return try {
            val result = CredentialManager.create(activityContext).getCredential(activityContext, request)
            val credential = result.credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
                auth.signInWithCredential(GoogleAuthProvider.getCredential(googleCredential.idToken, null)).await()
                null
            } else {
                "Unexpected credential type"
            }
        } catch (_: GetCredentialCancellationException) {
            null
        } catch (_: NoCredentialException) {
            "No Google account found on this device. Add one in system settings, or sign in with an email link."
        } catch (ex: Exception) {
            Log.w(TAG, "Google sign-in failed", ex)
            ex.localizedMessage ?: ex.toString()
        }
    }

    /**
     * Email a passwordless sign-in link
     *
     * @return null on success, otherwise an error message
     */
    suspend fun sendEmailSignInLink(context: Context, dataAccess: DataAccess, email: String): String? {
        val settings = ActionCodeSettings.newBuilder()
            .setUrl(EMAIL_LINK_CONTINUE_URL)
            .setHandleCodeInApp(true)
            .setAndroidPackageName(context.packageName, true, null)
            .setLinkDomain(EMAIL_LINK_DOMAIN)
            .build()
        return try {
            auth.sendSignInLinkToEmail(email.trim(), settings).await()
            // remember the address so the link can complete sign-in when it opens the app
            dataAccess.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, email.trim()))
            null
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't send the sign-in email", ex)
            ex.localizedMessage ?: ex.toString()
        }
    }

    /**
     * Whether a link that opened the app is an email sign-in link
     */
    fun isEmailSignInLink(link: String?): Boolean = link != null && auth.isSignInWithEmailLink(link)

    /**
     * Finish signing in with an email link that opened the app
     *
     * @return null on success, otherwise an error message
     */
    suspend fun completeEmailSignIn(dataAccess: DataAccess, link: String): String? {
        val email = dataAccess.getPreferenceValue(Preference.PENDING_SIGN_IN_EMAIL)
        if (email.isNullOrBlank()) {
            return "Open the sign-in link on the same device you requested it from"
        }
        return try {
            auth.signInWithEmailLink(email, link).await()
            dataAccess.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, ""))
            null
        } catch (ex: Exception) {
            Log.w(TAG, "Email link sign-in failed", ex)
            ex.localizedMessage ?: ex.toString()
        }
    }

    /**
     * Ask the backend to verify this device's Play purchase and grant Plus to the signed in account
     */
    private suspend fun linkPlayPurchase(purchaseToken: String) {
        _linkState.value = LinkState.Linking
        try {
            Firebase.functions.getHttpsCallable("linkPlayPurchase")
                .call(mapOf("purchaseToken" to purchaseToken, "productId" to BillingManager.PLUS_PRODUCT_ID))
                .await()
            _linkState.value = LinkState.Linked
        } catch (ex: FirebaseFunctionsException) {
            Log.w(TAG, "Couldn't link the Play purchase: ${ex.code}", ex)
            _linkState.value = if (ex.code == FirebaseFunctionsException.Code.ALREADY_EXISTS) {
                LinkState.BelongsToAnotherAccount
            } else {
                attemptedPurchaseTokens.remove(purchaseToken)
                LinkState.Failed(ex.localizedMessage)
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't link the Play purchase", ex)
            attemptedPurchaseTokens.remove(purchaseToken)
            _linkState.value = LinkState.Failed(ex.localizedMessage)
        }
    }

    /**
     * A one-way hash of the signed in account's ID to attach to Play purchases, or null if nobody is
     * signed in. Matches what the backend computes, so it can check who bought a subscription.
     */
    fun obfuscatedAccountId(): String? {
        val uid = currentUser.value?.uid ?: return null
        return MessageDigest.getInstance("SHA-256").digest(uid.toByteArray())
            .joinToString("") { byte -> "%02x".format(byte) }
    }

    /**
     * Retry linking this device's purchase after a failure
     */
    fun retryLink() {
        val purchase = BillingManager.purchase.value ?: return
        if (currentUser.value == null) return
        scope.launch {
            attemptedPurchaseTokens.add(purchase.purchaseToken)
            linkPlayPurchase(purchase.purchaseToken)
        }
    }

    /**
     * Sign out of the account on this device. Local favorites and playlists are kept.
     */
    suspend fun signOut(context: Context) {
        auth.signOut()
        attemptedPurchaseTokens.clear()
        _linkState.value = LinkState.Idle
        try {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        } catch (ex: Exception) {
            Log.i(TAG, "Couldn't clear saved credentials", ex)
        }
    }

    /**
     * Permanently delete the account and everything stored for it on the server, then sign out.
     * Local favorites and playlists are kept. The Play subscription has to be cancelled separately.
     *
     * @return null on success, otherwise an error message
     */
    suspend fun deleteAccount(context: Context): String? {
        return try {
            Firebase.functions.getHttpsCallable("deleteAccount").call().await()
            signOut(context)
            null
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't delete the account", ex)
            ex.localizedMessage ?: ex.toString()
        }
    }
}
