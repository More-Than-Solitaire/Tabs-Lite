package com.gbros.tabslite.platform

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.navigation.NavController
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.ChordFollowRecordingStore
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.NoStoreReview
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.StoreReview
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.cast.SavedTvs
import com.gbros.tabslite.data.cast.WebRtcCastReceiverTransport
import com.gbros.tabslite.data.firebase.BridgedRemotePlaylistStore
import com.gbros.tabslite.data.firebase.BridgedTabsBackend
import com.gbros.tabslite.data.firebase.FirestoreCastAnswerSignaling
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.RemoteSettings
import com.gbros.tabslite.utilities.SentryFeedback
import com.gbros.tabslite.utilities.TabsBackend
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * What the full edition for Fire TV (Amazon Appstore) is built with: Firestore and the backend's functions, Firebase
 * accounts and Sentry, without what needs Google Play. The other flavors' files of the same name have the same API.
 */
object EditionServices {
    /** This build's edition */
    val edition = Edition.FULL

    /** Runs the Firestore queries and writes the shared code builds, with the Firebase SDK */
    private val firestore = FirebaseFirestoreBridge()
    /** Calls the backend's functions for the shared code, with the Firebase SDK */
    private val functions = FirebaseFunctionsBridge()

    /** The [TabsBackend], on Firestore, the backend's functions and tabslite.com's search API */
    val backend: TabsBackend by lazy { BridgedTabsBackend(firestore, functions, signedInUid = { Firebase.auth.currentUser?.uid }) }

    /** Accounts on Firebase Auth */
    fun auth(context: Context): AccountAuth = FirebaseAccountAuth(context)

    /** None: a TV signs in with a code approved on a phone */
    fun googleSignIn(context: Context): GoogleSignIn = NoGoogleSignIn

    /** The account's Pro status, from Firestore */
    fun entitlements(): EntitlementSource = FirestoreEntitlementSource()

    /** The backend's account functions (linking purchases, deleting the account, TV sign-in) */
    fun accountFunctions(): AccountFunctions = FirebaseAccountFunctions()

    /** None: Pro is bought elsewhere, and being cast to doesn't need it */
    fun purchases(context: Context, scope: CoroutineScope): ProPurchases = NoProPurchases

    /** Synced and shared playlists, in Firestore */
    fun remotePlaylists(): RemotePlaylistStore = BridgedRemotePlaylistStore(firestore)

    /** Firebase Remote Config, such as how many chord following sessions are recorded */
    fun remoteSettings(): RemoteSettings = FirebaseRemoteSettings()

    /** Cloud Storage for Firebase's default bucket */
    fun recordingStore(): ChordFollowRecordingStore = FirebaseStorageRecordingStore()

    /** None: the review sheet is Google Play's */
    fun storeReview(context: Context): StoreReview = NoStoreReview

    /** None: this app is the TV */
    fun castTransport(context: Context, savedTvs: SavedTvs): CastTransport = NoCastTransport

    /** The link to the phone that launched the app over DIAL, which ends when the app leaves the screen */
    fun castReceiverTransport(context: Context): CastReceiverTransport {
        val firebase = CastSignalingFirebase(context)
        val transport = WebRtcCastReceiverTransport(
            FirestoreCastAnswerSignaling(FirebaseFirestoreBridge(firebase::firestore), firebase::signIn),
            WebRtcPeerChannelFactory(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) = transport.close()
        })
        return transport
    }

    /** Nothing: a TV is cast to */
    @Composable
    fun CastButton(modifier: Modifier = Modifier) = Unit

    /**
     * Feedback goes to Sentry's User Feedback
     */
    fun feedback(): FeedbackSender = SentryFeedback

    /**
     * Keep the backend's cache in memory instead of on the device's storage, which is full. Called
     * before anything uses Firestore.
     */
    fun keepCacheInMemory() = firestore.keepCacheInMemory()

    /**
     * Start Sentry, and send error reports, metrics and StrictMode violations to it
     */
    fun initDiagnostics(app: Application) = SentryDiagnostics.start(app)

    /**
     * Tell Sentry the screen that's starting is fully shown, ending its time to full display
     */
    fun reportFullyDisplayed() = SentryDiagnostics.reportFullyDisplayed()

    /**
     * Report [navController]'s screen changes until the returned function is called
     */
    fun trackScreens(navController: NavController): () -> Unit = SentryDiagnostics.trackScreens(navController)

    /** What the phone that launched the app over DIAL sent with it, or null if [intent] isn't from Fire TV's DIAL service */
    fun castLaunchPayload(intent: Intent): String? = intent.getStringExtra("com.amazon.extra.DIAL_PARAM")
}
