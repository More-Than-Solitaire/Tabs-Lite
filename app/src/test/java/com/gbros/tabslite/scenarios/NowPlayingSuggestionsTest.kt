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
 * The search bar suggesting the song another app is playing, a Tabs Lite Pro feature
 */
@RunWith(RobolectricTestRunner::class)
class NowPlayingSuggestionsTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun theSongThatsPlayingIsntSuggestedUnlessTurnedOn() = app.scenario {
        signInWithPro("pro-user")
        grantNotificationAccess()
        musicApp.play("Wonderwall", "Oasis")

        assertEquals(emptyList<String>(), newHome().searchBar.suggestions.shown().nowPlaying)
    }

    @Test
    fun turningItOnSuggestsTheSongThatsPlaying() = app.scenario {
        signInWithPro("pro-user")
        musicApp.play("Wonderwall", "Oasis")
        newAdvancedSettings().setSuggestNowPlaying(true)
        grantNotificationAccess()

        val searchBar = newHome().searchBar
        assertEquals(listOf("Wonderwall Oasis", "Wonderwall", "Oasis"), searchBar.suggestions.shown().nowPlaying)
    }

    @Test
    fun itCantBeTurnedOnWithoutPro() = app.scenario {
        signIn("free-user")
        grantNotificationAccess()
        musicApp.play("Wonderwall", "Oasis")

        val settings = newAdvancedSettings()
        settings.setSuggestNowPlaying(true)

        assertFalse(settings.state.shown().suggestNowPlaying)
        assertEquals(emptyList<String>(), newHome().searchBar.suggestions.shown().nowPlaying)
    }

    @Test
    fun losingProStopsTheSuggestions() = app.scenario {
        signInWithPro("pro-user")
        musicApp.play("Wonderwall", "Oasis")
        val settings = newAdvancedSettings()
        settings.setSuggestNowPlaying(true)
        grantNotificationAccess()
        val searchBar = newHome().searchBar
        assertEquals(3, searchBar.suggestions.shown().nowPlaying.size)

        losePro()
        assertEquals(emptyList<String>(), searchBar.suggestions.shown().nowPlaying)
        assertFalse(settings.state.shown().suggestNowPlaying)
    }

    @Test
    fun nothingIsSuggestedWithoutNotificationAccess() = app.scenario {
        signInWithPro("pro-user")
        musicApp.play("Wonderwall", "Oasis")
        val settings = newAdvancedSettings()
        settings.setSuggestNowPlaying(true)

        assertTrue(settings.state.shown().suggestNowPlaying)
        assertFalse(settings.state.shown().nowPlayingAccess)
        assertEquals(emptyList<String>(), newHome().searchBar.suggestions.shown().nowPlaying)

        grantNotificationAccess()
        assertTrue(settings.state.shown().nowPlayingAccess)

        revokeNotificationAccess()
        assertEquals(emptyList<String>(), newHome().searchBar.suggestions.shown().nowPlaying)
    }

    @Test
    fun typingNarrowsTheSuggestions() = app.scenario {
        signInWithPro("pro-user")
        musicApp.play("Wonderwall", "Oasis")
        newAdvancedSettings().setSuggestNowPlaying(true)
        grantNotificationAccess()

        val searchBar = newSearch("Creep").searchBar
        searchBar.type("oas")
        assertEquals(listOf("Wonderwall Oasis", "Oasis"), searchBar.suggestions.shown().nowPlaying)

        searchBar.type("radiohead")
        assertEquals(emptyList<String>(), searchBar.suggestions.shown().nowPlaying)
    }

    @Test
    fun theSuggestionsFollowTheMusic() = app.scenario {
        signInWithPro("pro-user")
        newAdvancedSettings().setSuggestNowPlaying(true)
        grantNotificationAccess()
        val searchBar = newHome().searchBar

        musicApp.play("Wonderwall", "Oasis")
        assertEquals("Wonderwall Oasis", searchBar.suggestions.shown().nowPlaying.first())

        musicApp.play("Creep", "Radiohead")
        assertEquals("Creep Radiohead", searchBar.suggestions.shown().nowPlaying.first())

        musicApp.stop()
        assertEquals(emptyList<String>(), searchBar.suggestions.shown().nowPlaying)
    }

    @Test
    fun turningItOffStopsTheSuggestions() = app.scenario {
        signInWithPro("pro-user")
        musicApp.play("Wonderwall", "Oasis")
        val settings = newAdvancedSettings()
        settings.setSuggestNowPlaying(true)
        grantNotificationAccess()
        val searchBar = newHome().searchBar
        assertEquals(3, searchBar.suggestions.shown().nowPlaying.size)

        settings.setSuggestNowPlaying(false)
        assertEquals(emptyList<String>(), searchBar.suggestions.shown().nowPlaying)
    }
}
