package com.gbros.tabslite.platform

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.MetricsSink
import com.gbros.tabslite.utilities.UsageMetrics
import io.sentry.Sentry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which devices send usage metrics */
@RunWith(RobolectricTestRunner::class)
class SentryDiagnosticsTest {
    /** The app Sentry is started for */
    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** Turns Sentry off again for the other tests */
    @After
    fun stopSentry() {
        Sentry.close()
        ErrorReports.reporter = ErrorReporter.None
        UsageMetrics.sink = MetricsSink.None
    }

    @Test
    fun aPersonsDeviceSendsUsageMetrics() {
        SentryDiagnostics.start(app)

        assertTrue(UsageMetrics.sink is SentryMetricsSink)
    }

    @Test
    fun aTestLabRobotSendsNone() {
        Settings.System.putString(app.contentResolver, "firebase.test.lab", "true")

        SentryDiagnostics.start(app)

        assertEquals(MetricsSink.None, UsageMetrics.sink)
    }
}
