package com.gbros.tabslite.ui.tab

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.KeyChoices
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The key in the tab's header, and its menu of easier keys */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeyPickerTest {
    /** Shows the picker */
    @get:Rule
    val compose = createComposeRule()

    /** The keys picked, in half steps, in order */
    private val picked = mutableListOf<Int>()

    /** Shows the picker for a song with the chords Bb F Gm Eb */
    private fun show(key: String = "Bb", capo: Int = 0, transpose: Int = 0, canChoose: Boolean = true, showCapo: Boolean = true) {
        val keys = KeyChoices.of("{ch:Bb} {ch:F} {ch:Gm} {ch:Eb}", key, capo, transpose, useFlats = true, simplify = null)!!
        compose.setContent {
            AppTheme { KeyPicker(KeyPickerState(keys, if (canChoose) keys.all else emptyList(), showCapo, ChordNotation.English) { picked += it }) }
        }
    }

    @Test
    fun everyEasierKeySaysItsCapo() {
        show()
        compose.onNodeWithText("Key: Bb · Easier: G").performClick()
        compose.onNode(hasText("Key of Bb, as written") and hasClickAction()).assertIsSelected()
        for ((key, capo) in listOf("Key of G (-3)" to "Capo 3 for Bb", "Key of C (+2)" to "Capo 10 for Bb", "Key of A (-1)" to "Capo 1 for Bb")) {
            compose.onNode(hasText(key) and hasClickAction()).assertIsDisplayed().assertTextContains(capo)
        }
        compose.onNodeWithText("Key of C (+2)").performClick()
        assertEquals(listOf(2), picked)
    }

    @Test
    fun aTransposedTabSaysTheCapoForItsOriginalKey() {
        show(transpose = -3)
        compose.onNodeWithText("Key: G · Capo 3 for Bb").assertIsDisplayed()
    }

    @Test
    fun aTabWithoutAKeyIsLabeledByHalfSteps() {
        show(key = "", capo = 2)
        compose.onNodeWithText("Capo 2 · Easier: -3").performClick()
        compose.onNode(hasText("Transpose -3") and hasClickAction()).assertTextContains("Capo 5 for original key")
    }

    @Test
    fun theMenuSaysWhenNoKeyIsEasier() {
        val keys = KeyChoices.of("{ch:G} {ch:D} {ch:Em} {ch:C}", "G", capo = 0, transpose = 0, useFlats = false, simplify = null)!!
        compose.setContent {
            AppTheme { KeyPicker(KeyPickerState(keys, keys.all, showCapo = true, ChordNotation.English, noEasierKey = true) { picked += it }) }
        }
        compose.onNodeWithText("Key: G").performClick()
        compose.onNode(hasText("Key of G, as written") and hasClickAction()).assertIsSelected()
        compose.onNodeWithText("No other key is clearly easier on guitar").assertIsDisplayed()
    }

    @Test
    fun theOtherKeysAreBehindALink() {
        show()
        compose.onNodeWithText("Key: Bb · Easier: G").performClick()
        compose.onNodeWithText("Key of Eb (+5)").assertDoesNotExist()
        compose.onNodeWithText("Show all keys").performScrollTo().performClick()
        // every key once
        compose.onAllNodes(hasText("Key of", substring = true) and hasClickAction()).assertCountEquals(12)
        compose.onNodeWithText("Show fewer keys").assertExists()
        compose.onNodeWithText("Key of Eb (+5)").performScrollTo().performClick()
        assertEquals(listOf(5), picked)
    }

    @Test
    fun aPianoHasNoCapo() {
        show(transpose = -3, canChoose = false, showCapo = false)
        compose.onNodeWithText("Key: G").assertIsDisplayed()
    }
}
