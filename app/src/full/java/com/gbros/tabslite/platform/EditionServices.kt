package com.gbros.tabslite.platform

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.navigation.NavController
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.CompositeCastTransport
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
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.SentryFeedback
import com.gbros.tabslite.utilities.SentryScreens
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import io.sentry.Sentry
import io.sentry.SentryLogLevel
import io.sentry.android.core.SentryAndroid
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
     * The phone's link to a TV: Google Cast to the Tabs Lite TV app, or WebRTC to a TV browser showing tabslite.com/tv/cast.
     * A TV has none: it's the other end.
     */
    fun castTransport(context: Context): CastTransport {
        if (context.isTelevision()) return NoCastTransport
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val signaling = FirestoreCastSignaling(firestore, signedInUid = { Firebase.auth.currentUser?.uid })
        return CompositeCastTransport(
            listOf(GoogleCastTransport(context), WebRtcCastTransport(signaling, WebRtcPeerChannelFactory(context), scope)),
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
    fun initDiagnostics(app: Application) {
        val debuggable = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        initSentry(app, debuggable)
        ErrorReports.reporter = SentryErrorReporter
        UsageMetrics.sink = SentryMetricsSink(app)
        // after Sentry has started, which reads its settings and cache from the disk
        StrictModeWatcher.start(app, debuggable)
    }

    /**
     * Tell Sentry the screen that's starting is fully shown, ending its time to full display
     */
    fun reportFullyDisplayed() = Sentry.reportFullyDisplayed()

    /**
     * Report [navController]'s screen changes until the returned function is called
     */
    fun trackScreens(navController: NavController): () -> Unit {
        val listener = SentryScreens.track(navController)
        return { navController.removeOnDestinationChangedListener(listener) }
    }

    /** The tag on every report from a Firebase Test Lab device (Play's pre-launch reports) */
    private const val TEST_LAB_TAG = "test_lab"

    /** Whether the app is running on a Firebase Test Lab device, which sets this system setting */
    private fun isTestLab(context: Context): Boolean =
        android.provider.Settings.System.getString(context.contentResolver, "firebase.test.lab") == "true"

    /**
     * Starts Sentry (its automatic start is off in the manifest, which still supplies the DSN and
     * environment) with the filters that keep issues about bugs and keep personal data out.
     */
    private fun initSentry(app: Application, debuggable: Boolean) {
        SentryAndroid.init(app) { options ->
            // enough to see slow screens and startup; errors and metrics aren't sampled. Debug
            // builds keep every trace, so performance work on a phone shows up right away.
            options.tracesSampleRate = if (debuggable) 1.0 else 0.2
            options.isEnableTimeToFullDisplayTracing = true

            // Play's pre-launch reports run on Test Lab's robots, whose reports aren't from people using the app
            if (isTestLab(app)) options.setTag(TEST_LAB_TAG, "true")

            // warnings and errors logged with android.util.Log, as searchable Sentry logs
            options.logs.isEnabled = true
            options.logs.setBeforeSend { log ->
                log.takeIf { it.level.severityNumber >= SentryLogLevel.WARN.severityNumber }
                    ?.apply { body = ErrorReports.scrub(body) }
            }

            options.setBeforeSend { event, _ ->
                // native crashes reach this too, when they're sent on the next start
                if (InjectedCode.isInjected(event)) return@setBeforeSend null
                // offline and cancelled work isn't a bug (crashes are always kept)
                val error = event.throwable
                if (!event.isCrashed && error != null && ErrorReports.isExpected(error)) return@setBeforeSend null
                // network errors can quote the search URL they failed on
                event.exceptions?.forEach { exception -> exception.value = exception.value?.let(ErrorReports::scrub) }
                event.message?.let { message -> message.formatted = message.formatted?.let(ErrorReports::scrub) }
                event
            }
            options.setBeforeBreadcrumb { breadcrumb, _ ->
                breadcrumb.apply { message = message?.let(ErrorReports::scrub) }
            }

            // the account screen shows the user's email address, the sharing dialogs other people's names
            // and email addresses, and the feedback form has an email field
            options.setBeforeScreenshotCaptureCallback { event, _, _ -> !SentryScreens.isPrivate(event.getTag(SentryScreens.TAG)) }
            options.setBeforeViewHierarchyCaptureCallback { event, _, _ -> !SentryScreens.isPrivate(event.getTag(SentryScreens.TAG)) }
        }
    }
}
