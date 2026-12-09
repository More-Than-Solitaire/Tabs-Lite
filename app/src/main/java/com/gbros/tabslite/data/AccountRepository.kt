package com.gbros.tabslite.data

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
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
import io.sentry.Sentry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.Date

/**
 * Tabs Lite Pro accounts: Firebase sign-in, the account's Pro entitlement, and linking a Play
 * purchase to the account.
 *
 * Anyone can sign in for free; Pro only gates features. The backend writes `entitlements/{uid}`
 * after verifying a purchase (`linkPlayPurchase` for Play; other stores later), and [isPlus] is the
 * gate every Pro feature checks. When a subscription ends the account stays, it just loses Pro.
 *
 * Firebase is only touched once [start] is called (or an action needs it), so this can be created
 * where Firebase isn't set up, such as in tests.
 */
class AccountRepository(context: Context, private val dataAccess: DataAccess, private val scope: CoroutineScope) {
    private val context = context.applicationContext
    private val auth by lazy { Firebase.auth }
    private var entitlementListener: ListenerRegistration? = null
    private var initialized = false
    private val attemptedPurchaseTokens = mutableSetOf<String>()
    private val billing = PlayBilling(context.applicationContext, scope)

    /**
     * The Pro entitlement stored by the backend for the signed in account
     */
    data class Entitlement(
        val active: Boolean,
        val expiresAt: Date?,
        /**
         * Whether Pro was granted manually with no end date (`sources.manual.unlimited` on the backend)
         */
        val hasNoEndDate: Boolean = false,
        /**
         * Whether the account has a Google Play subscription, current or lapsed, that Play can manage
         */
        val hasPlaySubscription: Boolean = false,
    ) {
        /**
         * Whether this entitlement grants Pro right now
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

    private val _signedInUid = MutableStateFlow<String?>(null)

    /**
     * The signed in user's ID, or null if signed out. Use this rather than [currentUser] for
     * features that only need to know whether (and who) someone is signed in.
     */
    val signedInUid: StateFlow<String?> = _signedInUid.asStateFlow()

    /**
     * Pretend [uid] is signed in (or nobody, for null), for tests, which don't start Firebase
     */
    @VisibleForTesting
    fun signInForTesting(uid: String?) {
        _signedInUid.value = uid
    }

    private val _entitlement = MutableStateFlow<Entitlement?>(null)

    /**
     * The signed in account's Pro entitlement, or null if there's none or nobody is signed in
     */
    val entitlement: StateFlow<Entitlement?> = _entitlement.asStateFlow()

    private val _isPlus = MutableStateFlow(false)

    /**
     * Whether the signed in account has an active Tabs Lite Pro subscription. Gate Pro features on
     * this.
     */
    val isPlus: StateFlow<Boolean> = _isPlus.asStateFlow()

    /**
     * Pretend the signed in account has (or doesn't have) Tabs Lite Pro, for tests, which don't
     * start Firebase
     */
    @VisibleForTesting
    fun setPlusForTesting(isPlus: Boolean) {
        _isPlus.value = isPlus
    }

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
     * The Pro subscription's Play listing, including its localized price. Null until it loads, or
     * if Play Billing isn't available.
     */
    val plusProduct: StateFlow<ProductDetails?> get() = billing.plusProduct

    /**
     * The completed Pro purchase on this device's Play account, if any. It's linked to the signed in
     * account automatically.
     */
    val purchase: StateFlow<Purchase?> get() = billing.purchase

    /**
     * Whether the last Play purchase of Pro failed (not cancelled), so the user can be pointed to
     * buying it on the website instead
     */
    val purchaseFailed: StateFlow<Boolean> get() = billing.purchaseFailed

    /**
     * Start watching the signed in user and their entitlement, and link any unlinked Play purchase
     * once someone is signed in. Safe to call more than once.
     */
    fun start() {
        if (initialized) return
        initialized = true

        billing.start()

        auth.addAuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            if (user?.uid != _currentUser.value?.uid) {
                watchEntitlement(user)
            }
            _currentUser.value = user
            _signedInUid.value = user?.uid
        }

        // tag Sentry reports with whether someone is signed in and has Pro (never who they are)
        scope.launch {
            combine(signedInUid, isPlus) { uid, plus -> (uid != null) to plus }
                .distinctUntilChanged()
                .collect { (signedIn, plus) ->
                    ErrorReports.capture {
                        Sentry.configureScope { scope ->
                            scope.setTag("signed_in", signedIn.toString())
                            scope.setTag("pro", plus.toString())
                        }
                    }
                }
        }

        // link this device's purchase to the account whenever both exist and the account doesn't
        // have Pro yet. This covers buying before signing in, signing in later, and app restarts.
        scope.launch {
            combine(currentUser, billing.purchase, isPlus, entitlementLoaded) { user, purchase, plus, loaded ->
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

        // Firestore caches this document, so Pro keeps working offline
        entitlementListener = Firebase.firestore.collection("entitlements").document(user.uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Couldn't load the Pro entitlement", error)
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
                UsageMetrics.signInFinished("google", UsageMetrics.Outcome.SUCCESS)
                null
            } else {
                ErrorReports.problem(TAG, "Unexpected credential type ${credential.type}", "account.sign_in.google.credential_type")
                UsageMetrics.signInFinished("google", UsageMetrics.Outcome.ERROR)
                "Unexpected credential type"
            }
        } catch (_: GetCredentialCancellationException) {
            UsageMetrics.signInFinished("google", UsageMetrics.Outcome.CANCELLED)
            null
        } catch (_: NoCredentialException) {
            UsageMetrics.signInFinished("google", UsageMetrics.Outcome.UNAVAILABLE)
            "No Google account found on this device. Add one in system settings, or sign in with an email link."
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Google sign-in failed", ex, "account.sign_in.google")
            UsageMetrics.signInFinished("google", if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
            ex.localizedMessage ?: ex.toString()
        }
    }

    /**
     * Email a passwordless sign-in link
     *
     * @return null on success, otherwise an error message
     */
    suspend fun sendEmailSignInLink(email: String): String? {
        val settings = ActionCodeSettings.newBuilder()
            .setUrl(EMAIL_LINK_CONTINUE_URL)
            .setHandleCodeInApp(true)
            .setAndroidPackageName(context.packageName, true, null)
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
     * The outcome of opening an email sign-in link
     */
    sealed class EmailLinkResult {
        data object SignedIn : EmailLinkResult()

        /**
         * The link was requested on another device, so this one doesn't know which address it was
         * sent to. The link is kept in [pendingEmailLink] until the user enters their address.
         */
        data object NeedsEmail : EmailLinkResult()
        data class Failed(val message: String) : EmailLinkResult()
    }

    private val _pendingEmailLink = MutableStateFlow<String?>(null)

    /**
     * An email sign-in link that opened the app on a device that didn't request it, waiting for the
     * user to confirm their email address ([completeEmailSignInWithAddress]). Null when there's none.
     */
    val pendingEmailLink: StateFlow<String?> = _pendingEmailLink.asStateFlow()

    /**
     * Finish signing in with an email link that opened the app. If the link was requested on this
     * device, the address it was sent to is remembered and sign-in finishes right away; otherwise
     * the link waits in [pendingEmailLink] for the user to enter their address.
     */
    suspend fun completeEmailSignIn(link: String): EmailLinkResult {
        val email = dataAccess.getPreferenceValue(Preference.PENDING_SIGN_IN_EMAIL)
        if (email.isNullOrBlank()) {
            // the account screen only asks for an address while signed out
            if (auth.currentUser != null) {
                return EmailLinkResult.Failed("you're already signed in")
            }
            _pendingEmailLink.value = link
            return EmailLinkResult.NeedsEmail
        }
        return when (val error = signInWithEmailLink(email, link)) {
            null -> EmailLinkResult.SignedIn
            else -> EmailLinkResult.Failed(error)
        }
    }

    /**
     * Finish signing in with [pendingEmailLink] using the address the user entered. Firebase checks
     * the address matches the one the link was sent to.
     *
     * @return null on success, otherwise an error message
     */
    suspend fun completeEmailSignInWithAddress(email: String): String? {
        val link = _pendingEmailLink.value ?: return "This sign-in link has already been used"
        return signInWithEmailLink(email.trim(), link)
    }

    private suspend fun signInWithEmailLink(email: String, link: String): String? {
        return try {
            auth.signInWithEmailLink(email, link).await()
            dataAccess.upsert(Preference(Preference.PENDING_SIGN_IN_EMAIL, ""))
            _pendingEmailLink.value = null
            UsageMetrics.signInFinished("email_link", UsageMetrics.Outcome.SUCCESS)
            null
        } catch (ex: Exception) {
            // usually an expired or already used link
            Log.w(TAG, "Email link sign-in failed", ex)
            UsageMetrics.signInFinished("email_link", if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
            ex.localizedMessage ?: ex.toString()
        }
    }

    /**
     * Ask the backend to verify this device's Play purchase and grant Pro to the signed in account
     */
    private suspend fun linkPlayPurchase(purchaseToken: String) {
        _linkState.value = LinkState.Linking
        try {
            Firebase.functions.getHttpsCallable("linkPlayPurchase")
                .call(mapOf("purchaseToken" to purchaseToken, "productId" to PLUS_PRODUCT_ID))
                .await()
            _linkState.value = LinkState.Linked
        } catch (ex: FirebaseFunctionsException) {
            _linkState.value = if (ex.code == FirebaseFunctionsException.Code.ALREADY_EXISTS) {
                Log.w(TAG, "Couldn't link the Play purchase: ${ex.code}", ex)
                LinkState.BelongsToAnotherAccount
            } else {
                ErrorReports.unexpected(TAG, "Couldn't link the Play purchase: ${ex.code}", ex, "pro.link_purchase", ErrorReports.tags("code" to ex.code))
                attemptedPurchaseTokens.remove(purchaseToken)
                LinkState.Failed(ex.localizedMessage)
            }
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't link the Play purchase", ex, "pro.link_purchase")
            attemptedPurchaseTokens.remove(purchaseToken)
            _linkState.value = LinkState.Failed(ex.localizedMessage)
        }
    }

    /**
     * Start the Play purchase flow for Pro, tied to the signed in account
     *
     * @return false if it couldn't start (nobody is signed in, or Play Billing isn't available)
     */
    fun launchPurchase(activity: Activity): Boolean {
        val accountId = obfuscatedAccountId() ?: return false
        return billing.launchPurchase(activity, accountId)
    }

    /**
     * A one-way hash of the signed in account's ID to attach to Play purchases, or null if nobody is
     * signed in. Matches what the backend computes, so it can check who bought a subscription.
     */
    private fun obfuscatedAccountId(): String? {
        val uid = currentUser.value?.uid ?: return null
        return MessageDigest.getInstance("SHA-256").digest(uid.toByteArray())
            .joinToString("") { byte -> "%02x".format(byte) }
    }

    /**
     * Retry linking this device's purchase after a failure
     */
    fun retryLink() {
        val purchase = billing.purchase.value ?: return
        if (currentUser.value == null) return
        scope.launch {
            attemptedPurchaseTokens.add(purchase.purchaseToken)
            linkPlayPurchase(purchase.purchaseToken)
        }
    }

    /**
     * Sign out of the account on this device. Local favorites and playlists are kept.
     */
    suspend fun signOut() {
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
    suspend fun deleteAccount(): String? {
        return try {
            Firebase.functions.getHttpsCallable("deleteAccount").call().await()
            signOut()
            null
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't delete the account", ex)
            ex.localizedMessage ?: ex.toString()
        }
    }

    companion object {
        /**
         * The Play Console product ID of the yearly Tabs Lite Pro subscription
         */
        const val PLUS_PRODUCT_ID = "tabslite_plus_yearly"

        /**
         * Where an email sign-in link continues to when it's opened somewhere the app doesn't handle it,
         * such as a computer. That page (docs/sign-in.md) shows a QR code to finish on a phone, or an
         * Open in Tabs Lite button on Android; the app handles tabslite.com links, so either way the
         * link ends up here. Must be an authorized domain in Firebase Auth (tabslite.com is).
         *
         * The link itself is on the project's default Firebase Hosting domain,
         * tabslite.firebaseapp.com/__/auth/links, which the manifest's intent filter opens in the app.
         * Dynamic Links was shut down, so that's where email links live now. ActionCodeSettings'
         * linkDomain must not be set to that default domain; it's only for custom Hosting domains, and
         * Firebase rejects the default one there.
         */
        private const val EMAIL_LINK_CONTINUE_URL = "https://tabslite.com/sign-in/"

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
    }
}
