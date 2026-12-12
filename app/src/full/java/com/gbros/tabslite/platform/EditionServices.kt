package com.gbros.tabslite.platform

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.navigation.NavController
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.utilities.BackendConnection
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.SentryFeedback
import com.gbros.tabslite.utilities.SentryScreens
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import io.sentry.Sentry
import io.sentry.SentryLogLevel
import io.sentry.android.core.SentryAndroid
import kotlinx.coroutines.CoroutineScope

/**
 * What the full (Google Play) edition is built with: Firestore and the backend's functions,
 * Firebase accounts, Google sign-in, Play Billing and Sentry. The foss flavor has a file of the same
 * name with the same API, so the code in `main` builds with either.
 */
object EditionServices {
    val edition = Edition.FULL

    val backend: TabsBackend get() = BackendConnection

    fun auth(context: Context): AccountAuth = FirebaseAccountAuth(context)

    fun googleSignIn(context: Context): GoogleSignIn = CredentialManagerGoogleSignIn(context)

    fun entitlements(): EntitlementSource = FirestoreEntitlementSource()

    fun accountFunctions(): AccountFunctions = FirebaseAccountFunctions()

    fun purchases(context: Context, scope: CoroutineScope): ProPurchases = PlayBillingPurchases(context.applicationContext, scope)

    fun remotePlaylists(): RemotePlaylistStore = FirestoreRemotePlaylistStore()

    /**
     * Feedback goes to Sentry's User Feedback
     */
    fun feedback(context: Context): FeedbackSender = SentryFeedback

    /**
     * Keep the backend's cache in memory instead of on the device's storage, which is full. Called
     * before anything uses Firestore.
     */
    fun keepCacheInMemory() = BackendConnection.keepCacheInMemory()

    /**
     * Start Sentry, and send error reports, metrics and StrictMode violations to it
     */
    fun initDiagnostics(app: Application) {
        initSentry(app)
        ErrorReports.reporter = SentryErrorReporter
        UsageMetrics.sink = SentryMetricsSink(app)
        // after Sentry has started, which reads its settings and cache from the disk
        StrictModeWatcher.start(app, debuggable = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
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

    /**
     * Starts Sentry (its automatic start is off in the manifest, which still supplies the DSN and
     * environment) with the filters that keep issues about bugs and keep personal data out.
     */
    private fun initSentry(app: Application) {
        SentryAndroid.init(app) { options ->
            // enough to see slow screens and startup; errors and metrics aren't sampled. Debug
            // builds keep every trace, so performance work on a phone shows up right away.
            val debuggable = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            options.tracesSampleRate = if (debuggable) 1.0 else 0.2
            options.isEnableTimeToFullDisplayTracing = true

            // warnings and errors logged with android.util.Log, as searchable Sentry logs
            options.logs.isEnabled = true
            options.logs.setBeforeSend { log ->
                log.takeIf { it.level.severityNumber >= SentryLogLevel.WARN.severityNumber }
                    ?.apply { body = ErrorReports.scrub(body) }
            }

            // offline and cancelled work isn't a bug (crashes are always kept)
            options.setBeforeSend { event, _ ->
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

            // the account screen shows the user's email address, and the sharing dialogs and the
            // feedback form show other people's names and email addresses
            options.setBeforeScreenshotCaptureCallback { event, _, _ -> !SentryScreens.isPrivate(event.getTag(SentryScreens.TAG)) }
            options.setBeforeViewHierarchyCaptureCallback { event, _, _ -> !SentryScreens.isPrivate(event.getTag(SentryScreens.TAG)) }
        }
    }
}
