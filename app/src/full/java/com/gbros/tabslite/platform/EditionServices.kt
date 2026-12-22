package com.gbros.tabslite.platform

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.navigation.NavController
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.cast.AppleTvs
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.CompositeCastTransport
import com.gbros.tabslite.data.cast.DialSessions
import com.gbros.tabslite.data.cast.DialTvs
import com.gbros.tabslite.data.cast.LanCastTransport
import com.gbros.tabslite.data.cast.RokuTvs
import com.gbros.tabslite.data.cast.SavedTvs
import com.gbros.tabslite.data.cast.WebRtcCastTransport
import com.gbros.tabslite.data.firebase.FirestoreCastSignaling
import com.gbros.tabslite.ui.cast.CastPickerButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.gbros.tabslite.data.cast.NoCastReceiverTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.utilities.isTelevision
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.firebase.BridgedRemotePlaylistStore
import com.gbros.tabslite.data.firebase.BridgedTabsBackend
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.StoreReview
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.SentryFeedback
import com.gbros.tabslite.utilities.TabsBackend
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.gbros.tabslite.utilities.RemoteSettings
import com.gbros.tabslite.data.ChordFollowRecordingStore
import kotlinx.coroutines.CoroutineScope

/**
 * What the full edition is built with: Firestore and the backend's functions, Firebase accounts, Google sign-in,
 * Play Billing and Sentry. The foss flavor's file of the same name has the same API, so `main` builds with either.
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

    /** Google sign-in through Credential Manager */
    fun googleSignIn(context: Context): GoogleSignIn = CredentialManagerGoogleSignIn(context)

    /** The account's Pro status, from Firestore */
    fun entitlements(): EntitlementSource = FirestoreEntitlementSource()

    /** The backend's account functions (linking purchases, deleting the account, TV sign-in) */
    fun accountFunctions(): AccountFunctions = FirebaseAccountFunctions()

    /** Pro purchases through Play Billing, whose work runs in [scope] */
    fun purchases(context: Context, scope: CoroutineScope): ProPurchases = PlayBillingPurchases(context, scope)

    /** Synced and shared playlists, in Firestore */
    fun remotePlaylists(): RemotePlaylistStore = BridgedRemotePlaylistStore(firestore)

    /** Firebase Remote Config, such as how many chord following sessions are recorded */
    fun remoteSettings(): RemoteSettings = FirebaseRemoteSettings()

    /** Cloud Storage for Firebase's default bucket */
    fun recordingStore(): ChordFollowRecordingStore = FirebaseStorageRecordingStore()

    /** Google Play's in-app review sheet */
    fun storeReview(context: Context): StoreReview = PlayStoreReview(context)

    /**
     * The phone's link to a TV: Google Cast to the Tabs Lite TV app, or WebRTC to the app on a Fire TV or
     * to a TV browser showing tabslite.com/tv/cast, or a plain connection to the app on a Roku or an
     * Apple TV, where [savedTvs] keeps the ones cast to. A TV has none: it's the other end.
     */
    fun castTransport(context: Context, savedTvs: SavedTvs): CastTransport {
        if (context.isTelevision()) return NoCastTransport
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val signaling = FirestoreCastSignaling(firestore, signedInUid = { Firebase.auth.currentUser?.uid })
        val tvs = DialTvs(DialDiscovery(context), ::dialHttpClient, scope)
        val dial = DialSessions(tvs, signaling)
        val connector = SocketLineConnector(context)
        return CompositeCastTransport(
            listOf(
                GoogleCastTransport(context),
                WebRtcCastTransport(signaling, WebRtcPeerChannelFactory(context), scope, dial = dial),
                LanCastTransport(RokuTvs(tvs, scope), connector, scope),
                LanCastTransport(AppleTvs(NsdBonjourSearch(context), savedTvs, scope), connector, scope),
            ),
            scope,
        )
    }

    /**
     * The TV app's link to a phone remote. A phone has none.
     */
    fun castReceiverTransport(context: Context): CastReceiverTransport =
        if (context.isTelevision()) GoogleCastReceiverTransport(context) else NoCastReceiverTransport

    /**
     * The Cast button, whose picker lists the TVs, connects to a TV browser's code, and stops casting
     */
    @Composable
    fun CastButton(modifier: Modifier = Modifier) = CastPickerButton(modifier)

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

    /** None: Google Cast launches the TV app without saying anything */
    fun castLaunchPayload(intent: Intent): String? = null
}
