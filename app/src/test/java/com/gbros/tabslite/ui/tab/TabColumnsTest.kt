package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The tab screen with the song in columns, on a phone in landscape */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w891dp-h411dp-land")
class TabColumnsTest {
    /** Shows the tab screen */
    @get:Rule
    val compose = createComposeRule()

    /** Forty lines of lyrics, each with a chord of its own */
    private val content = TabContent((1..40).joinToString("\n") { "[tab]{ch:${chord(it)}}line $it[/tab]" }).contentBlocks

    /** What the screen shows */
    private var state by mutableStateOf(
        TabUiState(
            loadingState = LoadingState.Success,
            tab = Tab("1", songName = "Creep", artistName = "Radiohead", version = 2),
            content = content,
            fontSizeSp = 16f,
            songColumns = SongColumns.Two,
            chords = TabChordsUiState(pinnedInLandscape = false),
        )
    )

    /** How far the tab is scrolled */
    private val scrollState = LazyListState()

    /** The chords tapped */
    private val tapped = mutableListOf<String>()

    /** The chord over line [line], which differs from its neighbors' */
    private fun chord(line: Int) = listOf("A", "B", "C", "D", "E", "F", "G")[line / 7] + listOf("", "m", "7", "m7", "sus4", "dim", "6")[line % 7]

    /** Shows the screen */
    private fun open() {
        compose.setContent {
            AppTheme { TabScreen(state = state, scrollState = scrollState, chordActions = TabChordActions(onChordClick = { chord, _ -> tapped += chord })) }
        }
        compose.waitForIdle()
    }

    /** The lyrics of line [line], which are laid out */
    private fun line(line: Int): SemanticsNodeInteraction = compose.onNodeWithText("line $line")

    /** Whether line [line] is in the second column */
    private fun inSecondColumn(line: Int) = line(line).getUnclippedBoundsInRoot().left > 400.dp

    /** The first line in the second column */
    private fun firstInSecondColumn() = (1..40).first { inSecondColumn(it) }

    @Test
    fun theSecondColumnCarriesOnWhereTheFirstEnds() {
        open()
        val first = firstInSecondColumn()

        assertTrue("the first column has some lines, below the title", first > 2)
        assertTrue(line(first).getUnclippedBoundsInRoot().top < 100.dp)
        assertTrue(line(first - 1).getUnclippedBoundsInRoot().bottom > 300.dp)
        assertEquals(line(1).getUnclippedBoundsInRoot().left, line(2).getUnclippedBoundsInRoot().left)
    }

    @Test
    fun chordsInTheSecondColumnCanBeTapped() {
        open()
        val line = firstInSecondColumn() + 2
        compose.onNodeWithText(chord(line)).performClick()
        assertEquals(listOf(chord(line)), tapped)
    }

    @Test
    fun aTappedChordsPanelLeavesTheSongInColumns() {
        open()
        val line = firstInSecondColumn()
        state = state.copy(chordDetails = ChordDetailsUiState("Am"))
        compose.waitForIdle()

        assertTrue(inSecondColumn(line))
        assertEquals(0, scrollState.firstVisibleItemIndex)
    }

    @Test
    fun theSecondColumnScrollsTheTabAndLinesMoveOnToTheFirst() {
        open()
        val line = firstInSecondColumn()
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) }
        compose.waitForIdle()

        assertTrue(scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 0)
        assertFalse(inSecondColumn(line))
    }

    @Test
    fun theTabEndsAtTheEndOfTheLastColumn() {
        open()
        compose.runOnIdle { runBlocking { scrollState.scrollToItem(41) } }
        compose.waitForIdle()

        assertFalse(scrollState.canScrollForward)
        assertTrue(inSecondColumn(40))
        assertTrue(line(40).getUnclippedBoundsInRoot().bottom < 411.dp)
    }

    @Test
    fun aVerseCutByTheEndOfAColumnCanBeTappedInBoth() {
        // one block of lines that have to stay lined up, taller than the screen
        state = state.copy(content = TabContent("[tab]" + (1..20).joinToString("\n") { "{ch:${chord(it)}}line $it" } + "[/tab]").contentBlocks)
        open()

        // both copies are of all of it, so each chord is twice, and one of them is on the screen
        for (line in listOf(2, 10)) {
            val shown = compose.onAllNodes(hasText(chord(line))).fetchSemanticsNodes()
                .map { it.positionInRoot + Offset(it.size.width / 2f, it.size.height / 2f) }
                .single { it.y > 0 && it.y < compose.onRoot().fetchSemanticsNode().size.height - 60 }
            compose.onRoot().performTouchInput { click(shown) }
        }
        assertEquals(listOf(chord(2), chord(10)), tapped)
    }

    @Test
    fun theTabIsInOneColumnWhenItsTextIsTooBigForTwo() {
        state = state.copy(songColumns = SongColumns.Auto, fontSizeSp = 30f)
        open()
        assertEquals(compose.onRoot().fetchSemanticsNode().size.height, scrollState.layoutInfo.viewportSize.height)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun aPhoneInPortraitHasOneColumn() {
        state = state.copy(songColumns = SongColumns.Three)
        open()
        assertEquals(scrollState.layoutInfo.viewportSize.height, compose.onRoot().fetchSemanticsNode().size.height)
        assertEquals(line(1).getUnclippedBoundsInRoot().left, line(10).getUnclippedBoundsInRoot().left)
    }

    @Test
    fun theChordBeingPlayedMovesToTheFirstColumn() = assertFollowed()

    @Test
    fun theLyricsOfTheChordBeingPlayedMoveToTheFirstColumnWhenChordsAreHidden() {
        state = state.copy(viewMode = TabViewMode.LyricsOnly, content = TabViewMode.LyricsOnly.blocks(content, state.chords.chordNotation))
        assertFollowed()
    }

    /** Plays a chord that starts out in the second column or below it, and checks it's scrolled to where it's read in the first */
    private fun assertFollowed() {
        val sequence = ChordSequence.from(content)
        val line = 20
        state = state.copy(
            autoscroll = AutoscrollUiState(paused = false, mode = AutoscrollMode.FollowChords, canFollowChords = true),
            chordSequence = sequence,
            currentChord = sequence.events[1],
        )
        open()
        // first a chord that's in the second column already, whose place on the screen isn't its place in the list
        val inSecond = firstInSecondColumn() + 1
        state = state.copy(currentChord = sequence.events[inSecond - 1])
        compose.waitForIdle()
        assertFalse(inSecondColumn(inSecond))
        state = state.copy(currentChord = sequence.events[line - 1])
        compose.waitForIdle()

        val bounds = line(line).getUnclippedBoundsInRoot()
        assertFalse(inSecondColumn(line))
        assertTrue("$bounds should be about a third of the way down", bounds.top > 80.dp && bounds.bottom < 230.dp)
    }
}
