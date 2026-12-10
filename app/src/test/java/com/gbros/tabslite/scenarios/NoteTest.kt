package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NoteTest {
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
        newTabScreen(wonderwall.tabId).saveNote("Capo 2")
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
        newTabScreen(chords.tabId).saveNote("Capo 2")
        settle()

        assertNull(newTabScreen(otherVersion.tabId).state.shown().myNote)
        assertEquals("Capo 2", newTabScreen(chords.tabId).state.shown().myNote)
    }

    @Test
    fun clearingANoteDeletesIt() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signIn("free-user")
        val tabScreen = newTabScreen(wonderwall.tabId)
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
}
