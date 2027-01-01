package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.songsIn
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.playlistOf
import com.gbros.tabslite.ui.common.Message
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Creating, searching, reordering, renaming and deleting playlists. */
@RunWith(RobolectricTestRunner::class)
class PlaylistsTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun searchingPlaylistsShowsOnlyTheMatchingOnes() = app.scenario {
        val home = newHome()
        home.createPlaylist("Friday Gig", "Setlist for the bar")
        home.createPlaylist("Practice")
        home.createPlaylist("Campfire songs")

        home.searchPlaylists("gig")
        assertEquals(listOf("Friday Gig"), home.state.shown().playlists.map { it.title })
        assertEquals(3, home.state.shown().playlistCount)

        // every word has to match, in the title or the description
        home.searchPlaylists("bar FRIDAY")
        assertEquals(listOf("Friday Gig"), home.state.shown().playlists.map { it.title })

        home.searchPlaylists("gig practice")
        assertEquals(emptyList<String>(), home.state.shown().playlists.map { it.title })

        home.searchPlaylists("  ")
        assertEquals(setOf("Friday Gig", "Practice", "Campfire songs"), home.state.shown().playlists.map { it.title }.toSet())
    }

    @Test
    fun songsStayInTheOrderTheyWereAdded()= app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall")

        assertEquals(listOf("Creep", "Hallelujah", "Wonderwall"), songsIn(gig))
    }

    @Test
    fun draggingASongMovesIt() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall")

        newPlaylistScreen(gig).apply {
            state.shown()
            drag(fromIndex = 0, toIndex = 2)
        }
        settle()
        assertEquals(listOf("Hallelujah", "Wonderwall", "Creep"), songsIn(gig))

        newPlaylistScreen(gig).apply {
            state.shown()
            drag(fromIndex = 2, toIndex = 1)
        }
        settle()
        assertEquals(listOf("Hallelujah", "Creep", "Wonderwall"), songsIn(gig))
    }

    @Test
    fun droppingASongWhereItStartedKeepsThePlaylistIntact() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall")

        newPlaylistScreen(gig).apply {
            val (creep, hallelujah, wonderwall) = state.shown().songs.map { it.entry.entryId }
            // dragged away and back again
            drop(hallelujah, creep, after = true)
            drop(hallelujah, wonderwall, after = false)
            drag(fromIndex = 1, toIndex = 1)
        }
        settle()
        assertEquals(listOf("Creep", "Hallelujah", "Wonderwall"), songsIn(gig))

        // songs added afterwards still go at the end
        val yesterday = backend.addTab(songName = "Yesterday", artistName = "The Beatles")
        newTabScreen(yesterday.tabId).addToPlaylist(newHome().state.shown().playlists.single())
        settle()
        assertEquals(listOf("Creep", "Hallelujah", "Wonderwall", "Yesterday"), songsIn(gig))
    }

    @Test
    fun songsDroppedOneAfterAnotherEndUpWhereTheyWereDropped() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall", "Yesterday")

        newPlaylistScreen(gig).apply {
            val (creep, hallelujah, wonderwall, yesterday) = state.shown().songs.map { it.entry.entryId }
            // the second and third drops come before the screen shows the first
            drop(creep, wonderwall)
            drop(yesterday, hallelujah, after = false)
            drop(hallelujah, creep)
        }
        settle()

        assertEquals(listOf("Yesterday", "Wonderwall", "Creep", "Hallelujah"), songsIn(gig))
    }

    @Test
    fun removingASongKeepsTheRestInOrder() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Hallelujah", "Wonderwall")

        newPlaylistScreen(gig).apply {
            state.shown()
            remove(1)
        }
        settle()

        assertEquals(listOf("Creep", "Wonderwall"), songsIn(gig))
        // and songs added afterwards go at the end
        val yesterday = backend.addTab(songName = "Yesterday", artistName = "The Beatles")
        newTabScreen(yesterday.tabId).addToPlaylist(newHome().state.shown().playlists.single())
        settle()
        assertEquals(listOf("Creep", "Wonderwall", "Yesterday"), songsIn(gig))
    }

    @Test
    fun renamingAPlaylistShowsTheNewTitleEverywhere() = app.scenario {
        val gig = playlistOf("Gig", "Creep")

        newPlaylistScreen(gig).titleChanged("Friday gig")
        settle()

        assertEquals("Friday gig", newPlaylistScreen(gig).state.shown().title)
        assertEquals(listOf("Friday gig"), newHome().state.shown().playlists.map { it.title })
    }

    @Test
    fun aDeletedPlaylistIsGone() = app.scenario {
        val gig = playlistOf("Gig", "Creep")
        playlistOf("Practice", "Hallelujah")

        newPlaylistScreen(gig).playlistDeleted()
        settle()

        assertEquals(listOf("Practice"), newHome().state.shown().playlists.map { it.title })
    }

    @Test
    fun aPlaylistIsDeletedFromTheListOfPlaylists() = app.scenario {
        val home = newHome()
        home.createPlaylist("Campfire")
        home.createPlaylist("Wedding")
        settle()

        home.deletePlaylist(home.state.shown().playlists.first { it.title == "Campfire" })
        settle()

        assertEquals(listOf("Wedding"), home.state.shown().playlists.map { it.title })
    }

    @Test
    fun aSongSwipedOutComesBackToItsPlaceWithUndo() = app.scenario {
        val gig = playlistOf("Gig", "Creep", "Wonderwall", "Hallelujah")
        val screen = newPlaylistScreen(gig)
        screen.state.shown()

        screen.swipeAway(1)
        settle()
        assertEquals(listOf("Creep", "Hallelujah"), songsIn(gig))
        assertEquals(Message.SongsRemovedFromPlaylist to listOf("Gig"), screen.state.shown().userMessage?.let { it.message to it.formatArgs })

        // iOS says a message was shown before its button can be tapped
        screen.onUserMessageShown()
        screen.tapUndo()
        settle()
        assertEquals(listOf("Creep", "Wonderwall", "Hallelujah"), songsIn(gig))
    }
}
