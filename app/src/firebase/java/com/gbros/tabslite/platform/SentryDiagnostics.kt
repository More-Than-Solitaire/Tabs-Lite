package com.gbros.tabslite.platform

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.navigation.NavController
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.SentryScreens
import com.gbros.tabslite.utilities.UsageMetrics
import io.sentry.Sentry
import io.sentry.SentryLogLevel
import io.sentry.android.core.SentryAndroid

/** Error reports, metrics and performance through Sentry, for the flavors whose `EditionServices` start it */
object SentryDiagnostics {
    /** Starts Sentry, and sends error reports, metrics and StrictMode violations to it */
    fun start(app: Application) {
        val debuggable = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        initSentry(app, debuggable)
        ErrorReports.reporter = SentryErrorReporter
        // Play tests every release on Test Lab's robots, which would each count as an active user
        if (!isTestLab(app)) UsageMetrics.sink = SentryMetricsSink(app)
        // after Sentry has started, which reads its settings and cache from the disk
        StrictModeWatcher.start(app, debuggable)
    }

    /** Tells Sentry the screen that's starting is fully shown, ending its time to full display */
    fun reportFullyDisplayed() = Sentry.reportFullyDisplayed()

    /** Reports [navController]'s screen changes until the returned function is called */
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

            // the account goes with errors and logs only: usage statistics, timings and feedback don't say whose they are
            options.metrics.setBeforeSend { metric, _ -> SentryAccount.removeFrom(metric, options.distinctId) }
            options.setBeforeSendTransaction { transaction, _ -> SentryAccount.removeFrom(transaction, options.distinctId) }
            options.setBeforeSendFeedback { feedback, _ -> SentryAccount.removeFrom(feedback, options.distinctId) }

            options.setBeforeSend { event, _ ->
                // native crashes reach this too, when they're sent on the next start
                if (InjectedCode.isInjected(event)) return@setBeforeSend null
                // offline and cancelled work isn't a bug (crashes are always kept)
                val error = event.throwable
                if (!event.isCrashed && error != null && ErrorReports.isExpected(error)) return@setBeforeSend null
                // network errors can quote the search URL they failed on, and Firestore's the path with an account ID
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
