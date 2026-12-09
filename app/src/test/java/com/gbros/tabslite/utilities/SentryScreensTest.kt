package com.gbros.tabslite.utilities

import io.sentry.NoOpScopes
import io.sentry.SentryTracer
import io.sentry.TransactionContext
import io.sentry.protocol.SentryTransaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
        val navigation = transaction("navigation").apply { contexts.trace!!.setData("arguments", mapOf("query" to "my search")) }
        assertNull(SentryScreens.scrubNavigation(navigation).contexts.trace!!.data["arguments"])

        val other = transaction("ui.load").apply { contexts.trace!!.setData("arguments", "kept") }
        assertEquals("kept", SentryScreens.scrubNavigation(other).contexts.trace!!.data["arguments"])
    }

    private fun transaction(op: String) = SentryTransaction(
        SentryTracer(TransactionContext("com.gbros.tabslite.ui.search.SearchRoute/{query}", op), NoOpScopes.getInstance())
    )

    @Test
    fun theAccountScreenIsPrivate() {
        assertTrue(SentryScreens.isPrivate("AccountRoute"))
        assertFalse(SentryScreens.isPrivate("TabRoute"))
        assertFalse(SentryScreens.isPrivate(null))
    }
}
