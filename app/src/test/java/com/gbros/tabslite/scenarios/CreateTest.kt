package com.gbros.tabslite.scenarios

import androidx.lifecycle.SavedStateHandle
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.editor.ChordPlace
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorSection
import com.gbros.tabslite.data.tab.editor.FixLimit
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.create.ArtistMatch
import com.gbros.tabslite.ui.create.TextSelection
import com.gbros.tabslite.ui.create.CreateTabMode
import com.gbros.tabslite.ui.create.FretPadKey
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.create.NewVersionOf
import com.gbros.tabslite.ui.create.SongChoice
import com.gbros.tabslite.ui.create.SubmitProblem
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Creating tabs and songs, changing your own tab, and suggesting fixes to someone else's. */
@RunWith(RobolectricTestRunner::class)
class CreateTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun signedOutUsersAreAskedToSignInBeforeSubmitting() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val tab = newCreateTab(wonderwall.songId)
        assertFalse(tab.state.shown().isSignedIn)

        // nothing gets through if the screen submits anyway
        tab.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        tab.difficultyUpdated(TabDifficulty.novice)
        tab.tuningUpdated(TabTuning.Standard)
        tab.submitTab()
        assertEquals(Message.TabCreationFailed, (tab.state.shown().submissionStatus as LoadingState.Error).message)
        assertEquals(1, backend.tabsOf("Wonderwall").size)

        signIn("alice")
        assertTrue(tab.state.shown().isSignedIn)
        tab.submitTab()
        assertEquals(LoadingState.Success, tab.state.shown().submissionStatus)
        assertEquals("alice", backend.tabsOf("Wonderwall").last().contributorUserId)
    }

    @Test
    fun aDoubleTapOnSubmitAddsTheTabOnce() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)

        // the second tap comes before the first submission has finished
        screen.submitTab()
        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertEquals(2, backend.tabsOf("Wonderwall").size)
    }

    @Test
    fun submittingWhenTheServerNeverAnswersGivesUp() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n{ch:Em7}Today is gona be the day", difficulty = "novice")
        val noAnswer = LoadingState.Error(Message.SharingQueued)

        val newTab = newCreateTab(wonderwall.songId)
        newTab.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        newTab.difficultyUpdated(TabDifficulty.novice)
        newTab.tuningUpdated(TabTuning.Standard)
        newTab.state.shown()
        backend.failure = FakeTabsBackend.Failure.Timeout
        newTab.submitTab()
        assertEquals(noAnswer, newTab.state.shown().submissionStatus)
        // what was written is still there to try again with
        assertTrue(newTab.state.shown().hasUnsavedChanges)
        backend.failure = null
        newTab.submitTab()
        assertEquals(LoadingState.Success, newTab.state.shown().submissionStatus)

        // changing the user's own tab
        val own = newEditOwnTab(wonderwall.songId, newTab.state.shown().createdTabId!!)
        own.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day that")
        own.state.shown()
        backend.failure = FakeTabsBackend.Failure.Timeout
        own.submitTab()
        assertEquals(noAnswer, own.state.shown().submissionStatus)
        backend.failure = null

        // and suggesting a fix to someone else's
        val fix = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        fix.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        fix.state.shown()
        backend.failure = FakeTabsBackend.Failure.Timeout
        fix.submitTab()
        assertEquals(noAnswer, fix.state.shown().submissionStatus)
    }

    @Test
    fun aTabWhoseAnswerWasLostIsNotAddedTwice() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)

        backend.failure = FakeTabsBackend.Failure.AnswerLost
        screen.submitTab()
        assertEquals(LoadingState.Error(Message.SharingQueued), screen.state.shown().submissionStatus)

        backend.failure = null
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day that")
        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        val added = backend.tabsOf("Wonderwall").filter { it.tabId != wonderwall.tabId }
        assertEquals(listOf("[Verse]\n{ch:Em7}Today is gonna be the day that"), added.map { it.content })
    }

    @Test
    fun aTabSentJustBeforeTheAppWasClosedIsNotAddedTwice() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val savedState = SavedStateHandle()
        val screen = newCreateTab(wonderwall.songId, savedState = savedState)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        backend.failure = FakeTabsBackend.Failure.AnswerLost
        screen.submitTab()
        screen.state.shown()

        // the app is closed in the background before the answer comes, and opened again
        backend.failure = null
        val reopened = newCreateTab(wonderwall.songId, savedState = savedState)
        assertEquals("[Verse]\n{ch:Em7}Today is gonna be the day", reopened.state.shown().content)
        reopened.submitTab()

        assertEquals(LoadingState.Success, reopened.state.shown().submissionStatus)
        val added = backend.tabsOf("Wonderwall").filter { it.tabId != wonderwall.tabId }
        assertEquals(1, added.size)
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
    fun aNewTabsSongIsPickedInTheEditor() = app.scenario {
        signIn("alice")
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.addTab(songName = "Champagne Supernova", artistName = "Oasis")
        val screen = newCreateTab()
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        assertTrue(screen.state.shown().canChangeSong)
        assertEquals(listOf(SubmitProblem.NoSong), screen.state.shown().problems)

        screen.songQueryUpdated("Wonder")
        val found = screen.state.shown().songPicker.results
        assertEquals(listOf(SongChoice(backend.tabsOf("Wonderwall").single().songId, "Wonderwall", "Oasis")), found)
        screen.songPicked(found.single())
        assertEquals("Wonderwall", screen.state.shown().songName)
        assertTrue(screen.state.shown().canSubmit)

        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertEquals(2, backend.tabsOf("Wonderwall").size)
    }

    @Test
    fun aNewSongAndItsArtistAreOnlyAddedWithTheTab() = app.scenario {
        signIn("alice")
        val screen = newCreateTab(songQuery = "First Song")
        // the song picker starts with the search the user came from
        assertEquals("First Song", screen.state.shown().songPicker.query)
        assertEquals("First Song", screen.state.shown().songPicker.newSongName)
        assertTrue(screen.state.shown().songPicker.results.isEmpty())

        screen.newSongUpdated("First Song", "Brand New Band", SongGenre.Other)
        assertEquals(ArtistMatch.New, screen.state.shown().songPicker.artistMatch)
        // it needs a genre
        assertFalse(screen.state.shown().songPicker.canPickNewSong)
        screen.newSongPicked()
        assertTrue(SubmitProblem.NoSong in screen.state.shown().problems)
        screen.newSongUpdated("First Song", "Brand New Band", SongGenre.Folk)
        screen.newSongPicked()
        val picked = screen.state.shown()
        assertEquals("First Song", picked.songName)
        assertEquals("Brand New Band", picked.artistName)
        assertTrue(picked.songIsNew)
        assertFalse(SubmitProblem.NoSong in picked.problems)
        assertFalse(backend.hasSong("First Song"))
        assertNull(backend.artistCreator("Brand New Band"))

        screen.typeContent("[Verse]\n{ch:G}Hello")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertFalse(screen.state.shown().songIsNew)
        assertEquals("alice", backend.songCreator("First Song"))
        assertEquals("alice", backend.artistCreator("Brand New Band"))
        assertEquals(1, backend.tabsOf("First Song").size)
    }

    @Test
    fun aNewSongByAKnownArtistIsAddedToThem() = app.scenario {
        signIn("alice")
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab()
        screen.newSongUpdated("Live Forever", "Oasis", SongGenre.Rock)
        assertEquals(ArtistMatch.Existing, screen.state.shown().songPicker.artistMatch)
        screen.newSongPicked()

        screen.typeContent("[Verse]\n{ch:G}Maybe")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertEquals("Oasis", backend.tabsOf("Live Forever").single().artistName)
        assertNull(backend.artistCreator("Oasis"))  // the artist that was there, not a new one
    }

    @Test
    fun signedOutUsersAddNoSongs() = app.scenario {
        val screen = newCreateTab()
        screen.newSongUpdated("First Song", "Brand New Band", SongGenre.Folk)
        screen.newSongPicked()
        screen.typeContent("[Verse]\n{ch:G}Hello")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)

        screen.submitTab()
        assertEquals(Message.TabCreationFailed, (screen.state.shown().submissionStatus as LoadingState.Error).message)
        assertFalse(backend.hasSong("First Song"))
        assertNull(backend.artistCreator("Brand New Band"))
    }

    @Test
    fun anImportedFilePicksTheSongItNames() = app.scenario {
        signIn("alice")
        backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.addTab(songName = "Wonderwall", artistName = "Ryan Adams")
        val screen = newCreateTab(importFile = { "{title: Wonderwall}\n{artist: Oasis}\n[Em7]Today is gonna be the day" })

        val shown = screen.state.shown()
        assertEquals("Wonderwall", shown.songName)
        assertEquals("Oasis", shown.artistName)
        assertFalse(shown.songIsNew)
        assertTrue(shown.content.contains("Today is gonna be the day"))
    }

    @Test
    fun anImportedFileForASongThatIsNotHereDescribesItAsNew() = app.scenario {
        signIn("alice")
        val screen = newCreateTab(importFile = { "{title: First Song}\n{artist: Brand New Band}\n[G]Hello" })

        val shown = screen.state.shown()
        assertEquals(listOf(SubmitProblem.NoSong), shown.problems.filter { it == SubmitProblem.NoSong })
        assertEquals("First Song", shown.songPicker.newSongName)
        assertEquals("Brand New Band", shown.songPicker.newSongArtist)
        assertEquals(ArtistMatch.New, shown.songPicker.artistMatch)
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
        assertEquals(listOf("Em7", "G"), screen.state.shown().preview.flatMap { block -> block.content.chords.map { it.chord } })

        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.submitTab()
        val content = newTabScreen(screen.state.shown().createdTabId!!).state.shown().tab?.content.orEmpty()
        assertTrue(content, content.contains("{ch:Em7}Today is {ch:G}gonna be the day"))
    }

    @Test
    fun puttingTheCursorAtAChordSelectsItAndTypingDoesnt() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        fun editor() = screen.state.shown().editor
        screen.writeInEditor("Today is gonna be", cursor = 6)
        screen.addChordAtCursor("G")
        assertEquals("the bar still offers more chords to add", null, editor().selectedChord)

        // only the cursor moves: away, then back to the chord
        screen.writeInEditor("Today is gonna be", cursor = 0)
        assertEquals(null, editor().selectedChord)
        screen.writeInEditor("Today is gonna be", cursor = 6)
        assertEquals(ChordPlace(0, 0), editor().selectedChord)
        // the keyboard reports the word it starts composing there
        screen.sectionTextChanged(0, "Today is gonna be", TextSelection(6), TextSelection(6, 8))
        assertEquals(ChordPlace(0, 0), editor().selectedChord)

        // the cursor goes along with the chord, so it can be moved again
        repeat(3) { screen.moveChord(0, 0, 1) }
        assertEquals(DocPosition(0, 9), editor().selection?.start)
        assertEquals(ChordPlace(0, 0), editor().selectedChord)
        screen.renameChord(0, 0, "Em7")
        assertEquals(ChordPlace(0, 0), editor().selectedChord)
        assertEquals("[tab]Today is {ch:Em7}gonna be[/tab]", screen.state.shown().content)

        screen.writeInEditor("Today is not gonna be", cursor = 13)
        assertEquals(null, editor().selectedChord)
        screen.selectChord(0, 0)
        screen.deselectChord()
        assertEquals(null, editor().selectedChord)
        screen.selectChord(0, 0)
        screen.removeChord(0, 0)
        assertEquals(null, editor().selectedChord)
        assertEquals("[tab]Today is not gonna be[/tab]", screen.state.shown().content)
    }

    @Test
    fun deletingTheLetterUnderTheSelectedChordDeletesTheChord() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.writeInEditor("Today is gonna", cursor = 6)
        screen.addChordAtCursor("G")

        // Backspace after the letter: the chord stays while it isn't selected
        screen.writeInEditor("Today is gonna", cursor = 7)
        assertEquals(ChordPlace(0, 0), screen.state.shown().editor.selectedChord)
        screen.deselectChord()
        screen.writeInEditor("Today s gonna", cursor = 6)
        assertEquals("[tab]Today {ch:G}s gonna[/tab]", screen.state.shown().content)
        screen.undo()

        screen.writeInEditor("Today is gonna", cursor = 0)
        screen.writeInEditor("Today is gonna", cursor = 7)
        screen.writeInEditor("Today s gonna", cursor = 6)
        assertEquals("[tab]Today s gonna[/tab]", screen.state.shown().content)
        screen.undo()
        assertEquals("[tab]Today {ch:G}is gonna[/tab]", screen.state.shown().content)

        // the letter before the chord isn't the one it's above
        screen.writeInEditor("Today is gonna", cursor = 0)
        screen.writeInEditor("Today is gonna", cursor = 6)
        screen.writeInEditor("Todayis gonna", cursor = 5)
        assertEquals("[tab]Today{ch:G}is gonna[/tab]", screen.state.shown().content)
    }

    @Test
    fun aRowOfChordsCanBeWrittenAfterAndDeletedWithBackspace() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        fun editor() = screen.state.shown().editor
        fun text() = editor().content.textOf(editor().content.sections.single())

        screen.writeInEditor("when we come\n\n[Verse 2]", cursor = 13)
        listOf("Ab", "Fm").forEach(screen::addChordAtCursor)
        assertEquals(DocPosition(1, 8), editor().selection?.start)
        screen.writeInEditor(text().replaceFirst(" ".repeat(8), " ".repeat(8) + "x2"), cursor = 13 + 10)
        assertEquals("[tab]when we come[/tab]\n[tab]{ch:Ab}    {ch:Fm}    x2[/tab]\n[tab][Verse 2][/tab]", screen.state.shown().content)

        screen.writeInEditor(text().replaceFirst("x2", ""), cursor = 13 + 8)
        val revision = editor().revision
        screen.writeInEditor("when we come\n" + " ".repeat(7) + "\n[Verse 2]", cursor = 13 + 7)
        assertEquals("[tab]when we come[/tab]\n[tab]{ch:Ab}    \n[Verse 2][/tab]", screen.state.shown().content)
        assertEquals(DocPosition(1, 4), editor().selection?.start)
        // the field deleted a space, so it has to take the text again
        assertTrue(editor().revision > revision)
    }

    @Test
    fun movingTheCursorIntoARowOfChordsIsNotAnEdit() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Ab} {ch:Fm} {ch:Eb}\nlyrics")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        val before = screen.state.shown().content

        screen.writeInEditor("  \nlyrics", cursor = 2)
        assertEquals(DocPosition(0, 12), screen.state.shown().editor.selection?.start)
        assertEquals(before, screen.state.shown().content)
    }

    @Test
    fun chordsAddedInTheEditorCantBreakTheMarkup() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.writeInEditor("Today", cursor = 0)

        screen.addChordAtCursor("A}")
        assertEquals("[tab]{ch:A}Today[/tab]", screen.state.shown().content)
        // nothing left of the name adds nothing
        screen.addChordAtCursor("{}")
        assertEquals("[tab]{ch:A}Today[/tab]", screen.state.shown().content)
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
    fun aSecondStaffGoesBelowTheFirst() = app.scenario {
        val screen = newCreateTab()
        screen.tuningUpdated(TabTuning.Standard)
        screen.insertTablature()
        screen.closeFretPad()
        screen.insertTablature()
        screen.fretPadKey(FretPadKey.Digit(3))

        val lines = screen.state.shown().editor.content.lines.map { it.line.text.take(3) }.dropWhile { it.isEmpty() }
        assertEquals(listOf("e|-", "B|-", "G|-", "D|-", "A|-", "E|-", "", "e|3", "B|-", "G|-", "D|-", "A|-", "E|-"), lines.take(13))
    }

    @Test
    fun aDeletedStaffCanBePutBack() = app.scenario {
        val screen = newCreateTab()
        screen.typeContent("Intro\n[tab]e|--0--|\nB|--1--|[/tab]\nOutro")
        val before = screen.state.shown().content

        screen.deleteStaff(1)
        val deleted = screen.state.shown()
        assertFalse(deleted.content.contains("|"))
        assertEquals(Message.TablatureDeleted, deleted.userMessage?.message)
        screen.onUserMessageAction(deleted.userMessage?.action!!)
        assertEquals(before, screen.state.shown().content)

        // what was written since is kept
        screen.deleteStaff(1)
        val editor = screen.state.shown().editor.content
        screen.writeInEditor(editor.textOf(editor.sections.first()) + "\nThe end")
        screen.onUserMessageAction(UserMessage.Action.UndoDelete)
        val restored = screen.state.shown().content
        assertTrue(restored, restored.contains("[tab]e|--0--|\nB|--1--|[/tab]"))
        assertTrue(restored, restored.contains("The end"))
    }

    @Test
    fun editsCanBeUndoneAndRedone() = app.scenario {
        val screen = newCreateTab()
        screen.tuningUpdated(TabTuning.Standard)
        val edits = listOf<() -> Unit>(
            { screen.writeInEditor("Today is gonna be the day", cursor = 0) },
            { screen.addChordAtCursor("Em7") },
            { screen.moveChord(0, 0, 3) },
            { screen.renameChord(0, 0, "G") },
            { screen.insertSectionHeader("Chorus") },
            { screen.insertTablature() },
            { screen.fretPadKey(FretPadKey.Digit(3)) },
            { screen.deleteStaff(screen.state.value.editor.content.sections.indexOfFirst { it.kind == EditorSection.Kind.Staff }) },
            { screen.removeChord(0, 0) },
        )
        assertFalse(screen.state.shown().editor.canUndo)
        val contents = listOf(screen.state.shown().content) + edits.map { edit ->
            edit()
            screen.state.shown().content
        }
        contents.zipWithNext { before, after -> assertNotEquals(before, after) }

        for (before in contents.dropLast(1).reversed()) {
            assertTrue(screen.state.shown().editor.canUndo)
            screen.undo()
            assertEquals(before, screen.state.shown().content)
        }
        assertFalse(screen.state.shown().editor.canUndo)
        for (after in contents.drop(1)) {
            assertTrue(screen.state.shown().editor.canRedo)
            screen.redo()
            assertEquals(after, screen.state.shown().content)
        }
        assertFalse(screen.state.shown().editor.canRedo)

        // what was undone can't come back over a later edit
        screen.undo()
        screen.addChordAtCursor("C")
        assertFalse(screen.state.shown().editor.canRedo)
    }

    @Test
    fun undoPutsTheCursorBack() = app.scenario {
        val screen = newCreateTab()
        screen.tuningUpdated(TabTuning.Standard)
        screen.writeInEditor("Today", cursor = 2)
        screen.insertTablature()
        val withStaff = screen.state.shown().editor

        screen.undo()
        val undone = screen.state.shown().editor
        assertEquals(DocSelection(DocPosition(0, 2)), undone.selection)
        assertFalse(undone.fretPadOpen)
        // the keyboard would open under the finger that tapped Undo
        assertEquals(withStaff.focusRequest, undone.focusRequest)
        assertTrue(undone.revision > withStaff.revision)
    }

    @Test
    fun aChordDeletedWithBackspaceIsUndoneButMovingTheCursorIsNoStep() = app.scenario {
        val content = "{ch:Ab} {ch:Fm} {ch:Eb}\nlyrics"
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = content)
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        // makes room for the cursor in the row of chords
        screen.writeInEditor("  \nlyrics", cursor = 2)
        assertFalse(screen.state.shown().editor.canUndo)

        screen.writeInEditor(" ".repeat(11) + "\nlyrics", cursor = 11)
        assertFalse(screen.state.shown().content.contains("Eb"))
        screen.undo()
        val undone = screen.state.shown()
        assertEquals(content, undone.content)
        assertEquals(DocPosition(0, 12), undone.editor.selection?.start)
        assertFalse(undone.editor.canUndo)
        assertTrue(SubmitProblem.NothingChanged in undone.problems)
    }

    @Test
    fun aTwoDigitFretIsUndoneAtOnce() = app.scenario {
        val screen = newCreateTab()
        screen.tuningUpdated(TabTuning.Standard)
        screen.insertTablature()
        val empty = screen.state.shown().content
        screen.fretPadKey(FretPadKey.Digit(1))
        screen.fretPadKey(FretPadKey.Digit(2))
        assertTrue(screen.state.shown().content.contains("e|12"))

        screen.undo()
        assertEquals(empty, screen.state.shown().content)
        assertTrue(screen.state.shown().editor.fretPadOpen)
        // a digit typed next is a fret of its own
        screen.fretPadKey(FretPadKey.Digit(3))
        assertTrue(screen.state.shown().content.contains("e|3-"))
    }

    @Test
    fun undoingADeletedStaffTakesItsMessageAway() = app.scenario {
        val screen = newCreateTab()
        screen.typeContent("Intro\n[tab]e|--0--|\nB|--1--|[/tab]\nOutro")
        val before = screen.state.shown().content
        screen.deleteStaff(1)
        assertEquals(Message.TablatureDeleted, screen.state.shown().userMessage?.message)

        screen.undo()
        assertEquals(before, screen.state.shown().content)
        assertEquals(null, screen.state.shown().userMessage)
        // tapped just as it went away
        screen.onUserMessageAction(UserMessage.Action.UndoDelete)
        assertEquals(before, screen.state.shown().content)
    }

    @Test
    fun aFixWithEveryEditUndoneChangesNothing() = app.scenario {
        signIn("alice")
        // the editor would write these lines in a block each
        val content = "[tab]{ch:Em7}Today is\ngonna be {ch:G}the day[/tab]"
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = content, difficulty = "novice")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertFalse("loading the tab isn't an edit", screen.state.shown().editor.canUndo)

        screen.removeChord(0, 0)
        assertFalse(SubmitProblem.NothingChanged in screen.state.shown().problems)
        screen.undo()
        assertEquals(content, screen.state.shown().content)
        assertTrue(SubmitProblem.NothingChanged in screen.state.shown().problems)
        assertFalse(screen.state.shown().hasUnsavedChanges)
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
        // the user says what makes theirs different
        assertEquals("", screen.description)
        assertTrue(SubmitProblem.NoDescription in screen.state.shown().problems)
        screen.versionDescriptionUpdated("With the solo")
        assertFalse(SubmitProblem.NoDescription in screen.state.shown().problems)
    }

    @Test
    fun onlyANewVersionNeedsADescription() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        for (screen in listOf(newCreateTab(wonderwall.songId), newSuggestFix(wonderwall.songId, wonderwall.tabId))) {
            assertFalse(SubmitProblem.NoDescription in screen.state.shown().problems)
        }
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
    fun aFixCantBeSentWhenTheTabDidntLoad() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", difficulty = "intermediate")
        backend.failure = FakeTabsBackend.Failure.Unexpected

        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.state.shown()
        backend.failure = null
        screen.typeContent("[Verse]\nOne line")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)

        val shown = screen.state.shown()
        assertTrue(SubmitProblem.TabNotLoaded in shown.problems)
        assertFalse(shown.canSubmit)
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
        // the tab is unchanged for everyone else until an admin approves the fix
        assertEquals("[Verse]\n{ch:Em7}Today is gona be the day", backend.tab(wonderwall.tabId)?.content)
        signIn("bob")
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
        assertEquals("", screen.description)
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
    fun aFileImportedInTheEditorReplacesWhatWasWrittenAndCanBeUndone() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today", capo = 2, difficulty = "intermediate")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("Something I wrote")

        screen.importFile { "{capo: 4}\n[Em7]Today is gonna be the day" }

        val imported = screen.state.shown()
        assertEquals("[tab]{ch:Em7}Today is gonna be the day[/tab]", screen.content)
        assertEquals(4, imported.capo)
        assertEquals(CreateTabMode.SuggestFix, imported.mode)
        assertEquals(Message.TabImported, imported.userMessage?.message)

        // the message's Undo
        screen.onUserMessageAction(imported.userMessage!!.action!!)
        val undone = screen.state.shown()
        assertEquals("Something I wrote", undone.content)
        assertEquals(2, undone.capo)
        assertNull(undone.userMessage)
        // tapped again just as it went away
        screen.onUserMessageAction(UserMessage.Action.UndoDelete)
        assertEquals("Something I wrote", screen.state.shown().content)

        screen.redo()
        val redone = screen.state.shown()
        assertEquals("[tab]{ch:Em7}Today is gonna be the day[/tab]", redone.content)
        assertEquals(4, redone.capo)
    }

    @Test
    fun writingAfterAnImportTakesItsMessageAway() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.importFile { "Today is gonna be the day" }
        assertEquals(Message.TabImported, screen.state.shown().userMessage?.message)

        // its Undo would only take back the last word
        screen.writeInEditor("Today is gonna be the day that")
        assertNull(screen.state.shown().userMessage)
    }

    @Test
    fun aFileThatCannotBeImportedLeavesTheEditorAsItWas() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("Something I wrote")

        screen.importFile { throw java.io.IOException("Couldn't open it") }

        val shown = screen.state.shown()
        assertEquals(Message.ImportFailed, shown.userMessage?.message)
        assertEquals("Something I wrote", screen.content)
        assertEquals(LoadingState.NotStarted, shown.submissionStatus)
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

    @Test
    fun aFixStartsFromTheTabAsItIsNow() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today is gona", difficulty = "intermediate")
        newTabScreen(wonderwall.tabId).state.shown()  // downloaded here
        backend.replaceContent(wonderwall.tabId, "{ch:Em7}Today is gonna be")  // someone else's fix is approved

        assertEquals("{ch:Em7}Today is gonna be", newSuggestFix(wonderwall.songId, wonderwall.tabId).also { it.state.shown() }.content)

        disconnect()
        assertEquals("{ch:Em7}Today is gonna be", newSuggestFix(wonderwall.songId, wonderwall.tabId).also { it.state.shown() }.content)
    }

    @Test
    fun aNewTabIsChordsUnlessTheUserPicksAnotherType() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val chords = newCreateTab(wonderwall.songId)
        assertEquals(TabType.Chords, chords.state.shown().type)
        assertTrue(chords.state.shown().canChangeType)
        chords.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        chords.difficultyUpdated(TabDifficulty.novice)
        chords.tuningUpdated(TabTuning.Standard)
        chords.submitTab()
        assertEquals(TabType.Chords, backend.tabsOf("Wonderwall").last().tabType)

        val bass = newCreateTab(wonderwall.songId)
        bass.kindUpdated(NewTabKind.BassTabs)
        assertEquals(NewTabKind.BassTabs, bass.state.shown().kind)
        assertEquals(TabType.Bass, bass.state.shown().type)
        bass.typeContent("[tab]G|-----|\nD|--2--|\nA|-----|\nE|-----|[/tab]")
        bass.difficultyUpdated(TabDifficulty.novice)
        bass.tuningUpdated(TabTuning.BassStandard)
        bass.submitTab()
        assertEquals(LoadingState.Success, bass.state.shown().submissionStatus)
        assertEquals(TabType.Bass, backend.tabsOf("Wonderwall").last().tabType)
    }

    @Test
    fun guitarAndOtherTablatureAreBothSavedAsTabs() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        for (kind in listOf(NewTabKind.GuitarTabs, NewTabKind.BanjoTabs, NewTabKind.DrumTabs)) {
            val screen = newCreateTab(wonderwall.songId)
            screen.kindUpdated(kind)
            assertEquals(kind, screen.state.shown().kind)
            screen.typeContent("[tab]e|--0--|[/tab]")
            screen.difficultyUpdated(TabDifficulty.novice)
            kind.tunings.firstOrNull()?.let(screen::tuningUpdated)
            screen.submitTab()
            assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
            assertEquals(kind.type, backend.tabsOf("Wonderwall").last().tabType)
        }
        assertEquals(listOf(TabType.Chords, TabType.Tabs, TabType.Tabs, TabType.Drums), backend.tabsOf("Wonderwall").map { it.tabType })
    }

    @Test
    fun aNewVersionStartsAsTheTabItStartsFrom() = app.scenario {
        val drums = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Drum Tabs")
        val ukulele = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Ukulele Chords")

        val fromDrums = newCreateTab(drums.songId, startingTabId = drums.tabId)
        assertEquals(NewTabKind.DrumTabs, fromDrums.state.shown().kind)
        assertTrue(fromDrums.state.shown().canChangeType)
        // Ukulele Chords is being retired, so a version of one starts as Chords
        val fromUkulele = newCreateTab(ukulele.songId, startingTabId = ukulele.tabId).state.shown()
        assertEquals(NewTabKind.Chords, fromUkulele.kind)
        assertEquals(TabType.Chords, fromUkulele.type)
    }

    @Test
    fun aFixKeepsTheTabsType() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Tabs")
        val fix = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        fix.kindUpdated(NewTabKind.Chords)
        val shown = fix.state.shown()
        assertEquals(TabType.Tabs, shown.type)
        assertFalse(shown.canChangeType)
    }

    @Test
    fun eachTypeOffersOnlyItsInstrumentsTunings() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("[tab]G|-----|\nD|--2--|\nA|-----|\nE|-----|[/tab]")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.DropD)
        assertEquals(TabTuning.forType(TabType.Chords), screen.state.shown().tunings)

        // switching to bass drops the guitar tuning, and a guitar tuning can't be chosen for it
        screen.kindUpdated(NewTabKind.BassTabs)
        screen.tuningUpdated(TabTuning.Standard)
        var shown = screen.state.shown()
        assertNull(shown.tuning)
        assertTrue(TabTuning.BassStandard in shown.tunings)
        assertFalse(TabTuning.Standard in shown.tunings)
        assertTrue(SubmitProblem.NoTuning in shown.problems)

        screen.tuningUpdated(TabTuning.BassDropD)
        screen.kindUpdated(NewTabKind.GuitarTabs)
        assertNull(screen.state.shown().tuning)
        screen.kindUpdated(NewTabKind.BassTabs)
        screen.tuningUpdated(TabTuning.BassDropD)
        screen.submitTab()
        shown = screen.state.shown()
        assertEquals(LoadingState.Success, shown.submissionStatus)
        val sent = backend.tabsOf("Wonderwall").last()
        assertEquals(TabType.Bass, sent.tabType)
        assertEquals("D A D G", sent.tuning)
    }

    @Test
    fun drumTabsHaveNoTuning() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.tuningUpdated(TabTuning.Standard)
        screen.kindUpdated(NewTabKind.DrumTabs)
        screen.difficultyUpdated(TabDifficulty.novice)
        var shown = screen.state.shown()
        assertNull(shown.tuning)
        assertTrue(shown.tunings.isEmpty())

        // tablature for drums doesn't wait for a tuning: its lines are the kit's
        screen.insertTablature()
        shown = screen.state.shown()
        assertFalse(shown.askForTuning)
        assertTrue(shown.content.contains("HH|"))
        assertFalse(SubmitProblem.NoTuning in shown.problems)

        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertEquals(TabType.Drums, backend.tabsOf("Wonderwall").last().tabType)
    }

    @Test
    fun aFixOffersTheTabTypesTuningsAndFlagsOneThatDoesNotFit() = app.scenario {
        signIn("alice")
        val bass = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Bass Tabs", tuning = "E A D G")
        val fix = newSuggestFix(bass.songId, bass.tabId)
        var shown = fix.state.shown()
        assertEquals(TabTuning.BassStandard, shown.tuning)
        assertEquals(TabTuning.forType(TabType.Bass), shown.tunings)
        fix.tuningUpdated(TabTuning.BassDropD)
        assertEquals(emptyList<SubmitProblem>(), fix.state.shown().problems)
        fix.submitTab()
        assertEquals(LoadingState.Success, fix.state.shown().submissionStatus)
        assertEquals("D A D G", backend.editsOf(bass.tabId).values.single().tuning)

        val mismatched = backend.addTab(songName = "Live Forever", artistName = "Oasis", type = "Bass Tabs", tuning = "D A D G B E")
        val mismatchedFix = newSuggestFix(mismatched.songId, mismatched.tabId)
        shown = mismatchedFix.state.shown()
        assertEquals(TabTuning.DropD, shown.tuning)
        assertTrue(SubmitProblem.TuningDoesNotFitType in shown.problems)
        mismatchedFix.tuningUpdated(TabTuning.BassDropD)
        assertFalse(SubmitProblem.TuningDoesNotFitType in mismatchedFix.state.shown().problems)

        // a fix to a drum tab sends no tuning
        val drums = backend.addTab(songName = "Supersonic", artistName = "Oasis", type = "Drum Tabs")
        val drumFix = newSuggestFix(drums.songId, drums.tabId)
        assertNull(drumFix.state.shown().tuning)
        drumFix.typeContent("[tab]HH|x-x-x-x-|\nS |----o---|[/tab]")
        assertEquals(emptyList<SubmitProblem>(), drumFix.state.shown().problems)
        drumFix.submitTab()
        assertEquals(LoadingState.Success, drumFix.state.shown().submissionStatus)
        assertEquals("", backend.editsOf(drums.tabId).values.single().tuning)
    }

    @Test
    fun aNewVersionKeepsOnlyATuningThatFitsItsType() = app.scenario {
        val ukulele = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Ukulele Chords", tuning = "G C E A")
        val bass = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Bass Tabs", tuning = "D A D G")
        assertNull(newCreateTab(ukulele.songId, startingTabId = ukulele.tabId).state.shown().tuning)
        assertEquals(TabTuning.BassDropD, newCreateTab(bass.songId, startingTabId = bass.tabId).state.shown().tuning)
    }

    @Test
    fun theGuideIsOfferedUntilItsCardIsClosed() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val own = backend.addPrivateTab("Wonderwall", author = "alice")

        val newTab = newCreateTab()
        assertTrue(newTab.state.shown().showTabGuideCard)
        assertTrue(newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId).state.shown().showTabGuideCard)
        // a fix shows what it may change there instead
        assertFalse(newSuggestFix(wonderwall.songId, wonderwall.tabId).state.shown().showTabGuideCard)
        // they've written this one already
        assertFalse(newEditOwnTab(own.songId, own.tabId).state.shown().showTabGuideCard)

        newTab.dismissTabGuideCard()
        assertFalse(newTab.state.shown().showTabGuideCard)
        assertFalse(newCreateTab(wonderwall.songId).state.shown().showTabGuideCard)
    }

    @Test
    fun aBigFixCanBecomeANewVersion() = app.scenario {
        signIn("alice")
        val verse = List(8) { "[tab]{ch:G}Today is {ch:C}gonna be the day[/tab]" }.joinToString("\n")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n$verse", type = "Tabs", capo = 2)

        val fix = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertFalse(fix.state.shown().isBigFix)
        fix.typeContent("[Verse]\n${verse.replaceFirst("Today", "Someday")}")
        assertFalse(fix.state.shown().isBigFix)

        val changed = "[Verse]\n${verse.replace("{ch:G}", "{ch:A}").replace("{ch:C}", "{ch:D}")}"
        fix.typeContent(changed)
        fix.capoUpdated(0)
        fix.summaryUpdated("Easier key")
        assertTrue(fix.state.shown().isBigFix)
        fix.makeNewVersion()
        val newVersion = fix.state.shown().newVersionOf!!
        assertEquals(NewVersionOf(wonderwall.songId, wonderwall.tabId, draft = newVersion.draft), newVersion)

        // what the screen opens then
        val version = openVersion(newVersion)
        val shown = version.state.shown()
        assertEquals(changed, shown.content)
        assertEquals(0, shown.capo)
        assertEquals(NewTabKind.GuitarTabs, shown.kind)
        assertFalse(shown.keepPrivate)
        assertEquals(listOf(SubmitProblem.NoDescription), shown.problems)
        version.versionDescriptionUpdated("In an easier key")
        assertEquals(emptyList<SubmitProblem>(), version.state.shown().problems)
        version.submitTab()
        assertEquals(LoadingState.Success, version.state.shown().submissionStatus)

        assertEquals(emptyMap<String, Any>(), backend.editsOf(wonderwall.tabId))
        assertEquals(listOf("approved", "pending"), backend.tabsOf("Wonderwall").map { it.status })
        // and its draft is gone
        assertEquals(emptyList<DraftSummary>(), drafts())
    }

    @Test
    fun aFixSaysWhatItMayChange() = app.scenario {
        val popular = backend.addTab(songName = "Wonderwall", artistName = "Oasis", votes = 50, rating = 4.5, author = "bob")
        assertEquals(FixLimit.TextOnly, newTabScreen(popular.tabId).state.shown().fixLimit)
        assertEquals(FixLimit.TextOnly, newSuggestFix(popular.songId, popular.tabId).state.shown().fixLimit)
        assertNull("a new version can change anything", newCreateTab(popular.songId, startingTabId = popular.tabId).state.shown().fixLimit)

        signIn("bob")
        assertEquals("the author may change more", FixLimit.AnyMistake, newSuggestFix(popular.songId, popular.tabId).state.shown().fixLimit)
    }

    @Test
    fun aFixThatsAPreferenceCanBecomeANewVersion() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")

        // nothing changed yet: an ordinary new version, without a draft
        newSuggestFix(wonderwall.songId, wonderwall.tabId).run {
            makeNewVersion(openReview = false)
            assertEquals(NewVersionOf(wonderwall.songId, wonderwall.tabId, openReview = false), state.shown().newVersionOf)
        }
        newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId).state.shown().run {
            assertFalse(isSavedDraft)
            assertTrue(keepPrivate)
        }

        val newVersion = newSuggestFix(wonderwall.songId, wonderwall.tabId).run {
            typeContent("[Verse]\nAnother layout")
            makeNewVersion(openReview = false)
            state.shown().newVersionOf!!
        }
        assertFalse(newVersion.openReview)
        assertEquals("[Verse]\nAnother layout", openVersion(newVersion).state.shown().content)
    }

    @Test
    fun aVersionMadeFromAFixKeepsOnlyADescriptionTheUserWrote() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", versionDescription = "As on the record")
        val withoutDescription = newSuggestFix(wonderwall.songId, wonderwall.tabId).run {
            typeContent("[Verse]\nAnother layout")
            makeNewVersion(openReview = false)
            state.shown().newVersionOf!!
        }
        openVersion(withoutDescription).run {
            assertEquals("", state.shown().versionDescription)
            discardDraft()
        }

        val withDescription = newSuggestFix(wonderwall.songId, wonderwall.tabId).run {
            typeContent("[Verse]\nAnother layout")
            versionDescriptionUpdated("Acoustic")
            makeNewVersion(openReview = false)
            state.shown().newVersionOf!!
        }
        assertEquals("Acoustic", openVersion(withDescription).state.shown().versionDescription)
    }

    @Test
    fun aStaffsMenuChangesTheTuningOfTheWholeTab() = app.scenario {
        val screen = newCreateTab()
        screen.kindUpdated(NewTabKind.GuitarTabs)
        screen.tuningUpdated(TabTuning.Standard)
        screen.typeContent("[tab]${STANDARD_STAFF}[/tab]\nwords\n[tab]${STANDARD_STAFF}[/tab]")
        val before = screen.state.shown()

        screen.changeStaffTuning(0, NewTabKind.BassTabs, TabTuning.BassDropD, wholeTab = true)
        val changed = screen.state.shown()
        assertEquals(NewTabKind.BassTabs, changed.kind)
        assertEquals(TabType.Bass, changed.type)
        assertEquals(TabTuning.BassDropD, changed.tuning)
        assertEquals(2, Regex("G\\|--0--\\|\nD\\|-----\\|\nA\\|-----\\|\nD\\|--3--\\|").findAll(changed.content).count())
        assertFalse(changed.content.contains("B|"))

        // one step, with the tab's details
        screen.undo()
        val undone = screen.state.shown()
        assertEquals(before.content, undone.content)
        assertEquals(NewTabKind.GuitarTabs, undone.kind)
        assertEquals(TabTuning.Standard, undone.tuning)
        screen.redo()
        assertEquals(changed.content, screen.state.shown().content)
        assertEquals(TabTuning.BassDropD, screen.state.shown().tuning)
    }

    @Test
    fun tablatureCanBeForAnyInstrumentWithChords() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        for (kind in NewTabKind.entries.filter { it.isTabs }) {
            val screen = newCreateTab(wonderwall.songId)
            screen.kindUpdated(kind)
            kind.tunings.lastOrNull()?.let(screen::tuningUpdated)
            screen.insertTablature()
            screen.fretPadKey(FretPadKey.Digit(3))
            screen.difficultyUpdated(TabDifficulty.novice)
            assertEquals(emptyList<SubmitProblem>(), screen.state.shown().problems)
            screen.submitTab()
            assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)

            val sent = backend.tabsOf("Wonderwall").last()
            assertEquals("Tabs", sent.type)
            assertEquals(kind.instrumentId.takeUnless { it == "guitar" }.orEmpty(), sent.instrument)
            kind.tunings.lastOrNull()?.let { assertEquals(it.notes, sent.tuning) }
            // and a version of it is for the same instrument
            val version = newCreateTab(wonderwall.songId, startingTabId = sent.tabId).state.shown()
            assertEquals(kind, version.kind)
            assertEquals(kind.tunings.lastOrNull(), version.tuning)
        }
    }

    @Test
    fun aBanjoStaffNamesItsShortString() = app.scenario {
        val screen = newCreateTab()
        screen.kindUpdated(NewTabKind.BanjoTabs)
        screen.tuningUpdated(TabTuning.BanjoOpenG)
        screen.insertTablature()
        assertEquals("dBGDg", screen.state.shown().editor.content.lines.map { it.line.text }.filter { "|--" in it }.joinToString("") { it.take(1) })
    }

    @Test
    fun aFixToABanjoTabKeepsItsInstrumentAndTuning() = app.scenario {
        signIn("alice")
        val banjo = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Tabs", instrument = "banjo", tuning = "G C G C D")
        val fix = newSuggestFix(banjo.songId, banjo.tabId)
        val shown = fix.state.shown()
        assertEquals("banjo", shown.instrumentId)
        assertEquals(TabTuning.BanjoDoubleC, shown.tuning)
        assertEquals(NewTabKind.BanjoTabs.tunings, shown.tunings)
        assertFalse(SubmitProblem.TuningDoesNotFitType in shown.problems)
    }

    @Test
    fun aStaffsTuningCanChangeByItself() = app.scenario {
        val screen = newCreateTab()
        screen.tuningUpdated(TabTuning.Standard)
        screen.typeContent("[tab]${STANDARD_STAFF}[/tab]\nwords\n[tab]${STANDARD_STAFF}[/tab]")
        val staves = screen.state.shown().editor.content.sections.withIndex().filter { it.value.kind == EditorSection.Kind.Staff }.map { it.index }

        screen.changeStaffTuning(staves[1], NewTabKind.GuitarTabs, TabTuning.DropD, wholeTab = false)
        val changed = screen.state.shown()
        assertEquals(TabTuning.Standard, changed.tuning)
        assertEquals(NewTabKind.Chords, changed.kind)
        assertTrue(changed.content.contains("E|--3--|"))
        assertTrue(changed.content.contains("D|--3--|"))

        // undoing it leaves a tuning chosen since alone
        screen.tuningUpdated(TabTuning.OpenG)
        screen.undo()
        assertEquals(TabTuning.OpenG, screen.state.shown().tuning)
        assertFalse(screen.state.shown().content.contains("D|--3--|"))
    }

    @Test
    fun aFixCantChangeTheInstrumentOfTheTab() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Tabs", content = "[tab]${STANDARD_STAFF}[/tab]")
        val fix = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        val before = fix.state.shown().content

        fix.changeStaffTuning(0, NewTabKind.BassTabs, TabTuning.BassStandard, wholeTab = true)
        assertEquals(before, fix.state.shown().content)
        fix.changeStaffTuning(0, NewTabKind.GuitarTabs, TabTuning.DropD, wholeTab = true)
        assertEquals(TabTuning.DropD, fix.state.shown().tuning)
        assertTrue(fix.state.shown().content.contains("D|--3--|"))
    }

    @Test
    fun makingABigFixANewVersionKeepsAnEarlierDraftOfOne() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId).run {
            typeContent("[Verse]\nMy own version")
            saveDraft()
            assertTrue(state.shown().draftSaved)
        }

        val newVersion = newSuggestFix(wonderwall.songId, wonderwall.tabId).run {
            typeContent("[Verse]\nFrom the fix")
            makeNewVersion()
            state.shown().newVersionOf!!
        }

        val fromTheFix = openVersion(newVersion)
        assertEquals("[Verse]\nFrom the fix", fromTheFix.state.shown().content)
        fromTheFix.discardDraft()
        assertEquals("[Verse]\nMy own version", openDraft(drafts().single()).state.shown().content)
    }

    /** Opens the editor a fix went on in as [version] */
    private fun TestApp.openVersion(version: NewVersionOf) = newCreateTab(version.songId, startingTabId = version.tabId, draft = version.draft)

    /** What the tests write */
    private companion object {
        /** A guitar staff in standard tuning with a note on its G string and its lowest */
        const val STANDARD_STAFF = "e|-----|\nB|-----|\nG|--0--|\nD|-----|\nA|-----|\nE|--3--|"
    }
}
