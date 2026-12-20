package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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

/** Dragging the edge of the pinned chords in landscape, which makes them more or fewer chords wide */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w891dp-h411dp-land")
class ChordRailTest {
    /** Shows the pinned chords */
    @get:Rule
    val compose = createComposeRule()

    /** The saved width, as the settings would keep it */
    private var saved by mutableStateOf<Int?>(null)
    /** Every width saved, in chords, oldest first */
    private val saves = mutableListOf<Int>()
    /** How many times the chords were dragged shut, unpinning them */
    private var unpins = 0

    /** Shows the pinned piano [chords] at the right of the screen, at most [maxWidth] wide */
    private fun show(maxWidth: Dp = 445.dp, chords: List<String> = listOf("C", "D", "E", "F", "G", "A")) {
        compose.setContent {
            AppTheme {
                Row(Modifier.fillMaxSize()) {
                    Spacer(Modifier.weight(1f))
                    ChordRail(
                        chords = emptyList(),
                        pianoChords = chords.mapNotNull { PianoChord.voicings(it)?.firstOrNull() },
                        instrument = Instrument.Piano,
                        chosenColumns = saved,
                        maxWidth = maxWidth,
                        onColumnsChange = {
                            saves += it
                            saved = it
                        },
                        onUnpin = { unpins++ },
                    )
                }
            }
        }
    }

    /** The drag handle on the pinned chords' edge */
    private fun handle() = compose.onNodeWithContentDescription("Width of the pinned chords")

    /** Drags the handle sideways in small steps, as a finger does; left (negative) makes the chords wider */
    private fun drag(distance: Dp) = handle().performTouchInput {
        // the handle moves along with the edge, so each step is from where the finger is on the screen
        down(center)
        repeat(20) { moveBy(Offset(distance.toPx() / 20, 0f)) }
        up()
    }

    /** How many of the chords are on the first row */
    private fun columns(chords: List<String> = listOf("C", "D", "E", "F", "G", "A")): Int {
        val tops = chords.map { compose.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        return tops.count { it == tops.first() }
    }

    @Test
    fun aPhoneStartsOneChordWide() {
        show()
        handle().assertIsDisplayed()
        assertEquals(1, columns())
    }

    @Test
    fun draggingSnapsToWholeChordsAndSavesThem() {
        show()
        // a chord and the space beside it are 122dp
        drag((-150).dp)
        assertEquals(2, columns())
        assertEquals(listOf(2), saves)
    }

    @Test
    fun aShortDragChangesNothing() {
        show()
        drag((-40).dp)
        assertEquals(1, columns())
        assertEquals(emptyList<Int>(), saves)
    }

    @Test
    fun theTabKeepsItsHalfOfTheScreen() {
        show()
        drag((-800).dp)
        assertEquals(3, columns())
        assertEquals(listOf(3), saves)
    }

    @Test
    fun aSavedWidthThatDoesNotFitIsShownNarrower() {
        saved = 3
        show(maxWidth = 270.dp)
        assertEquals(2, columns())
        assertEquals(emptyList<Int>(), saves)
    }

    @Test
    fun draggingInwardsMakesItNarrower() {
        saved = 3
        show()
        drag(150.dp)
        assertEquals(2, columns())
        assertEquals(listOf(2), saves)
    }

    @Test
    fun draggingPastTheLastChordUnpinsThem() {
        // dragged shut, in landscape or portrait, unpins the chords rather than leaving one (ANDROID-71)
        saved = 2
        show()
        drag(300.dp)
        assertEquals(1, unpins)
        assertEquals(emptyList<Int>(), saves)
    }

    @Test
    fun oneChordWideCanStillBeDraggedShut() {
        show(chords = listOf("C"))
        drag(30.dp)
        assertEquals("a short drag keeps them pinned", 0, unpins)
        drag(100.dp)
        assertEquals(1, unpins)
    }

    @Test
    fun screenReadersCanChangeTheWidth() {
        show()
        handle().performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        assertEquals(2, columns())
        assertEquals(listOf(2), saves)
    }
}
