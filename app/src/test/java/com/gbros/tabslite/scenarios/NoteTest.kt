package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.tab.NoteState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Writing, saving and loading the signed-in user's own note on a tab. */
@RunWith(RobolectricTestRunner::class)
class NoteTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun signedOutUsersCantWriteNotes() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")

        val tabScreen = newTabScreen(wonderwall.tabId)
        assertEquals(false, tabScreen.state.shown().canEditNote)

        tabScreen.saveNote("Capo 2")
        assertNull(tabScreen.state.shown().myNote)
    }

    @Test
    fun aFreeUserCanWriteANote() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signIn("free-user")

        val tabScreen = newTabScreen(wonderwall.tabId)
        assertEquals(true, tabScreen.state.shown().canEditNote)
        assertNull(tabScreen.state.shown().myNote)

        tabScreen.saveNote("  Capo 2 when playing with Sam \n")

        assertEquals("Capo 2 when playing with Sam", tabScreen.state.shown().myNote)
    }

    @Test
    fun theNoteIsShownWhenTheTabIsOpenedAgainButNotToSomeoneElse() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signIn("free-user")
        newTabScreen(wonderwall.tabId).also { it.state.shown() }.saveNote("Capo 2")
        settle()

        assertEquals("Capo 2", newTabScreen(wonderwall.tabId).state.shown().myNote)

        signIn("someone-else")
        assertNull(newTabScreen(wonderwall.tabId).state.shown().myNote)
    }

    @Test
    fun eachVersionHasItsOwnNote() = app.scenario {
        val chords = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1)
        val otherVersion = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2)
        signIn("free-user")
        newTabScreen(chords.tabId).also { it.state.shown() }.saveNote("Capo 2")
        settle()

        assertNull(newTabScreen(otherVersion.tabId).state.shown().myNote)
        assertEquals("Capo 2", newTabScreen(chords.tabId).state.shown().myNote)
    }

    @Test
    fun clearingANoteDeletesIt() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.state.shown()
        tabScreen.saveNote("Capo 2")
        settle()

        tabScreen.saveNote("   ")

        assertNull(tabScreen.state.shown().myNote)
        assertNull(newTabScreen(wonderwall.tabId).state.shown().myNote)
    }

    @Test
    fun aLongNoteIsCutToWhatTheServerAccepts() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)

        tabScreen.saveNote("x".repeat(2500))
        settle()

        assertEquals(2000, newTabScreen(wonderwall.tabId).state.shown().myNote?.length)
    }

    @Test
    fun aRejectedNoteIsUndoneAndReported() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.saveNote("Capo 2")
        settle()

        backend.failure = FakeTabsBackend.Failure.Unexpected
        tabScreen.saveNote("Capo 3")

        assertEquals("Capo 2", tabScreen.state.shown().myNote)
        assertEquals(Message.NoteFailed, tabScreen.state.shown().userMessage?.message)
    }

    @Test
    fun aNoteThatDidntLoadIsntReplacedByANewOne() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.saveNoteElsewhere("free-user", wonderwall.tabId, "Capo 2")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.state.shown()

        // the tab is open, but the note can't be loaded
        backend.failure = FakeTabsBackend.Failure.Offline
        signIn("free-user")
        val failed = tabScreen.state.shown()
        assertEquals(NoteState.Failed, failed.noteState)
        assertNull(failed.myNote)

        // nothing offers writing one now, and a save that gets through anyway is ignored
        backend.failure = null
        tabScreen.saveNote("Something else")
        settle()
        assertEquals("Capo 2", backend.noteOf("free-user", wonderwall.tabId))

        tabScreen.retryNote()
        val loaded = tabScreen.state.shown()
        assertEquals(NoteState.Loaded, loaded.noteState)
        assertEquals("Capo 2", loaded.myNote)
    }

    @Test
    fun aNoteThatDidntLoadIsTriedAgainByItself() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.saveNoteElsewhere("free-user", wonderwall.tabId, "Capo 2")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.state.shown()
        backend.failure = FakeTabsBackend.Failure.Offline
        accountServer.signInAs("free-user")

        // the server is often only out of reach for a moment after the app opens, which isn't worth an error
        settleFor(2_000)
        assertEquals(NoteState.Loading, tabScreen.state.value.noteState)
        settleFor(2_000)
        assertEquals(NoteState.Failed, tabScreen.state.value.noteState)

        backend.failure = null
        val loaded = tabScreen.state.shown()
        assertEquals(NoteState.Loaded, loaded.noteState)
        assertEquals("Capo 2", loaded.myNote)
    }

    @Test
    fun aNoteLoadsOnceTheConnectionIsBack() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.saveNoteElsewhere("free-user", wonderwall.tabId, "Capo 2")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.state.shown()
        disconnect()
        signIn("free-user")
        // every timed try has failed by now
        assertEquals(NoteState.Failed, tabScreen.state.shown().noteState)

        reconnect()
        assertEquals("Capo 2", tabScreen.state.shown().myNote)
    }

    @Test
    fun aBlankNoteSavedWhileTheNoteLoadsDoesntHideIt() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.saveNoteElsewhere("free-user", wonderwall.tabId, "Capo 2")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.state.shown()

        // the note takes a long time to arrive
        backend.failure = FakeTabsBackend.Failure.Timeout
        signIn("free-user")
        assertEquals(NoteState.Loading, tabScreen.state.shown().noteState)

        tabScreen.saveNote("   ")

        // still loading, not "no note", and the note is still there
        assertEquals(NoteState.Loading, tabScreen.state.shown().noteState)
        backend.failure = null
        assertEquals("Capo 2", backend.noteOf("free-user", wonderwall.tabId))
    }
}
