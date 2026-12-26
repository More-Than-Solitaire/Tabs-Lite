package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Listening to the account's Pro entitlement can fail (Firestore then stops listening): the app
 * listens again rather than keeping a stale Pro status until the next sign-in or restart
 */
@RunWith(RobolectricTestRunner::class)
class ProStatusListenTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun proShowsOnceAFailedListenIsRetried() = app.scenario {
        accountServer.entitlementListenFails = true
        accountServer.grantPro("player")
        accountServer.signInAs("player")
        settleFor(1_000)
        assertFalse(account.isPlus.value)

        accountServer.entitlementListenFails = false

        assertTrue(newAccountScreen().state.shown().isPlus)
    }

    @Test
    fun proShowsOnReturningToTheAppAfterTheRetriesRunOut() = app.scenario {
        accountServer.entitlementListenFails = true
        signInWithPro("player")
        assertFalse(newAccountScreen().state.shown().isPlus)
        val listens = accountServer.entitlementListens

        accountServer.entitlementListenFails = false
        settle()
        assertEquals("it stops retrying by itself", listens, accountServer.entitlementListens)

        comeToForeground()

        assertTrue(newAccountScreen().state.shown().isPlus)
    }

    @Test
    fun aRefusedListenStopsRetryingThoughTheCacheAnswers() = app.scenario {
        accountServer.entitlementListenFails = true
        accountServer.entitlementCached = true
        accountServer.signInAs("player")
        settleFor(30 * 60_000)

        assertEquals("the first and 5 retries", 6, accountServer.entitlementListens)
    }

    @Test
    fun aWorkingListenIsntRestartedOnReturningToTheApp() = app.scenario {
        signInWithPro("player")
        val listens = accountServer.entitlementListens

        comeToForeground()

        assertEquals(listens, accountServer.entitlementListens)
        assertTrue(newAccountScreen().state.shown().isPlus)
    }

    @Test
    fun proGrantedWhileTheAppIsOpenShowsOnTheScreensAlreadyOpen() = app.scenario {
        accountServer.signInAs("player")
        val home = newHome()
        val accountScreen = newAccountScreen()
        assertFalse(home.state.shown().isPlus)
        assertFalse(accountScreen.state.shown().isPlus)
        val listens = accountServer.entitlementListens

        accountServer.sponsorAccount("player", "a1", System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000)
        settle()

        assertTrue(home.state.shown().isPlus)
        assertTrue(accountScreen.state.shown().isPlus)
        assertEquals("the same listen brings it", listens, accountServer.entitlementListens)
    }
}
