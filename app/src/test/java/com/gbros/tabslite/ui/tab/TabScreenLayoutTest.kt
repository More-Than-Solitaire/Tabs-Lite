package com.gbros.tabslite.ui.tab

import android.view.KeyEvent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.test.assert
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.utilities.HardwareKeyEvents
import com.gbros.tabslite.utilities.KeyboardFocus
import com.gbros.tabslite.data.chord.Finger
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.TabPlace
import com.gbros.tabslite.ui.common.TagChecklistUiState
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tab screen on a phone: what overlaps, what fits with large text, where it starts and what a screen reader says */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port")
class TabScreenLayoutTest {
    /** Shows the tab screen */
    @get:Rule
    val compose = createComposeRule()

    /** An open A minor shape */
    private val am = ChordVariation(
        "am", "Am",
        arrayListOf(ChordMarker.Note(1, 2, Finger.INDEX), ChordMarker.Note(2, 3, Finger.RING), ChordMarker.Note(2, 4, Finger.MIDDLE)),
        arrayListOf(ChordMarker.Open(1), ChordMarker.Open(5)), arrayListOf(ChordMarker.Muted(6)), arrayListOf(), Instrument.Guitar, "E A D G B E",
    )

    /** A tab of 40 verses */
    private val loaded = TabUiState(
        loadingState = LoadingState.Success,
        tab = Tab("1", songName = "Creep", artistName = "Radiohead", difficulty = "intermediate", tuning = "E A D G B E", capo = 2, tonalityName = "G", version = 2),
        content = TabContent((1..40).joinToString("\n\n") { "[Verse $it]\n[tab]{ch:Am}line $it[/tab]" }).contentBlocks,
        fontSizeSp = 14f,
        chords = TabChordsUiState(pinnedInLandscape = true, pinnedInPortrait = false, pinnedVariations = List(8) { am }),
    )

    /** What the screen shows */
    private var state by mutableStateOf(loaded)

    /** How far the tab is scrolled */
    private val scrollState = LazyListState()

    /** How many times autoscroll was carried on */
    private var continued = 0

    /** How many times the tab was loaded again */
    private var reloads = 0

    /** The places in the tab chord following was moved to */
    private val followPositions = mutableListOf<Int>()

    /** How many times a page turner press was said to need Pro */
    private var pageTurnerNeedsPro = 0

    /** The message buttons tapped that the screen left to the ViewModel */
    private val messageActions = mutableListOf<UserMessage.Action>()

    /** How many times the account screen was opened */
    private var openedAccount = 0

    /** How many times autoscroll was started or paused */
    private var autoscrollToggles = 0

    /** How many times the note on this device was deleted */
    private var leftoverDeletes = 0

    /** How many times the note was loaded again */
    private var noteRetries = 0

    /** The notes saved, empty for one deleted */
    private val savedNotes = mutableListOf<String>()

    /** Counts what's done, and changes [state] as the ViewModel does */
    private val actions = object : TabActions, TabAutoscrollActions {
        override fun onAutoscrollButtonClick() {
            autoscrollToggles++
            state = state.copy(autoscroll = state.autoscroll.copy(paused = !state.autoscroll.paused))
        }

        override fun onContinueAutoscroll() {
            continued++
        }

        override fun onFollowPositionSet(eventIndex: Int) {
            followPositions += eventIndex
        }

        override fun onReload() {
            reloads++
        }

        override fun onRetryNote() {
            noteRetries++
        }

        override fun onDeleteLeftoverNote() {
            leftoverDeletes++
        }

        override fun onSaveNote(text: String) {
            savedNotes += text
            state = state.copy(myNote = text.ifEmpty { null })
        }

        override fun onPageTurnerNeedsPro() {
            pageTurnerNeedsPro++
        }

        override fun onUserMessageShown() {
            state = state.copy(userMessage = null)
        }

        override fun onUserMessageAction(action: UserMessage.Action) {
            messageActions += action
        }
    }

