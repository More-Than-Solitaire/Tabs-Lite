package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.chord.ChordEvent
import com.gbros.tabslite.data.chord.ChordSequence
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [FollowChordsScroll] scrolling a list of blocks to the chord being played, and reporting where the user scrolled */
@RunWith(RobolectricTestRunner::class)
class FollowChordsScrollTest {
    /** Shows the list */
    @get:Rule
    val compose = createComposeRule()

    /** One C chord at the start of each block */
    private val events = List(BLOCKS) { i ->
        ChordEvent(index = i, blockIndex = i, charOffset = 0, name = "C", root = 0, bass = null, pitchClasses = setOf(0, 4, 7))
    }

    /** The chords followed, [events] */
    private val sequence = ChordSequence(events, emptyList())

    /** Whether chord following is on */
    private var following by mutableStateOf(true)

    /** The chord being played, which the list follows */
    private var currentChord by mutableStateOf<ChordEvent?>(events[0])

    /** The list's scroll position */
    private val scrollState = LazyListState()

    /** How many items [FollowChordsScroll] is told come before the first block, as pinned chords add on the tab screen */
    private var headerItems by mutableStateOf(0)

    /** Presses of a page turner, in pixels to scroll */
    private val scrolls = MutableSharedFlow<Float>(extraBufferCapacity = 4)

    /** Each follow position reported, with the block really at the reading line */
    private val followPositions = mutableListOf<Pair<Int, Int>>()

    /** Each last chord on screen reported */
    private val lastVisible = mutableListOf<Int?>()

    /** Each first visible item the list showed, in order */
    private val firstVisibleSeen = mutableListOf<Int>()

    /** The block at the reading line, 30% of the way down the list */
    private fun blockAtReadingLine(): Int {
        val layout = scrollState.layoutInfo
        val line = (layout.viewportEndOffset - layout.viewportStartOffset) * 0.3f
        return layout.visibleItemsInfo.first { it.offset + it.size > line }.index - headerItems
    }

    /** Shows a list of [events]' blocks, 100 dp each, with [FollowChordsScroll] on it */
    private fun setContent() {
        val position = FollowedChordPosition()
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = scrollState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tab")
                        .onGloballyPositioned { position.listTop = it.positionInWindow().y },
                ) {
                    items(events) { event ->
                        // stands in for the ChordButton of the chord being played
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .onGloballyPositioned {
                                    if (event == currentChord) position.chord = event to it.positionInWindow().y
                                },
                        )
                    }
                }
            }
            LaunchedEffect(Unit) {
                snapshotFlow { scrollState.firstVisibleItemIndex }.collect { firstVisibleSeen += it }
            }
            FollowChordsScroll(
                scrollState = scrollState,
                following = following,
                currentChord = currentChord,
                sequence = sequence,
                firstBlockItemIndex = headerItems,
                stickyHeaderItemIndex = null,
                position = position,
                onFollowPositionSet = { followPositions += it to blockAtReadingLine() },
                onLastVisibleChanged = { lastVisible += it },
                scrolls = scrolls,
            )
        }
    }

    @Test
    fun followsTheChordBeingPlayed() {
        setContent()
        compose.waitForIdle()

        currentChord = events[30]
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()

        assertTrue("first visible item ${scrollState.firstVisibleItemIndex}", scrollState.firstVisibleItemIndex in 25..30)
    }

    @Test
    fun showsTheBlocksInBetweenOnTheWayToAFarChord() {
        setContent()
        compose.waitForIdle()

        firstVisibleSeen.clear()
        currentChord = events[30]
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        // the player can see where the tab went
        assertTrue("passed through $firstVisibleSeen", firstVisibleSeen.count { it in 1..24 } >= 5)
        assertTrue("first visible item ${scrollState.firstVisibleItemIndex}", scrollState.firstVisibleItemIndex in 25..30)
    }

    @Test
    fun reportsTheLastChordWhollyOnScreen() {
        setContent()
        compose.waitForIdle()

        val layout = scrollState.layoutInfo
        val lastWhole = layout.visibleItemsInfo.last { it.offset + it.size <= layout.viewportEndOffset }.index
        assertEquals(lastWhole, lastVisible.last())

        currentChord = events[30]
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        assertTrue("reported ${lastVisible.last()}", lastVisible.last()!! >= 30)
    }

    @Test
    fun followsAgainAfterPausingWhileTheUserWasScrolling() {
        setContent()
        compose.waitForIdle()

        // the user drags the tab, then pauses following before it has settled
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("tab").performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(200)
        following = false
        compose.mainClock.advanceTimeBy(100)

        // and resumes it later
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        following = true
        compose.waitForIdle()

        currentChord = events[30]
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()

        assertTrue("first visible item ${scrollState.firstVisibleItemIndex}", scrollState.firstVisibleItemIndex in 25..30)
    }

    @Test
    fun aDragThatMovesTheReadingLineToAnotherLineMovesThePosition() {
        setContent()
        compose.waitForIdle()
        followPositions.clear()

        // a nudge too small to bring another line to the reading line
        compose.onNodeWithTag("tab").performTouchInput { swipeUp(startY = centerY, endY = centerY - 10f, durationMillis = 500) }
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        assertTrue("reported $followPositions", followPositions.isEmpty())

        // a drag that brings the next line to the reading line, with the chord being played still on screen (ANDROID-7G)
        val playingShown = { scrollState.layoutInfo.visibleItemsInfo.any { it.index == 0 } }
        compose.onNodeWithTag("tab").performTouchInput { swipeUp(startY = centerY, endY = centerY - 90f, durationMillis = 500) }
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        assertTrue("nothing reported", followPositions.isNotEmpty())
        assertTrue("the drag hid the chord being played", playingShown())
        followPositions.forEach { (reported, expected) -> assertEquals("reported $followPositions", expected, reported) }
    }

    @Test
    fun aPageTurnerMovesThePositionFollowedRatherThanBeingScrolledBack() {
        setContent()
        compose.waitForIdle()
        followPositions.clear()
        val page = with(compose.density) { 500.dp.toPx() }

        // a second press before the first has finished moving goes two pages in all
        compose.mainClock.autoAdvance = false
        scrolls.tryEmit(page)
        compose.mainClock.advanceTimeBy(200)
        scrolls.tryEmit(page)
        compose.mainClock.advanceTimeBy(3_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        assertEquals("reported $followPositions", 1, followPositions.size)
        val (reported, expected) = followPositions.single()
        assertEquals(expected, reported)
        assertTrue("at $reported", reported in 10..13)

        // the next chord is followed from there
        currentChord = events[reported + 1]
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        assertTrue("first visible item ${scrollState.firstVisibleItemIndex}", scrollState.firstVisibleItemIndex in 9..14)
    }

    @Test
    fun usesTheCurrentItemIndexesAfterTheListShifts() {
        setContent()
        compose.waitForIdle()

        // pinning chords adds an item before the tab's blocks, shifting every block's index
        headerItems = 1
        compose.waitForIdle()
        followPositions.clear()

        compose.onNodeWithTag("tab").performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()

        assertTrue("nothing reported", followPositions.isNotEmpty())
        followPositions.forEach { (reported, expected) -> assertEquals("reported $followPositions", expected, reported) }
    }

    private companion object {
        /** How many blocks the list has */
        const val BLOCKS = 60
    }
}
