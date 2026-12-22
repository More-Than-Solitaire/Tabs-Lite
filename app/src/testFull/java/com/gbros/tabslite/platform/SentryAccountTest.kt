package com.gbros.tabslite.platform

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.MetricsSink
import com.gbros.tabslite.utilities.SentryFeedback
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.utilities.UserFeedback
import io.sentry.ITransportFactory
import io.sentry.Sentry
import io.sentry.SentryEnvelope
import io.sentry.TransactionOptions
import io.sentry.Hint
import io.sentry.transport.ITransport
import io.sentry.transport.RateLimiter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

/** What Sentry, set up as in the app, sends the account's ID with: errors and logs, and nothing else */
@RunWith(RobolectricTestRunner::class)
class SentryAccountTest {
    /** Each item sent, as its type (`event`, `transaction`, ...) and its JSON */
    private val sent = CopyOnWriteArrayList<Pair<String, String>>()

    /** Starts Sentry as the app does, but collecting what it would send */
    @Before
    fun startSentry() {
        SentryDiagnostics.start(ApplicationProvider.getApplicationContext<Application>())
        val options = Sentry.getCurrentScopes().options
        options.setTransportFactory(ITransportFactory { _, _ -> CollectingTransport(sent) })
        Sentry.init(options)
    }

    /** Stops Sentry and what reports to it, which are global */
    @After
    fun stopSentry() {
        Sentry.close()
        ErrorReports.reporter = ErrorReporter.None
        UsageMetrics.sink = MetricsSink.None
    }

    /** Sends one of everything the app sends */
    private fun sendEverything() {
        ErrorReports.problem("Test", "Something odd", "test.problem")
        Sentry.logger().warn("A warning")
        UsageMetrics.sink.count("test.count", emptyMap())
        Sentry.startTransaction("Test", "test", TransactionOptions().apply { isBindToScope = false }).finish()
        SentryFeedback.send(UserFeedback("Hello", email = null, tags = emptyMap()), screenshot = null)
        Sentry.flush(5_000)
    }

    /** The JSON of what was sent of [type] */
    private fun sentOf(type: String): String {
        val items = sent.filter { it.first == type }.map { it.second }
        assertTrue("no $type among ${sent.map { it.first }}", items.isNotEmpty())
        return items.joinToString("\n")
    }

    @Test
    fun onlyErrorsAndLogsSayWhichAccount() {
        ErrorReports.setAccount(ACCOUNT)
        sendEverything()

        assertTrue(ACCOUNT in sentOf("event"))
        assertTrue(ACCOUNT in sentOf("log"))
        for (type in listOf("trace_metric", "transaction", "feedback")) assertFalse(type, ACCOUNT in sentOf(type))
        assertEquals(setOf("event", "log"), sent.filter { ACCOUNT in it.second }.map { it.first }.toSet())
    }

    @Test
    fun nothingSaysWhichAccountAfterSigningOut() {
        ErrorReports.setAccount(ACCOUNT)
        ErrorReports.setAccount(null)
        sendEverything()

        assertTrue(sent.none { ACCOUNT in it.second })
    }

    /** Adds what it's asked to send to [sent] */
    private class CollectingTransport(private val sent: MutableList<Pair<String, String>>) : ITransport {
        override fun send(envelope: SentryEnvelope, hint: Hint) {
            envelope.items.forEach { item -> sent += item.header.type.itemType to item.data.decodeToString() }
        }

        override fun flush(timeoutMillis: Long) = Unit

        override fun getRateLimiter(): RateLimiter? = null

        override fun close(isRestarting: Boolean) = Unit

        override fun close() = Unit
    }

    private companion object {
        /** The account's ID */
        const val ACCOUNT = "aB3dE5fG7hI9jK1lM3nO5pQ7rS9t"
    }
}