    /** Shows the screen starting at [place], with text at [fontScale] */
    private fun open(place: TabPlace = TabPlace(), fontScale: Float = 1f) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                AppTheme {
                    TabScreen(
                        state = state,
                        scrollState = scrollState,
                        placeKeeper = rememberTabPlaceKeeper(scrollState, place),
                        autoscrollActions = actions,
                        actions = actions,
                        navigation = TabNavigation(toAccount = { openedAccount++ }),
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    /** The state before the tab has loaded, or after loading it failed with [error] */
    private fun notLoaded(error: Message? = null) =
        TabUiState(loadingState = if (error == null) LoadingState.Loading else LoadingState.Error(error))

    @Test
    fun aTabStartsAtItsPlaceOnceItHasLoaded() {
        state = notLoaded()
        open(TabPlace(item = 12, offsetPx = 5, autoscrolling = true))
        assertEquals(0, continued)

        state = loaded
        compose.waitForIdle()

        // no pinned chords in the list, so one item fewer comes before the music
        assertEquals(11 to 5, scrollState.firstVisibleItemIndex to scrollState.firstVisibleItemScrollOffset)
        assertEquals(1, continued)
    }

    @Test
    fun unpinningTheChordsKeepsTheSameLinesOnScreen() {
        state = loaded.copy(chords = loaded.chords.copy(pinnedInPortrait = true))
        open(TabPlace(item = 12, offsetPx = 5))

        state = loaded
        compose.waitForIdle()
        assertEquals(11 to 5, scrollState.firstVisibleItemIndex to scrollState.firstVisibleItemScrollOffset)

        state = loaded.copy(chords = loaded.chords.copy(pinnedInPortrait = true))
        compose.waitForIdle()
        assertEquals(12 to 5, scrollState.firstVisibleItemIndex to scrollState.firstVisibleItemScrollOffset)
    }

    @Test
    fun aPlaceIsTheSameLinesWithAndWithoutPinnedChords() {
        state = loaded.copy(chords = loaded.chords.copy(pinnedInPortrait = true))
        open(TabPlace(item = 12, offsetPx = 5))
        assertEquals(12 to 5, scrollState.firstVisibleItemIndex to scrollState.firstVisibleItemScrollOffset)
        assertEquals(0, continued)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun thePlayButtonIsBesideThePinnedChordsInLandscape() {
        open()
        val button = compose.onNodeWithContentDescription("Play", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val chord = compose.onAllNodes(hasText("Am") and hasClickAction() and hasContentDescription("String", substring = true))[0].getUnclippedBoundsInRoot()
        assertTrue("button to ${button.right}, chords from ${chord.left}", button.right <= chord.left)
    }

    @Test
    fun theHeaderFitsWithLargeText() {
        open(fontScale = 2f)
        val up = compose.onNodeWithContentDescription("Transpose up", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(24.dp, up.right - up.left)
        // one line each
        for (text in listOf("Simplify", "Version 2")) {
            val bounds = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$text is ${bounds.bottom - bounds.top} tall", bounds.bottom - bounds.top < 60.dp)
        }
        assertTrue("up to ${up.right}", up.right <= 411.dp)
    }

    @Test
    @Config(qualifiers = "w384dp-h832dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theHeadersControlsFitOnOneRowWhileChordsAreSimplified() {
        for (level in 0 until ChordProfile.ORIGINAL_LEVEL) {
            state = loaded.copy(chords = loaded.chords.copy(simplify = SimplifyChordsUiState(level = level)))
            if (level == 0) open() else compose.waitForIdle()
            val simplify = compose.onNode(hasContentDescription("Simplify chords", substring = true), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val version = compose.onNode(hasText("Version 2") and hasClickAction()).getUnclippedBoundsInRoot()
            assertTrue("level $level: $simplify, $version", simplify.right < version.left && version.top < simplify.bottom && simplify.top < version.bottom)
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun theHeadersControlsFitOnOneRow() {
        open()
        val down = compose.onNodeWithContentDescription("Transpose down").getUnclippedBoundsInRoot()
        val simplify = compose.onNodeWithText("Simplify", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val version = compose.onNode(hasText("Version 2") and hasClickAction()).getUnclippedBoundsInRoot()
        assertTrue("$down, $simplify, $version", down.right < simplify.left && simplify.right < version.left)
        assertTrue("$down beside $version", version.top < down.bottom && down.top < version.bottom)
        assertTrue("the version is at the right edge: $version", version.right > 330.dp)
    }

    /** The state with [count] tags on the tab */
    private fun tagged(count: Int) = loaded.copy(tagChecklist = TagChecklistUiState(List(count) { SongTag(it, "Campfire $it", dateCreated = 0) }, withAll = List(count) { it }.toSet()))

    /** The middle of a control, down the screen */
    private val DpRect.middle get() = (top + bottom) / 2

    @Test
    @Config(qualifiers = "w320dp-h700dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aVersionMenuWithoutRoomBesideTheControlsSharesTheChipsRow() {
        state = tagged(0)
        open(fontScale = 1.3f)
        fun version() = compose.onNode(hasText("Version 2") and hasClickAction()).getUnclippedBoundsInRoot()
        fun tag(i: Int) = compose.onNode(hasText("Campfire $i") and hasClickAction()).getUnclippedBoundsInRoot()
        val down = compose.onNodeWithContentDescription("Transpose down").getUnclippedBoundsInRoot()
        val addTag = chip("Add tag").getUnclippedBoundsInRoot()
        assertTrue("$down above ${version()}", down.bottom <= version().top)
        assertEquals(version().middle.value, addTag.middle.value, 1f)
        assertTrue("the version is at the right edge: ${version()}", version().right > 300.dp && addTag.right < version().left)

        // the tags that don't fit beside it have all of the next row
        state = tagged(6)
        compose.waitForIdle()
        assertEquals(version().middle.value, tag(0).middle.value, 1f)
        val nextRow = (1..5).map(::tag).filter { it.top >= version().bottom }.groupBy { it.top }.values.first()
        assertTrue("$nextRow under ${version()}", nextRow.maxOf { it.right } > version().left)
    }

    @Test
    fun aVersionMenuBesideTheControlsLeavesTheChipsTheirRow() {
        state = tagged(1)
        open()
        val version = compose.onNode(hasText("Version 2") and hasClickAction()).getUnclippedBoundsInRoot()
        assertTrue(compose.onNode(hasText("Campfire 0") and hasClickAction()).getUnclippedBoundsInRoot().top >= version.bottom)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aNoteTakesOneLineAtTheTabsMargins() {
        state = signedIn("Capo 2")
        open()
        val note = compose.onNode(hasText("Capo 2") and hasClickAction()).assert(hasContentDescription("Your note"))
        val bounds = note.getUnclippedBoundsInRoot()
        assertEquals(chip("Add tag").getUnclippedBoundsInRoot().left.value, bounds.left.value, 1f)
        assertEquals(compose.onNode(hasText("Version 2") and hasClickAction()).getUnclippedBoundsInRoot().right.value, bounds.right.value, 1f)
        assertTrue("$bounds, ${compose.onNodeWithText("Capo 2", useUnmergedTree = true).getUnclippedBoundsInRoot()}", bounds.bottom - bounds.top < 48.dp)
        assertEquals("Edit note", note.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
    }

    @Test
    fun theHeaderLeavesMostOfTheScreenToTheMusic() {
        open()
        compose.onNodeWithText("Intermediate · Capo 2 · Key: G · E A D G B E").assertIsDisplayed()
        assertTrue("music from ${musicTop()}", musicTop() < 260.dp)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun theMusicStartsHalfwayDownInLandscape() {
        open()
        assertTrue("music from ${musicTop()}", musicTop() < 225.dp)
    }

    /** Where the first verse starts */
    private fun musicTop() = compose.onNodeWithText("[Verse 1]", substring = true).getUnclippedBoundsInRoot().top

    @Test
    fun transposingDoesntMoveItsButtons() {
        open()
        fun up() = compose.onNodeWithContentDescription("Transpose up", useUnmergedTree = true).getUnclippedBoundsInRoot()
        compose.onNodeWithContentDescription("Reset transposition").assertDoesNotExist()
        val before = up()

        state = state.copy(transpose = 1)
        compose.waitForIdle()

        assertEquals(before, up())
        compose.onNodeWithContentDescription("Reset transposition").assertIsDisplayed()
    }

    @Test
    fun theVersionMenuMarksTheTabShownAndSaysWhatSetsVersionsApart() {
        state = loaded.copy(versionGroups = listOf(VersionGroup(NewTabKind.Chords, listOf(
            Tab("9", version = 1, votes = 30, rating = 4.6, tonalityName = "Em", difficulty = "novice", versionDescription = "\n Easier chords \nSee the video"),
            Tab("1", version = 2, votes = 20, rating = 4.5, capo = 2, versionDescription = "As on the record"),
        )), VersionGroup(NewTabKind.BassTabs, listOf(Tab("5", type = "Bass Tabs", version = 7)))), versionMarks = mapOf("1" to VersionMarks(isOwn = true, isFavorite = true, inPlaylist = true)))
        open()

        compose.onNode(hasText("Version 2") and hasClickAction()).performClick()

        // not the capo or key, which transposing changes
        compose.onNode(hasText("Novice · Easier chords") and hasText("4.6") and hasText("(30)")).assertIsNotSelected()
        compose.onNode(hasText("Novice · As on the record") and hasText("4.5") and hasClickAction()).assertIsSelected()
        for (mark in listOf("You wrote this", "In Favorites", "In a playlist")) {
            compose.onNodeWithContentDescription(mark, useUnmergedTree = true).assertIsDisplayed()
        }

        // the kind shown can be closed, and the others opened
        compose.onNodeWithText("Version 7").assertDoesNotExist()
        compose.onNodeWithText("Chords (2)").performClick()
        compose.onNode(hasText("As on the record", substring = true)).assertDoesNotExist()
        compose.onNodeWithText("Bass tabs (1)").performClick()
        compose.onNodeWithText("Version 7").assertIsDisplayed()
    }

    @Test
    fun theVersionMenuMarksTheUsersDrafts() {
        state = loaded.copy(drafts = listOf(DraftSummary("fix:1", songId = "1", songName = "Wonderwall", artistName = "Oasis", firstLine = "Today is gonna be", editedAt = null)))
        open()

        compose.onNode(hasText("Version", substring = true) and hasClickAction()).performClick()

        compose.onNode(hasText("Draft · Fix to a tab") and hasText("Today is gonna be") and hasClickAction()).assertIsDisplayed().performClick()
        compose.onNodeWithText("Draft · Fix to a tab").assertDoesNotExist()
    }

    /** The state for someone signed in, with [note] on the tab */
    private fun signedIn(note: String? = null) = loaded.copy(noteState = NoteState.Loaded, myNote = note)

    /** The chip or button screen readers call [description] */
    private fun chip(description: String) = compose.onNode(hasContentDescription(description) and hasClickAction())

    /** The box the note is written in */
    private fun noteBox() = compose.onNode(hasSetTextAction())

    @Test
    fun theNoteChipIsAlwaysBesideTheTagChip() {
        for (count in 0..14) {
            state = signedIn().copy(tagChecklist = TagChecklistUiState(
                List(count) { SongTag(it, "Campfire $it", dateCreated = 0) }, withAll = List(count) { it }.toSet(),
            ))
            if (count == 0) open() else compose.waitForIdle()
            val tag = chip("Add tag").getUnclippedBoundsInRoot()
            val note = chip("Add note").getUnclippedBoundsInRoot()
            assertEquals("with $count tags", tag.top, note.top)
            assertTrue("with $count tags: $tag, $note", note.left > tag.right && note.left - tag.right < 8.dp)
        }
    }

    @Test
    fun theTagsAreButtonsToChangeThem() {
        state = loaded.copy(tagChecklist = TagChecklistUiState(listOf(SongTag(1, "Campfire", dateCreated = 0)), withAll = setOf(1)))
        open()
        val tag = compose.onNode(hasText("Campfire") and hasClickAction()).assertIsDisplayed().fetchSemanticsNode()
        assertEquals("Change tags", tag.config[SemanticsActions.OnClick].label)
    }

    @Test
    fun theNoteChipIsOnlyThereToAddANote() {
        state = signedIn().copy(noteState = NoteState.Loading)
        open()
        chip("Add tag").assertIsDisplayed()
        chip("Add note").assertDoesNotExist()

        state = signedIn("Capo 2 with Sam")
        compose.waitForIdle()
        chip("Add note").assertDoesNotExist()
        compose.onNodeWithText("Capo 2 with Sam").assertIsDisplayed()
    }

    @Test
    fun theNoteThatIsStillOnThisDeviceIsShownToo() {
        state = signedIn("Capo 2 with Sam").copy(leftoverNote = "Skip the bridge")
        open()
        compose.onNodeWithText("Capo 2 with Sam").assertIsDisplayed()
        compose.onNodeWithText("Skip the bridge").assertIsDisplayed()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(1, leftoverDeletes)
    }

    @Test
    fun aNoteThatDidntLoadCanBeTriedAgain() {
        state = signedIn().copy(noteState = NoteState.Failed)
        open()
        chip("Add note").assertDoesNotExist()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, noteRetries)
    }

    @Test
    fun theNoteChipExpandsToABoxThatSavesTheNote() {
        state = signedIn()
        open()
        chip("Add note").performClick()
        chip("Add note").assertDoesNotExist()
        noteBox().assertIsFocused().performTextInput("Capo 2")
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf("Capo 2"), savedNotes)
        noteBox().assertDoesNotExist()
        compose.onNodeWithText("Capo 2").assertIsDisplayed()
    }

    @Test
    fun autoscrollStopsAndItsButtonMakesRoomWhileANoteIsWritten() {
        state = signedIn()
        open()
        compose.onNodeWithContentDescription("Play", useUnmergedTree = true).assertExists()
        chip("Add note").performClick()
        compose.onNodeWithContentDescription("Play", useUnmergedTree = true).assertDoesNotExist()
        assertEquals("already paused", 0, autoscrollToggles)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Play", useUnmergedTree = true).assertExists()

        state = signedIn().copy(autoscroll = AutoscrollUiState(paused = false, sliderPosition = 0f))
        compose.waitForIdle()
        chip("Add note").performClick()
        noteBox().assertIsFocused()
        assertEquals(1, autoscrollToggles)
    }

    @Test
    fun aNoteIsChangedAndDeletedInItsPlace() {
        state = signedIn("Capo 2")
        open()
        compose.onNodeWithText("Capo 2").performClick()
        noteBox().performTextInput(" with Sam")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<String>(), savedNotes)

        compose.onNodeWithText("Capo 2").performClick()
        noteBox().performTextInput(" with Sam")
        compose.onNodeWithText("Save").performClick()

        compose.onNodeWithText("Capo 2 with Sam").performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(listOf("Capo 2 with Sam", ""), savedNotes)
        chip("Add note").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theNoteBoxsButtonsLeaveLittleRoomAboveTheMusicAndAreBigEnoughToTap() {
        state = signedIn("Capo 2")
        open()
        compose.onNodeWithText("Capo 2").performClick()
        val box = noteBox().getUnclippedBoundsInRoot()
        for (action in listOf("Delete", "Cancel", "Save")) {
            val button = compose.onNode(hasText(action) and hasClickAction())
            val bounds = button.getUnclippedBoundsInRoot()
            assertTrue("$action: $bounds under $box", bounds.top >= box.bottom && bounds.bottom - box.bottom <= 36.dp)
            val touch = button.fetchSemanticsNode().touchBoundsInRoot
            assertTrue("$action: $touch", with(compose.density) { touch.width.toDp() >= 48.dp && touch.height.toDp() >= 48.dp })
        }
        val text = compose.onNodeWithText("Save", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$text, music from ${musicTop()}", musicTop() - text.bottom < 32.dp)
    }

    @Test
    fun aNoteBeingWrittenOutlivesTheActivity() {
        state = signedIn()
        val restoration = StateRestorationTester(compose)
        restoration.setContent { AppTheme { TabScreen(state = state) } }
        chip("Add note").performClick()
        noteBox().performTextInput("Capo 2")

        restoration.emulateSavedInstanceStateRestore()

        noteBox().assertTextContains("Capo 2")
        compose.onNodeWithText("Save").assertIsDisplayed()
    }

    @Test
    fun openingASectionOfTheVersionMenuClosesTheOther() {
        val tab = loaded.tab!!
        fun versions(kind: NewTabKind, ids: IntRange) = VersionGroup(kind, ids.map { tab.copy(tabId = "$it", version = it) })
        state = loaded.copy(versionGroups = listOf(versions(NewTabKind.Chords, 1..30), versions(NewTabKind.GuitarTabs, 41..42)))
        open()
        compose.onNode(hasText("Version", substring = true) and hasClickAction()).performClick()
        val chords = compose.onNode(hasText("Chords", substring = true) and hasText("30", substring = true) and hasClickAction())
        val guitar = compose.onNode(hasText("Guitar", substring = true) and hasClickAction())
        compose.onNode(hasText("Version 5") and hasClickAction()).assertExists()

        guitar.performScrollTo().performClick()

        guitar.assertIsDisplayed()
        compose.onNode(hasText("Version 41") and hasClickAction()).assertExists()
        compose.onNode(hasText("Version 5") and hasClickAction()).assertDoesNotExist()

        // the open one closes too
        guitar.performClick()
        compose.onNode(hasText("Version 41") and hasClickAction()).assertDoesNotExist()
        chords.assertIsDisplayed()
    }

    @Test
    fun aTabThatDidntLoadCanBeTriedAgain() {
        state = notLoaded(Message.TabLoadNoInternet)
        open()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, reloads)
        // there's nothing to share or export yet
        compose.onNodeWithContentDescription("Share").assertIsNotEnabled()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Export").assertIsNotEnabled()
    }

    @Test
    fun aPageTurnerMovesTheChordFollowed() {
        val sequence = ChordSequence.from(loaded.content)
        state = loaded.copy(
            autoscroll = AutoscrollUiState(paused = false, mode = AutoscrollMode.FollowChords, canFollowChords = true),
            pageTurnerMode = PageTurnerMode.PageDown,
            chordSequence = sequence,
            currentChord = sequence.events.first(),
        )
        // the microphone button pulses for as long as it listens, so the screen is never idle
        compose.mainClock.autoAdvance = false
        open(TabPlace(item = 2))
        compose.mainClock.advanceTimeBy(3_000)
        followPositions.clear()

        compose.runOnUiThread { HardwareKeyEvents.dispatch(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_DOWN)) }
        compose.mainClock.advanceTimeBy(3_000)

        assertTrue("moved to $followPositions", followPositions.isNotEmpty() && followPositions.last() > 5)
    }

    @Test
    fun aPageTurnerPressWithoutProIsReportedOnceAndNotConsumed() {
        state = loaded.copy(pageTurnerNeedsPro = true)
        open()
        fun press(keyCode: Int, repeat: Int = 0, meta: Int = 0) =
            compose.runOnUiThread { assertFalse(HardwareKeyEvents.dispatch(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, repeat, meta))) }
        press(KeyEvent.KEYCODE_PAGE_DOWN)
        // held down, a shortcut's key, and a key no page turner sends
        press(KeyEvent.KEYCODE_PAGE_DOWN, repeat = 1)
        press(KeyEvent.KEYCODE_DPAD_DOWN, meta = KeyEvent.META_SHIFT_ON or KeyEvent.META_CTRL_ON)
        press(KeyEvent.KEYCODE_A)
        assertEquals(1, pageTurnerNeedsPro)
    }

    /** Presses [keyCode] and returns whether the screen used it */
    private fun press(keyCode: Int): Boolean = compose.runOnIdle { HardwareKeyEvents.dispatch(KeyEvent(KeyEvent.ACTION_DOWN, keyCode)) }

    @Test
    fun aKeyboardScrollsWithPageDownWithoutPro() {
        state = loaded.copy(pageTurnerNeedsPro = true, pageTurnerMode = PageTurnerMode.Off)
        open()
        compose.runOnIdle { KeyboardFocus.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB)) }
        try {
            assertTrue(press(KeyEvent.KEYCODE_PAGE_DOWN))
            compose.waitForIdle()
            assertTrue(scrollState.firstVisibleItemIndex > 0)
            // the arrows and Space move around the controls
            assertFalse(press(KeyEvent.KEYCODE_DPAD_DOWN))
            assertFalse(press(KeyEvent.KEYCODE_SPACE))
            assertEquals(0, pageTurnerNeedsPro)
        } finally {
            KeyboardFocus.onTouch()
        }
    }

    @Test
    fun aControlThatWasTabbedToKeepsItsKeysFromThePageTurner() {
        state = loaded.copy(pageTurnerMode = PageTurnerMode.PageDown)
        open()
        try {
            compose.runOnIdle { KeyboardFocus.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB)) }
            // nothing has the focus, as after opening the tab from a list with Enter
            assertTrue(press(KeyEvent.KEYCODE_SPACE))
            KeyboardFocus.contentHasFocus = true
            assertFalse(press(KeyEvent.KEYCODE_SPACE))
            assertFalse(press(KeyEvent.KEYCODE_ENTER))
            assertFalse(press(KeyEvent.KEYCODE_DPAD_RIGHT))
        } finally {
            KeyboardFocus.contentHasFocus = false
            KeyboardFocus.onTouch()
        }
    }

    @Test
    fun thePageTurnerMessageOffersProAndTurningItOff() {
        fun message() = UserMessage(Message.PageTurnerProNeeded, action = UserMessage.Action.GetPro, secondaryAction = UserMessage.Action.TurnOffPageTurner)
        state = loaded.copy(userMessage = message())
        open()
        compose.onNodeWithText("Turn off").performClick()
        compose.waitForIdle()
        assertEquals(listOf(UserMessage.Action.TurnOffPageTurner), messageActions)
        assertNull(state.userMessage)
        assertEquals(0, openedAccount)

        state = state.copy(userMessage = message())
        compose.waitForIdle()
        compose.onNodeWithText("Get Pro").performClick()
        compose.waitForIdle()
        assertEquals(1, openedAccount)
        assertNull(state.userMessage)
    }

    @Test
    fun theHeartSaysWhetherTheTabIsAFavorite() {
        open()
        compose.onNode(hasContentDescription("Favorite") and isToggleable()).assertIsOff()
        state = loaded.copy(isFavorite = true)
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Favorite") and isToggleable()).assertIsOn()
    }

    @Test
    fun theSpeedSliderIsLabelled() {
        state = loaded.copy(autoscroll = AutoscrollUiState(paused = false, sliderPosition = 0f))
        compose.mainClock.autoAdvance = false
        open()
        compose.onNode(hasContentDescription("Autoscroll speed") and SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertIsDisplayed()
    }

    @Test
    fun aChordsShapeIsReadOut() {
        compose.setContent { AppTheme { ChordPager(title = "Am", chordVariations = listOf(am, am)) } }
        compose.onNodeWithContentDescription("String 6 not played; String 5 open; String 4, fret 2, finger 2; String 3, fret 2, finger 3; String 2, fret 1, finger 1; String 1 open")
            .assertIsDisplayed()
        compose.onNodeWithContentDescription("Shape 1 of 2").assertIsDisplayed()
    }

    @Test
    fun aPianoChordsNotesAreReadOut() {
        val bb = PianoChord.voicings("Bb")!!.first()
        compose.setContent { AppTheme { PianoKeyboard(voicing = bb, useFlats = true) } }
        compose.onNodeWithContentDescription("Keys: Bb, D, F").assertExists()
    }

    @Test
    fun theSimplifySheetsRowsToggleAndItsSliderIsNamed() {
        var customized: Boolean? = null
        var keepBass: Boolean? = null
        compose.setContent {
            AppTheme {
                SimplifyChordsSheet(
                    SimplifyChordsUiState(level = 1, customize = true, isPlus = true),
                    object : SimplifyChordsActions {
                        override fun onSimplifyCustomizeToggled(customize: Boolean) {
                            customized = customize
                        }

                        override fun onSimplifyKeepBassToggled(keep: Boolean) {
                            keepBass = keep
                        }
                    },
                    onNavigateToAccount = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNode(hasText("Customize") and isToggleable()).performClick()
        assertEquals(false, customized)
        compose.onNode(hasText("bass", substring = true, ignoreCase = true) and isToggleable()).performClick()
        assertTrue(keepBass != null)

        val slider = compose.onNode(hasContentDescription("Simplify chords")).fetchSemanticsNode()
        assertTrue(slider.config.getOrNull(SemanticsProperties.StateDescription).orEmpty().isNotEmpty())
    }
}
