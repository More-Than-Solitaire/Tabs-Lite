package com.gbros.tabslite

import android.app.Application
import android.content.pm.ApplicationInfo
import com.gbros.tabslite.platform.SentryErrorReporter
import com.gbros.tabslite.platform.SentryMetricsSink
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.SentryScreens
import com.gbros.tabslite.utilities.UsageMetrics
import io.sentry.SentryLogLevel
import io.sentry.android.core.SentryAndroid

class TabsLiteApplication: Application() {
    /**
     * The app's long-lived objects and background work
     */
    val container by lazy { AndroidAppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        initSentry()
        ErrorReports.reporter = SentryErrorReporter
        UsageMetrics.sink = SentryMetricsSink(this)
    }

    /**
     * Starts Sentry (its automatic start is off in the manifest, which still supplies the DSN and
     * environment) with the filters that keep issues about bugs and keep personal data out.
     */
    private fun initSentry() {
        SentryAndroid.init(this) { options ->
            // enough to see slow screens and startup; errors and metrics aren't sampled. Debug
            // builds keep every trace, so performance work on a phone shows up right away.
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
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

            // the account screen shows the user's email address
            options.setBeforeScreenshotCaptureCallback { event, _, _ -> !SentryScreens.isPrivate(event.getTag(SentryScreens.TAG)) }
            options.setBeforeViewHierarchyCaptureCallback { event, _, _ -> !SentryScreens.isPrivate(event.getTag(SentryScreens.TAG)) }
        }
    }
}
