package com.gbros.tabslite.scenarios

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.search.SongVersionDestination
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.testing.listedVersions
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.tab.VersionMarks
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A song's versions, on the song versions screen and in a tab's version picker. */
@RunWith(RobolectricTestRunner::class)
class SongVersionsTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Draws the song versions screen, to check its search field. */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aSongShowsEveryVersionMostVotedFirst() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1, votes = 10)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, votes = 50)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 3, votes = 20)
        backend.addTab(songName = "Wonderwall", artistName = "Ryan Adams", version = 1, votes = 99)

        val state = newSongVersions(first.songId).state.shown()

        assertEquals("Wonderwall", state.songName)
        assertEquals(listOf(2, 3, 1), state.versions.map { it.version })
    }

    @Test
    fun theSearchBarShowsTheSongName() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")

        assertEquals("Creep", newSongVersions(tab.songId).searchBar.query)
    }

    @Test
    fun theSearchFieldShowsTheSongNameOnceItsKnown() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        // offline, so the screen is drawn before the song's name is known
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSongVersions(tab.songId)
        compose.setContent {
            AppTheme {
                SongVersionDestination(
                    viewModel = screen.viewModel,
                    tabPane = null,
                    onNavigateToTabByTabId = {},
                    onNavigateToTabByPlaylistEntryId = {},
                    onNavigateToSearch = {},
                    onNavigateBack = {},
                )
            }
        }
        settle()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assert(hasText("Creep").not())

        // the song's name becomes known once one of its tabs is opened
        backend.failure = null
        newTabScreen(tab.tabId).state.shown()
        settle()
        compose.waitForIdle()

        compose.onNode(hasSetTextAction()).assertTextContains("Creep")
    }

    @Test
    fun theSongNameDoesntFillASearchBarTheUserCleared() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSongVersions(tab.songId)
        screen.searchBar.type("h")
        screen.searchBar.type("")

        backend.failure = null
        newTabScreen(tab.tabId).state.shown()

        assertEquals("", screen.searchBar.query)
        assertEquals(0, screen.state.shown().searchQueryRevision)
    }

    @Test
    fun theSongNameDoesntReplaceWhatTheUserTyped() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        // offline, so the song's versions (and its name) aren't known yet
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSongVersions(tab.songId)
        screen.searchBar.type("hallelujah")

        // the song's name becomes known once one of its tabs is opened
        backend.failure = null
        newTabScreen(tab.tabId).state.shown()

        assertEquals("hallelujah", screen.searchBar.query)
        assertEquals(0, screen.state.shown().searchQueryRevision)
    }

    @Test
    fun aTabOpenedWithoutSearchingListsItsSongsOtherVersions() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Bass Tabs", version = 1)

        // opened straight from a link, so no search has stored the other versions
        val state = newTabScreen(first.tabId).state.shown()

        assertEquals(listOf(NewTabKind.Chords to 2, NewTabKind.BassTabs to 1), state.versionGroups.map { it.kind to it.versions.size })
    }

    @Test
    fun theVersionMenuGroupsAllChordsTogetherAndEachTabInstrumentByItself() = app.scenario {
        fun add(type: String, instrument: String = "", version: Int = 1) =
            backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = type, instrument = instrument, version = version)
        add("Chords")
        add("Ukulele Chords")
        add("Tabs")
        add("Tabs", "banjo")
        add("Drum Tabs")
        val bass = add("Bass Tabs")
        add("Tabs", "bass", version = 2)

        assertEquals(
            // the open tab's kind first, and none the song doesn't have
            listOf(NewTabKind.BassTabs to 2, NewTabKind.Chords to 2, NewTabKind.GuitarTabs to 1, NewTabKind.BanjoTabs to 1, NewTabKind.DrumTabs to 1),
            newTabScreen(bass.tabId).state.shown().versionGroups.map { it.kind to it.versions.size },
        )
    }

    @Test
    fun openingTheVersionMenuFindsKindsTheSearchDidntStore() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2)
        newTabScreen(first.tabId).state.shown()  // stores both
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Bass Tabs")
        restart()

        // another version of its kind is stored, so opening it doesn't fetch them all again
        val screen = newTabScreen(first.tabId)
        assertEquals(listOf(NewTabKind.Chords), screen.state.shown().versionGroups.map { it.kind })

        screen.onVersionsOpened()
        assertEquals(listOf(NewTabKind.Chords, NewTabKind.BassTabs), screen.state.shown().versionGroups.map { it.kind })
    }

    @Test
    fun aTabsVersionsAreListedMostVotedFirst() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1, votes = 10)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, votes = 5)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 3, votes = 20)

        assertEquals(listOf(3, 1, 2), newTabScreen(first.tabId).state.shown().listedVersions().map { it.version })
    }

    @Test
    fun refreshingATabAddsVersionsCreatedSinceItWasOpened() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2)
        val tabScreen = newTabScreen(first.tabId)
        assertEquals(2, tabScreen.state.shown().listedVersions().size)

        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 3)
        tabScreen.onReload()

        assertEquals(listOf(1, 2, 3), tabScreen.state.shown().listedVersions().map { it.version }.sorted())
    }

    @Test
    fun reloadingATabSaysHowItWent() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tabScreen = newTabScreen(tab.tabId)
        val content = tabScreen.state.shown().content
        assertEquals(null, tabScreen.state.shown().userMessage)

        tabScreen.onReload()
        assertEquals(Message.TabReloaded, tabScreen.state.shown().userMessage?.message)
        assertEquals(false, tabScreen.state.shown().isReloading)

        // offline the tab stays, with a message rather than nothing happening
        disconnect()
        tabScreen.onReload()
        assertEquals(Message.TabLoadNoInternet, tabScreen.state.shown().userMessage?.message)
        assertEquals(true, tabScreen.state.shown().userMessage?.isError)
        assertEquals(content, tabScreen.state.shown().content)
    }

    @Test
    fun aPendingTabOpensFromItsLinkButIsntListedWithItsSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val pending = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, status = "pending", author = "bob")

        // opened from its link, so it's stored, and its own version picker lists it
        val pendingState = newTabScreen(pending.tabId).state.shown()
        assertEquals(LoadingState.Success, pendingState.loadingState)
        assertEquals(listOf(1, 2), pendingState.listedVersions().map { it.version }.sorted())

        // but other versions' pickers and the song's version list don't
        assertEquals(listOf(approved.tabId), newTabScreen(approved.tabId).state.shown().listedVersions().map { it.tabId })
        assertEquals(listOf(approved.tabId), newSongVersions(approved.songId).state.shown().versions.map { it.tabId })
    }

    @Test
    fun aPendingTabWithNoAuthorIsListedWithItsSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        // as version 4.2.0, which had no accounts, submitted and stored the user's own tabs
        val submitted = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, status = "pending", author = "0")

        // opening it still finds the song's other versions
        assertEquals(listOf(1, 2), newTabScreen(submitted.tabId).state.shown().listedVersions().map { it.version }.sorted())
        assertEquals(listOf(1, 2), newSongVersions(approved.songId).state.shown().versions.map { it.version }.sorted())
    }

    @Test
    fun aPendingTabSavedInAPlaylistIsListedWithItsSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val pending = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, status = "pending")
        newTabScreen(pending.tabId).onFavoriteButtonClick()

        assertEquals(listOf(1, 2), newTabScreen(approved.tabId).state.shown().listedVersions().map { it.version }.sorted())
        assertEquals(listOf(1, 2), newSongVersions(approved.songId).state.shown().versions.map { it.version }.sorted())
    }

    @Test
    fun theUsersOwnPendingTabIsListedWithItsSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val pending = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, status = "pending", author = "alice")
        newTabScreen(pending.tabId).state.shown()  // stores it

        assertEquals(listOf(approved.tabId), newSongVersions(approved.songId).state.shown().versions.map { it.tabId })

        signIn("alice")
        assertEquals(listOf(1, 2), newTabScreen(approved.tabId).state.shown().listedVersions().map { it.version }.sorted())
        assertEquals(listOf(1, 2), newSongVersions(approved.songId).state.shown().versions.map { it.version }.sorted())
    }

    @Test
    fun onlyTheUsersOwnPrivateTabsAreListedWithTheirSong() = app.scenario {
        val approved = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val own = backend.addPrivateTab(songName = "Wonderwall", artistName = "Oasis", author = "alice")
        val sharedWithAlice = backend.addPrivateTab(songName = "Wonderwall", artistName = "Oasis", author = "bob", readers = listOf("alice"))
        signIn("alice")
        newTabScreen(own.tabId).state.shown()  // stores them
        newTabScreen(sharedWithAlice.tabId).state.shown()

        assertEquals(setOf(approved.tabId, own.tabId), newSongVersions(approved.songId).state.shown().versions.map { it.tabId }.toSet())
        assertEquals(setOf(approved.tabId, own.tabId), newTabScreen(approved.tabId).state.shown().listedVersions().map { it.tabId }.toSet())
    }

    @Test
    fun theVersionMenuMarksTheUsersOwnAndSavedVersions() = app.scenario {
        val shown = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val favorite = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2)
        val inPlaylist = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 3)
        val own = backend.addPrivateTab(songName = "Wonderwall", artistName = "Oasis", author = "alice")
        signIn("alice")
        newTabScreen(own.tabId).state.shown()  // stores it
        newTabScreen(favorite.tabId).also { it.state.shown() }.onFavoriteButtonClick()
        newHome().createPlaylist("Gig")
        newTabScreen(inPlaylist.tabId).also { it.state.shown() }.addToPlaylist(newHome().state.shown().playlists.single())
        settle()

        assertEquals(
            mapOf(
                favorite.tabId to VersionMarks(isFavorite = true),
                inPlaylist.tabId to VersionMarks(inPlaylist = true),
                own.tabId to VersionMarks(isOwn = true),
            ),
            newTabScreen(shown.tabId).state.shown().versionMarks,
        )
    }

    @Test
    fun aDownloadedTabStillOpensWhenItsVersionsCantBeFetched() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        newTabScreen(tab.tabId).state.shown()  // downloads the tab

        backend.failure = FakeTabsBackend.Failure.Offline
        val state = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Success, state.loadingState)
        assertEquals(listOf(tab.tabId), state.listedVersions().map { it.tabId })
    }

    @Test
    fun versionsThatCantBeFetchedSaySoAndCanBeTriedAgain() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSongVersions(tab.songId)

        assertEquals(LoadingState.Error(Message.SearchNoInternet), screen.state.shown().loadingState)
        assertEquals(emptyList<String>(), screen.state.shown().versions.map { it.tabId })

        backend.failure = null
        screen.retry()

        assertEquals(LoadingState.Success, screen.state.shown().loadingState)
        assertEquals(listOf(tab.tabId), screen.state.shown().versions.map { it.tabId })
    }

    @Test
    fun offlineItSaysSoAndCanTryAgain() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSongVersions(tab.songId)
        compose.setContent {
            AppTheme {
                SongVersionDestination(
                    viewModel = screen.viewModel,
                    tabPane = null,
                    onNavigateToTabByTabId = {},
                    onNavigateToTabByPlaylistEntryId = {},
                    onNavigateToSearch = {},
                    onNavigateBack = {},
                )
            }
        }
        settle()
        compose.waitForIdle()
        compose.onNodeWithText("You're not connected to the internet.").assertIsDisplayed()

        backend.failure = null
        compose.onNodeWithText("Try again").performClick()
        settle()
        compose.waitForIdle()
        compose.onNodeWithText("Version 1").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertDoesNotExist()
    }
}
