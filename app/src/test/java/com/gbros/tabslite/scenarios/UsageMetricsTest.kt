package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The anonymous usage metrics the app records (which the full edition on Android sends to Sentry). */
@RunWith(RobolectricTestRunner::class)
class UsageMetricsTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun openingATabRecordsWhereItWasOpenedFromAndWhetherItWasSaved() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")

        newTabScreen(wonderwall.tabId, from = TabSource.SEARCH).state.shown()

        val first = metrics.named("tab.opened").single()
        assertEquals("search", first.attributes["source"])
        assertEquals("success", first.attributes["outcome"])
        assertEquals(false, first.attributes["cached"])
        assertEquals(false, first.attributes["in_library"])

        // found again in search once it's saved in Favorites
        newTabScreen(wonderwall.tabId).onFavoriteButtonClick()
        settle()
        newTabScreen(wonderwall.tabId, from = TabSource.SEARCH).state.shown()

        val again = metrics.named("tab.opened").last()
        assertEquals("search", again.attributes["source"])
        assertEquals(true, again.attributes["cached"])
        assertEquals(true, again.attributes["in_favorites"])
        assertEquals(false, again.attributes["in_playlist"])
        assertEquals(true, again.attributes["in_library"])
    }

    @Test
    fun aTabOpenedFromFavoritesIsRecordedAsFromFavorites() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newTabScreen(wonderwall.tabId).onFavoriteButtonClick()
        settle()
        val entryId = newHome().state.shown().favorites.songs.single().entry.entryId
        metrics.clear()

        newPlaylistEntryScreen(entryId).state.shown()

        assertEquals("favorites", metrics.named("tab.opened").single().attributes["source"])
    }

    @Test
    fun ratingsAreRecordedWithWhetherTheyChangedAnEarlierRating() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 3, rating = 4.0)
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId, from = TabSource.POPULAR)
        tabScreen.state.shown()

        tabScreen.onRate(4)
        settle()
        tabScreen.onRate(5)
        settle()

        val ratings = metrics.named("tab.rating.stars")
        assertEquals(listOf(4.0, 5.0), ratings.map { it.value })
        assertEquals(listOf("new", "changed"), ratings.map { it.attributes["change"] })
        assertEquals("1-9", ratings.first().attributes["tab_votes"])
        assertEquals("popular", ratings.first().attributes["source"])
        assertTrue(ratings.all { it.attributes["outcome"] == "success" })

        close(tabScreen)
        val session = metrics.named("tab.session.seconds").single()
        assertEquals(true, session.attributes["can_rate"])
        assertEquals(true, session.attributes["rated"])
        assertEquals("popular", session.attributes["source"])
    }

    @Test
    fun usageIsReportedOnceADayWithTheLibraryOnceAMonth() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val yesterday = backend.addTab(songName = "Yesterday", artistName = "The Beatles")
        newHome().createPlaylist("Gig", description = "Friday at the pub")
        newHome().createPlaylist("Practice")
        settle()
        val gig = newHome().state.shown().playlists.single { it.title == "Gig" }
        newTabScreen(wonderwall.tabId).addToPlaylist(gig)
        newTabScreen(yesterday.tabId).addToPlaylist(gig)
        newTabScreen(wonderwall.tabId).onFavoriteButtonClick()
        settle()
        metrics.clear()

        reportUsage()

        assertEquals(listOf("day", "month"), metrics.named("app.active").map { it.attributes["period"] })
        assertEquals(false, metrics.named("app.active").first().attributes["signed_in"])
        assertEquals("Chords", metrics.named("app.active").first().attributes["setting.search_tab_types"])
        assertEquals(2.0, metrics.named("library.playlists").single().value, 0.0)
        assertEquals(1.0, metrics.named("library.playlists_with_description").single().value, 0.0)
        assertEquals(2.0, metrics.named("library.playlist_tabs").single().value, 0.0)
        assertEquals(1.0, metrics.named("library.favorites").single().value, 0.0)
        val playlists = metrics.named("library.playlist.tabs").map { Triple(it.attributes["kind"], it.attributes["has_description"], it.value) }
        assertEquals(
            setOf(Triple("favorites", false, 1.0), Triple("playlist", true, 2.0), Triple("playlist", false, 0.0)),
            playlists.toSet(),
        )

        // not again the same day
        metrics.clear()
        reportUsage()
        assertEquals(emptyList<Any?>(), metrics.named("app.active"))

        // the next day, but not the library
        passHours(24)
        reportUsage()
        assertEquals(listOf("day"), metrics.named("app.active").map { it.attributes["period"] })
        assertEquals(emptyList<Any?>(), metrics.named("library.playlists"))

        // and a new month
        metrics.clear()
        passHours(24 * 31)
        reportUsage()
        assertEquals(listOf("day", "month"), metrics.named("app.active").map { it.attributes["period"] })
        assertEquals(1, metrics.named("library.playlists").size)
    }

    @Test
    fun usageIsReportedWithThePlatformAndTheAccountsPro() = app.scenario {
        signInWithPro("subscriber")

        reportUsage()

        val active = metrics.named("app.active").first().attributes
        assertEquals("android", active["app_platform"])
        assertEquals(true, active["signed_in"])
        assertEquals(true, active["pro"])
    }

    @Test
    fun usageWaitsForProThatLoadsSlowly() = app.scenario {
        accountServer.entitlementDelayMs = 20_000
        accountServer.grantPro("subscriber")
        accountServer.signInAs("subscriber")
        settleFor(1_000)

        reportUsage()

        assertEquals(listOf(true, true), metrics.named("app.active").map { it.attributes["pro"] })
    }

    @Test
    fun usageIsStillReportedWhenProNeverLoads() = app.scenario {
        accountServer.entitlementDelayMs = 24 * 60 * 60 * 1000
        accountServer.signInAs("offline-user")
        settleFor(1_000)

        reportUsage()

        val active = metrics.named("app.active").first().attributes
        assertEquals(true, active["signed_in"])
        assertEquals(false, active["pro"])
    }

    @Test
    fun aSearchIsRecordedOncePerResultsScreen() = app.scenario {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")

        newSearch("wonderwall").state.shown()

        assertEquals("title", metrics.named("search.performed").single().attributes["kind"])
    }

    /** The `period:month` samples of [name], which each first use has besides the `day` one */
    private fun TestApp.monthly(name: String) = metrics.named(name).map { it.attributes }.filter { it["period"] == "month" }.map { it - "period" }

    @Test
    fun aLockedFeatureIsFollowedThroughToThePurchase() = app.scenario {
        signIn("free-user")
        repeat(2) { newSignInPromptViewModel().onProNeeded(ProFeature.ChordTuning) }
        settle()
        val screen = newAccountScreen()
        screen.state.shown()
        playStore.userCancels = true
        screen.subscribe()
        settle()
        playStore.userCancels = false
        screen.subscribe(ProPlan.Monthly)
        settle()

        assertEquals(listOf("prompt", "page", "checkout").map { mapOf("step" to it, "feature" to "chord_tuning") }, monthly("pro.offer"))
        assertEquals(6, metrics.named("pro.offer").size)
        assertEquals(
            listOf(
                mapOf("outcome" to "cancelled", "plan" to "yearly", "feature" to "chord_tuning"),
                mapOf("outcome" to "success", "plan" to "monthly", "feature" to "chord_tuning"),
            ),
            metrics.named("pro.purchase").map { it.attributes },
        )
    }

    @Test
    fun aPurchaseLongAfterALockedFeatureIsntLedByIt() = app.scenario {
        signIn("free-user")
        newSignInPromptViewModel().onProNeeded(ProFeature.Immersive)
        settle()
        passHours(24 * 8)

        newAccountScreen().subscribe()
        settle()

        assertEquals("none", metrics.named("pro.purchase").single().attributes["feature"])
    }

    @Test
    fun aPurchasePaidLaterIsCountedOnceItCompletes() = app.scenario {
        signIn("free-user")
        newSignInPromptViewModel().onProNeeded(ProFeature.Simplify)
        settle()
        playStore.paysInAShop = true
        newAccountScreen().subscribe()
        settle()
        assertEquals(listOf("pending"), metrics.named("pro.purchase").map { it.attributes["outcome"] })

        playStore.proPaymentArrives()
        settle()

        assertEquals(listOf("pending", "success"), metrics.named("pro.purchase").map { it.attributes["outcome"] })
        assertEquals("simplify", metrics.named("pro.purchase").last().attributes["feature"])
    }

    @Test
    fun proFeaturesAreCountedOnceADayAndOnceAMonthForPeopleWithPro() = app.scenario {
        signIn("free-user")
        newAdvancedSettings().setAutoscrollButtonOpacity(0.9f)
        settle()
        assertEquals(emptyList<Any?>(), metrics.named("pro.feature.used"))

        accountServer.grantPro("subscriber", expiresAtMs = nowMs + 300L * 24 * 60 * 60 * 1000, source = "google_play")
        signIn("subscriber")
        repeat(2) { newAdvancedSettings().setAutoscrollButtonOpacity(0.9f) }
        settle()
        assertEquals(listOf(mapOf("feature" to "button_opacity", "pro_source" to "bought")), monthly("pro.feature.used"))
        assertEquals(2, metrics.named("pro.feature.used").size)

        // still in effect the next day, without being chosen again
        metrics.clear()
        passHours(24)
        reportUsage()
        assertEquals(listOf("button_opacity" to "day"), metrics.named("pro.feature.used").map { it.attributes["feature"] to it.attributes["period"] })
        assertEquals("bought", metrics.named("app.active").first().attributes["pro_source"])
    }

    @Test
    fun sponsoredProIsToldFromBoughtPro() = app.scenario {
        accountServer.sponsorPro("s1", nowMs + 200L * 24 * 60 * 60 * 1000)
        signIn("player")
        newAdvancedSettings().setPageTurnerMode(PageTurnerMode.PageDown)
        settle()

        assertEquals(listOf(mapOf("feature" to "page_turner", "pro_source" to "sponsored")), monthly("pro.feature.used"))
    }
}
