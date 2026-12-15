package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FollowChordsScrollTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = List(BLOCKS) { i ->
        ChordEvent(index = i, blockIndex = i, charOffset = 0, name = "C", root = 0, bass = null, pitchClasses = setOf(0, 4, 7))
    }
    private val sequence = ChordSequence(events, emptyList())

    private var following by mutableStateOf(true)
    private var currentChord by mutableStateOf<ChordEvent?>(events[0])
    private val scrollState = LazyListState()

    private var headerItems by mutableStateOf(0)
    private val followPositions = mutableListOf<Pair<Int, Int>>() // reported, and the block really at the reading line

    private fun blockAtReadingLine(): Int {
        val layout = scrollState.layoutInfo
        val line = (layout.viewportEndOffset - layout.viewportStartOffset) * 0.3f
        return layout.visibleItemsInfo.first { it.offset + it.size > line }.index - headerItems
    }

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
            FollowChordsScroll(
                scrollState = scrollState,
                following = following,
                currentChord = currentChord,
                sequence = sequence,
                firstBlockItemIndex = headerItems,
                stickyHeaderItemIndex = null,
                position = position,
                onFollowPositionSet = { followPositions += it to blockAtReadingLine() },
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
        const val BLOCKS = 60
    }
}
