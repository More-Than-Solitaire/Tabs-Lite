package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.create.CreateTabMode
import com.gbros.tabslite.ui.create.FretPadKey
import com.gbros.tabslite.ui.create.SubmitProblem
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreateTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun aNewSongNeedsAKnownArtistAndAGenre() = app.scenario {
        signIn("alice")
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateSong("Live Forever")
        assertEquals("Live Forever", screen.songName)
        assertFalse(screen.state.shown().canCreate)

        screen.enterArtist("Oasis")
        assertEquals(LoadingState.Success, screen.state.shown().artistFetchState)
        assertFalse(screen.state.shown().canCreate)  // no genre yet

        screen.chooseGenre(SongGenre.Rock)
        assertTrue(screen.state.shown().canCreate)

        screen.create()
        val created = screen.state.shown()
        assertEquals(LoadingState.Success, created.songCreationState)
        assertTrue(backend.hasSong("Live Forever"))
        assertEquals("alice", backend.songCreator("Live Forever"))
    }

    @Test
    fun anUnknownArtistCanBeCreated() = app.scenario {
        signIn("alice")
        val screen = newCreateSong("First Song")

        screen.enterArtist("Brand New Band")
        assertEquals(LoadingState.Error(Message.ArtistNameNotFound), screen.state.shown().artistFetchState)

        screen.createArtist()
        assertEquals(LoadingState.Success, screen.state.shown().artistFetchState)
        assertEquals("alice", backend.artistCreator("Brand New Band"))
    }

    @Test
    fun signedOutUsersAreAskedToSignInBeforeSubmitting() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val song = newCreateSong("Live Forever")
        val tab = newCreateTab(wonderwall.songId)
        assertFalse(song.state.shown().isSignedIn)
        assertFalse(tab.state.shown().isSignedIn)

        // nothing gets through if the screen submits anyway
        tab.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        tab.difficultyUpdated(TabDifficulty.novice)
        tab.tuningUpdated(TabTuning.Standard)
        tab.submitTab()
        assertEquals(Message.TabCreationFailed, (tab.state.shown().submissionStatus as LoadingState.Error).message)
        assertEquals(1, backend.tabsOf("Wonderwall").size)

        signIn("alice")
        assertTrue(song.state.shown().isSignedIn)
        assertTrue(tab.state.shown().isSignedIn)
        tab.submitTab()
        assertEquals(LoadingState.Success, tab.state.shown().submissionStatus)
        assertEquals("alice", backend.tabsOf("Wonderwall").last().contributorUserId)
    }

    @Test
    fun aSubmittedTabIsSavedToFavorites() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        assertEquals("Wonderwall", screen.state.shown().songName)
        assertFalse(screen.state.shown().canSubmit)

        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        assertEquals(listOf(SubmitProblem.NoDifficulty, SubmitProblem.NoTuning), screen.state.shown().problems)
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        assertTrue(screen.state.shown().canSubmit)

        screen.submitTab()
        val submitted = screen.state.shown()
        assertEquals(LoadingState.Success, submitted.submissionStatus)
        assertEquals(2, backend.tabsOf("Wonderwall").size)
        assertEquals(listOf(submitted.createdTabId), newHome().state.shown().favorites.songs.map { it.tab.tabId })
    }

    @Test
    fun chordsAddedInTheEditorShowAboveTheirWords() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)

        screen.writeInEditor("[Verse]\nToday is gonna be the day", cursor = "[Verse]\n".length)
        screen.addChordAtCursor("Em7")
        screen.writeInEditor("[Verse]\nToday is gonna be the day\nThat they're gonna", cursor = "[Verse]\nToday is ".length)
        screen.addChordAtCursor("G")
        assertEquals(listOf("Em7", "G"), screen.state.shown().preview.flatMap { block -> block.content.getStringAnnotations("chord", 0, block.content.length).map { it.item } })

        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.submitTab()
        val content = newTabScreen(screen.state.shown().createdTabId!!).state.shown().tab?.content.orEmpty()
        assertTrue(content, content.contains("{ch:Em7}Today is {ch:G}gonna be the day"))
    }

    @Test
    fun tablatureWaitsForATuningAndIsWrittenWithTheFretPad() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.writeInEditor("Intro riff")

        // the staff's strings are named after the tuning, so that comes first
        screen.insertTablature()
        assertTrue(screen.state.shown().askForTuning)
        assertFalse(screen.content.contains("|"))
        screen.tuningUpdated(TabTuning.DropD)
        assertFalse(screen.state.shown().askForTuning)

        // two digits tapped together make one fret; the cursor stays put until moved
        screen.fretPadKey(FretPadKey.Digit(1))
        screen.fretPadKey(FretPadKey.Digit(2))
        screen.fretPadKey(FretPadKey.Right)
        screen.fretPadKey(FretPadKey.Right)
        screen.fretPadKey(FretPadKey.Down)
        screen.fretPadKey(FretPadKey.Digit(0))
        screen.closeFretPad()

        screen.difficultyUpdated(TabDifficulty.novice)
        screen.submitTab()
        val content = newTabScreen(screen.state.shown().createdTabId!!).state.shown().tab?.content.orEmpty()
        val staff = TabContent(content).contentBlocks.single { it.monospace }.content.text.lines()
        assertEquals(listOf("E|12-", "B|--0", "G|---", "D|---", "A|---", "D|---"), staff.map { it.take(5) })
    }

    @Test
    fun typingTablatureAsksForATuning() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.writeInEditor("e|--0--3--|")
        assertTrue(screen.state.shown().askForTuning)
        screen.tuningSheetClosed()
        assertFalse(screen.state.shown().askForTuning)
        assertTrue(SubmitProblem.NoTuning in screen.state.shown().problems)
    }

    @Test
    fun aTabCanStartFromAnotherVersion() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Intro]\n{ch:Em7} {ch:G}", capo = 2, versionDescription = "Played with a capo on 2")

        val screen = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId)

        assertEquals(CreateTabMode.NewVersion, screen.state.shown().mode)
        assertEquals("[Intro]\n{ch:Em7} {ch:G}", screen.content)
        assertEquals(2, screen.state.shown().capo)
        assertEquals("Played with a capo on 2", screen.description)
    }

    @Test
    fun aSubmittedTabShowsItsDescription() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.versionDescriptionUpdated("Recorded in 1995. This version leaves out the cello part.")

        screen.submitTab()
        val createdTabId = screen.state.shown().createdTabId!!

        assertEquals("Recorded in 1995. This version leaves out the cello part.", newTabScreen(createdTabId).state.shown().tab?.versionDescription)
    }

    @Test
    fun aFixIsSentForReviewWithoutAddingAVersion() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n{ch:Em7}Today is gona be the day", capo = 2, difficulty = "intermediate")

        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        val opened = screen.state.shown()
        assertEquals(CreateTabMode.SuggestFix, opened.mode)
        assertEquals("[Verse]\n{ch:Em7}Today is gona be the day", screen.content)
        assertEquals(TabDifficulty.intermediate, opened.difficulty)
        assertEquals(2, opened.capo)
        assertFalse(opened.hasPendingFix)
        assertEquals(listOf(SubmitProblem.NothingChanged), opened.problems)

        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.summaryUpdated("Fixed a typo")
        assertTrue(screen.state.shown().canSubmit)
        screen.submitTab()

        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertNull(screen.state.shown().createdTabId)
        assertEquals(1, backend.tabsOf("Wonderwall").size)
        assertEquals("Fixed a typo", backend.editsOf(wonderwall.tabId)["alice"]?.summary)
        // the tab is unchanged until a moderator approves the fix
        assertEquals("[Verse]\n{ch:Em7}Today is gona be the day", newTabScreen(wonderwall.tabId).state.shown().tab?.content)
    }

    @Test
    fun aPendingFixIsFilledInWhenFixingTheTabAgain() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today", difficulty = "novice")
        val first = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        first.typeContent("{ch:Em7}Today is gonna be")
        first.summaryUpdated("Finished the line")
        first.submitTab()
        assertEquals(LoadingState.Success, first.state.shown().submissionStatus)

        val again = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertTrue(again.state.shown().hasPendingFix)
        assertEquals("{ch:Em7}Today is gonna be", again.content)
        assertEquals("Finished the line", again.summary)

        // someone else sees the tab as it is
        signIn("bob")
        val bobs = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertFalse(bobs.state.shown().hasPendingFix)
        assertEquals("{ch:Em7}Today", bobs.content)
    }

    @Test
    fun anImportedChordProFileBecomesANewVersion() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Intro]\n{ch:Em7} {ch:G}", capo = 2, versionDescription = "Played with a capo on 2")
        val file = "{title: Wonderwall}\n{capo: 4}\n{comment: Verse}\n[Em7]Today is gonna be the [G]day"

        val screen = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId, importFile = { file })

        val shown = screen.state.shown()
        assertEquals(CreateTabMode.NewVersion, shown.mode)
        assertEquals("[Verse]\n[tab]{ch:Em7}Today is gonna be the {ch:G}day[/tab]", screen.content)
        assertEquals(4, shown.capo)
        assertEquals(listOf("[Verse]", "Today is gonna be the day"), shown.preview.map { it.content.text })
        // the rest still comes from the version it started from
        assertEquals("Played with a capo on 2", screen.description)
    }

    @Test
    fun anImportedUltimateGuitarFileCanBeSuggestedAsAFix() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n{ch:Em7}Today is gona be the day", capo = 2, difficulty = "intermediate")
        val file = "[Verse]\n[tab][ch]Em7[/ch]\nToday is gonna be the day[/tab]"

        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId, importFile = { file })

        val shown = screen.state.shown()
        assertEquals(CreateTabMode.SuggestFix, shown.mode)
        assertEquals("[Verse]\n[tab]{ch:Em7}Today is gonna be the day[/tab]", screen.content)
        assertEquals(2, shown.capo)  // the file doesn't say
        assertTrue(shown.canSubmit)
    }

    @Test
    fun aFileThatIsNotATabShowsAnError() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today")

        val unreadable = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId, importFile = { throw java.io.IOException("Couldn't open it") })
        val error = unreadable.state.shown().submissionStatus
        assertTrue(error is LoadingState.Error && error.message == Message.ImportFailed)
        assertEquals("{ch:Em7}Today", unreadable.content)

        val empty = newCreateTab(wonderwall.songId, importFile = { "\n\n" })
        assertTrue(empty.state.shown().submissionStatus is LoadingState.Error)
    }
}
