package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.KeyCalculator
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The key calculator's sheet */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeyCalculatorSheetTest {
    /** Shows the calculator */
    @get:Rule
    val compose = createComposeRule()

    /** Shows the calculator for a tab with these [chords] */
    private fun show(chords: String, key: String, capo: Int = 0, transpose: Int = 0) {
        val content = if (chords.isEmpty()) "la la" else chords.split(' ').joinToString(" ") { "{ch:$it}" }
        compose.setContent {
            var steps by remember { mutableIntStateOf(transpose) }
            val calculator = KeyCalculator.of(content, key, capo, steps, useFlats = true)!!
            AppTheme { KeyCalculatorContent(calculator, ChordNotation.English, onTransposeDown = { steps-- }, onTransposeUp = { steps++ }) }
        }
    }

    /** Checks that the results say the chords [played] and the key it [sounds] in */
    private fun assertResult(played: String, sounds: String) {
        compose.onNode(hasText("You play the chords of") and hasText(played) and hasText(sounds)).assertIsDisplayed()
    }

    @Test
    fun theCapoStartsAsTheTabsAndMovesTheKeyHeard() {
        show("G D Em C G", key = "A", capo = 2)
        assertResult("G major", "A major")
        compose.onNodeWithText("This is the tab's original key").assertIsDisplayed()
        compose.onNodeWithContentDescription("Raise capo").performClick()
        compose.onNodeWithText("Capo 3").assertIsDisplayed()
        assertResult("G major", "Bb major")
        compose.onNodeWithText("Capo 2 for original key").assertIsDisplayed()
        compose.onNodeWithText("The key on this tab looks wrong").assertDoesNotExist()
    }

    @Test
    fun transposingMovesBothKeysAndKeepsTheCapoTried() {
        show("Bb F Gm Eb Bb", key = "Bb")
        compose.onNodeWithContentDescription("Raise capo").performClick()
        compose.onNodeWithContentDescription("Transpose down").performClick()
        compose.onNodeWithText("-1").assertIsDisplayed()
        compose.onNodeWithText("Capo 1").assertIsDisplayed()
        assertResult("A major", "Bb major")
        compose.onNodeWithText("This is the tab's original key").assertIsDisplayed()
        compose.onNodeWithContentDescription("Transpose up").performClick()
        assertResult("Bb major", "B major")
    }

    @Test
    fun aKeyThatDoesNotMatchTheChordsIsPointedOut() {
        show("C G Am F C G F C", key = "A")
        compose.onNodeWithText("The key on this tab looks wrong").assertIsDisplayed()
        compose.onNodeWithText("The tab says A major, but its chords as written fit C major. The keys below come from the chords.").assertIsDisplayed()
        assertResult("C major", "C major")
        compose.onNodeWithContentDescription("Lower capo").assertIsNotEnabled()
    }

    @Test
    fun aTabWithoutAKeyOrWithoutChordsSaysSo() {
        show("G C G C", key = "")
        compose.onNode(hasText("Not given")).assertIsDisplayed()
        compose.onNodeWithText("With so few chords, the key is a guess.").assertIsDisplayed()
    }

    @Test
    fun aTabWithoutChordsUsesItsKey() {
        show("", key = "Em")
        compose.onNodeWithText("This tab has no chords to check its key against.").assertIsDisplayed()
        assertResult("E minor", "E minor")
        compose.onNodeWithContentDescription("Transpose up").assertDoesNotExist()
    }
}
