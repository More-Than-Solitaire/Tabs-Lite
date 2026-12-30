package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.tab.NoteState
import com.gbros.tabslite.ui.tab.SignInReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Notes written without an account: kept on the device, and added to the account the user signs in to. */
@RunWith(RobolectricTestRunner::class)
class DeviceNoteTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun aNoteWrittenSignedOutIsSavedAndOffersToSignIn() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tabScreen = newTabScreen(wonderwall.tabId)
        assertEquals(NoteState.Loaded, tabScreen.state.shown().noteState)

        tabScreen.onSaveNote("  Capo 2 ")

        assertEquals("Capo 2", tabScreen.state.shown().myNote)
        assertEquals(SignInReason.SyncNote, tabScreen.state.shown().signInFor)

        // closed without choosing anything, it's still there after a restart, and the next one asks again
        tabScreen.signInPromptClosed()
        restart()
        val reopened = newTabScreen(wonderwall.tabId)
        assertEquals("Capo 2", reopened.state.shown().myNote)
        reopened.onSaveNote("Capo 3")
        assertEquals(SignInReason.SyncNote, reopened.state.shown().signInFor)
    }

    @Test
    fun savingOnlyOnThisDeviceStopsAsking() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onSaveNote("Capo 2")
        assertEquals(SignInReason.SyncNote, tabScreen.state.shown().signInFor)
        tabScreen.saveNotesOnDevice()
        assertNull(tabScreen.state.shown().signInFor)

        tabScreen.onSaveNote("Capo 3")
        assertNull(tabScreen.state.shown().signInFor)
        assertEquals("Capo 3", tabScreen.state.shown().myNote)

        restart()
        val other = newTabScreen(creep.tabId)
        other.onSaveNote("Slowly")
        assertNull(other.state.shown().signInFor)
        assertEquals("Slowly", other.state.shown().myNote)
    }

    @Test
    fun deletingANoteSignedOutAsksNothing() = app.scenario {
        val tabScreen = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        tabScreen.onSaveNote("Capo 2")
        settle()
        tabScreen.signInPromptClosed()

        tabScreen.onSaveNote("")

        assertNull(tabScreen.state.shown().myNote)
        assertNull(tabScreen.state.shown().signInFor)
    }

    @Test
    fun signingInFromThePopupSavesTheNoteToTheAccount() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onSaveNote("Capo 2")
        settle()

        signIn("free-user")
        tabScreen.signInPromptClosed()

        assertEquals("Capo 2", tabScreen.state.shown().myNote)
        assertNull(tabScreen.state.shown().leftoverNote)
        assertEquals("Capo 2", backend.noteOf("free-user", wonderwall.tabId))

        // it belongs to the account now, like any other note of it
        signIn(null)
        assertNull(tabScreen.state.shown().myNote)
        signIn("someone-else")
        assertNull(tabScreen.state.shown().myNote)
        assertNull(backend.noteOf("someone-else", wonderwall.tabId))
    }

    @Test
    fun everyNoteIsMovedEvenOfTabsThatArentOpen() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        newTabScreen(wonderwall.tabId).onSaveNote("Capo 2")
        newTabScreen(creep.tabId).onSaveNote("Slowly")
        settle()

        // as with an emailed link, which can open the app in a new process
        restart()
        signIn("free-user")

        assertEquals("Capo 2", backend.noteOf("free-user", wonderwall.tabId))
        assertEquals("Slowly", backend.noteOf("free-user", creep.tabId))
    }

    @Test
    fun anotherNoteInTheAccountIsKeptWithThisOne() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        backend.saveNoteElsewhere("free-user", wonderwall.tabId, "Skip the second bridge")
        backend.saveNoteElsewhere("free-user", creep.tabId, "Slowly")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onSaveNote("Capo 2")
        newTabScreen(creep.tabId).onSaveNote("Slowly")
        settle()

        signIn("free-user")

        assertEquals("Skip the second bridge\n\nCapo 2", tabScreen.state.shown().myNote)
        assertEquals("Skip the second bridge\n\nCapo 2", backend.noteOf("free-user", wonderwall.tabId))
        assertEquals("Slowly", backend.noteOf("free-user", creep.tabId))
    }

    @Test
    fun notesTooLongToCombineAreBothKept() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val long = "x".repeat(1999)
        backend.saveNoteElsewhere("free-user", wonderwall.tabId, long)
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onSaveNote("Capo 2")
        settle()
        signIn("free-user")

        assertEquals(long, tabScreen.state.shown().myNote)
        assertEquals("Capo 2", tabScreen.state.shown().leftoverNote)

        // once there's room, they're combined
        tabScreen.onSaveNote("Shorter")
        assertEquals("Shorter\n\nCapo 2", tabScreen.state.shown().myNote)
        assertNull(tabScreen.state.shown().leftoverNote)
        assertEquals("Shorter\n\nCapo 2", backend.noteOf("free-user", wonderwall.tabId))
    }

    @Test
    fun aLeftoverNoteCanBeDeleted() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val long = "x".repeat(1999)
        backend.saveNoteElsewhere("free-user", wonderwall.tabId, long)
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onSaveNote("Capo 2")
        settle()
        signIn("free-user")

        tabScreen.onDeleteLeftoverNote()

        assertNull(tabScreen.state.shown().leftoverNote)
        assertEquals(long, tabScreen.state.shown().myNote)
    }

    @Test
    fun aNoteIsAddedOnceTheConnectionIsBack() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onSaveNote("Capo 2")
        settle()
        disconnect()
        signIn("free-user")
        // not lost, though the account's can't be read
        assertEquals("Capo 2", tabScreen.state.shown().leftoverNote)

        reconnect()

        assertEquals("Capo 2", tabScreen.state.shown().myNote)
        assertNull(tabScreen.state.shown().leftoverNote)
        assertEquals("Capo 2", backend.noteOf("free-user", wonderwall.tabId))
    }

    @Test
    fun aRefusedNoteStaysOnTheDevice() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tabScreen = newTabScreen(wonderwall.tabId)
        tabScreen.onSaveNote("Capo 2")
        settle()
        backend.failure = FakeTabsBackend.Failure.Unexpected
        signIn("free-user")
        assertEquals("Capo 2", tabScreen.state.shown().leftoverNote)

        signIn(null)
        assertEquals("Capo 2", tabScreen.state.shown().myNote)
    }
}

/** Notes in the foss edition, which are only ever on the device. */
@RunWith(RobolectricTestRunner::class)
class FossDeviceNoteTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp(Edition.FOSS)

    @Test
    fun aNoteIsSavedWithoutAsking() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tabScreen = newTabScreen(tab.tabId)
        tabScreen.onSaveNote("Capo 2")
        assertNull(tabScreen.state.shown().signInFor)
        settle()
        assertEquals("Capo 2", newTabScreen(tab.tabId).state.shown().myNote)
    }
}
