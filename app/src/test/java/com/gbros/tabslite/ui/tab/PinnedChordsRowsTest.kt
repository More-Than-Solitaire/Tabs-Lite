package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Dragging the handle under the pinned chords in portrait, which makes them more or fewer rows tall */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port")
class PinnedChordsRowsTest {
    /** Shows the pinned chords */
    @get:Rule
    val compose = createComposeRule()

    /** The saved height, as the settings would keep it */
    private var saved by mutableStateOf<Int?>(null)
    /** Every height saved, in rows, oldest first */
    private val saves = mutableListOf<Int>()
    /** How many times the chords were dragged shut, unpinning them */
    private var unpins = 0

    /** The chords shown unless a test picks others */
    private val sixChords = listOf("C", "D", "E", "F", "G", "A")

    /** Shows the pinned piano [chords] across the top, at most [maxHeight] tall */
    private fun show(maxHeight: Dp = 445.dp, chords: List<String> = sixChords) {
        compose.setContent {
            AppTheme {
                PinnedChords(
                    chords = emptyList(),
                    pianoChords = chords.mapNotNull { PianoChord.voicings(it)?.firstOrNull() },
                    instrument = Instrument.Piano,
                    chosenRows = saved,
                    maxHeight = maxHeight,
                    onRowsChange = {
                        saves += it
                        saved = it
                    },
                    onUnpin = { unpins++ },
                )
            }
        }
    }

    /** The drag handle under the pinned chords */
    private fun handle() = compose.onNodeWithContentDescription("Height of the pinned chords")

    /** Drags the handle up or down in small steps, as a finger does; down (positive) makes the chords taller */
    private fun drag(distance: Dp) = handle().performTouchInput {
        down(center)
        repeat(20) { moveBy(Offset(0f, distance.toPx() / 20)) }
        up()
    }

    /** How many rows the chords are in */
    private fun rows(chords: List<String> = sixChords): Int =
        chords.map { compose.onNodeWithText(it).getUnclippedBoundsInRoot().top }.distinct().size

    @Test
    fun theChordsStartInOneRow() {
        show()
        handle().assertIsDisplayed()
        assertEquals(1, rows())
    }

    @Test
    fun draggingDownSnapsToWholeRowsAndSavesThem() {
        show()
        drag(120.dp)
        assertEquals(2, rows())
        assertEquals(listOf(2), saves)
    }

    @Test
    fun aShortDragChangesNothing() {
        show()
        drag(20.dp)
        assertEquals(1, rows())
        assertEquals(emptyList<Int>(), saves)
    }

    @Test
    fun theTabKeepsItsHalfOfTheScreen() {
        show(maxHeight = 240.dp)
        drag(800.dp)
        assertEquals(2, rows())
        assertEquals(listOf(2), saves)
    }

    @Test
    fun draggingUpPastTheFirstRowUnpinsThem() {
        show()
        drag((-120).dp)
        assertEquals(1, unpins)
        assertEquals(emptyList<Int>(), saves)
    }

    @Test
    fun draggingUpMakesThemShorter() {
        saved = 3
        show()
        assertEquals(3, rows())
        drag((-100).dp)
        assertEquals(2, rows())
        assertEquals(listOf(2), saves)
    }

    @Test
    fun screenReadersCanChangeTheHeight() {
        show()
        handle().performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        assertEquals(3, rows())
        assertEquals(listOf(3), saves)
    }
}
