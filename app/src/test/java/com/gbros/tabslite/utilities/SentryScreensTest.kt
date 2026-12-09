package com.gbros.tabslite.utilities

import io.sentry.JsonObjectWriter
import io.sentry.NoOpLogger
import io.sentry.NoOpScopes
import io.sentry.SentryTracer
import io.sentry.TransactionContext
import io.sentry.protocol.SentryTransaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter

class SentryScreensTest {
    @Test
    fun routeNamesLeaveOutArguments() {
        assertEquals("HomeRoute", SentryScreens.routeName("com.gbros.tabslite.ui.home.HomeRoute"))
        assertEquals("TabRoute", SentryScreens.routeName("com.gbros.tabslite.ui.tab.TabRoute/{tabId}?transpose={transpose}"))
        assertEquals("SearchRoute", SentryScreens.routeName("com.gbros.tabslite.ui.search.SearchRoute?query={query}"))
        assertNull(SentryScreens.routeName(null))
        assertNull(SentryScreens.routeName(""))
    }

    @Test
    fun navigationTransactionsLeaveOutArguments() {
        // the way SentryNavigationListener sets them: on the transaction, before it's sent
        val navigation = transaction("navigation", mapOf("query" to "my search"))
        assertFalse(json(SentryScreens.scrubNavigation(navigation)).contains("my search"))

        val other = transaction("ui.load", "kept")
        assertTrue(json(SentryScreens.scrubNavigation(other)).contains("kept"))
    }

    private fun transaction(op: String, arguments: Any): SentryTransaction {
        val tracer = SentryTracer(TransactionContext("com.gbros.tabslite.ui.search.SearchRoute/{query}", op), NoOpScopes.getInstance())
        tracer.setData("arguments", arguments)
        return SentryTransaction(tracer)
    }

    private fun json(transaction: SentryTransaction): String {
        val writer = StringWriter()
        transaction.serialize(JsonObjectWriter(writer, 100), NoOpLogger.getInstance())
        return writer.toString()
    }

    @Test
    fun theAccountScreenIsPrivate() {
        assertTrue(SentryScreens.isPrivate("AccountRoute"))
        assertFalse(SentryScreens.isPrivate("TabRoute"))
        assertFalse(SentryScreens.isPrivate(null))
    }
}
