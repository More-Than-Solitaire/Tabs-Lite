package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The simplify chords sheet's slider on a small phone */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h640dp")
// real text widths
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SimplifyChordsSheetTest {
    /** Shows the sheet's content */
    @get:Rule
    val compose = createComposeRule()

    /** The levels picked, in order */
    private val picked = mutableListOf<Int>()

    /** Adds the levels picked to [picked] */
    private val actions = object : SimplifyChordsActions {
        override fun onSimplifyLevelChange(level: Int) {
            picked += level
        }
    }

    /** Shows the sheet with every chord as written */
    private fun open(fontScale: Float = 1f, notation: ChordNotation = ChordNotation.English) = compose.setContent {
        AppTheme {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SimplifyChordsContent(SimplifyChordsUiState(notation = notation), actions)
            }
        }
    }

    @Test
    fun everyStopIsLabeled() {
        open()
        for (label in listOf("A", "+ Am", "+ A7", "+ D/F#", "All")) compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Original chords").assertIsSelected()
    }

    @Test
    fun longerChordNamesFit() {
        open(notation = ChordNotation.Solfege)
        for (label in listOf("La", "+ Lam", "+ La7", "+ Re/Fa#", "All")) compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun tappingALabelPicksItsLevel() {
        open()
        compose.onNodeWithContentDescription("Majors and minors").performClick()
        compose.onNodeWithContentDescription("Majors and minors").assertIsSelected()
        assertEquals(listOf(1), picked)
    }

    @Test
    fun onlyTheEndsAreLabeledWhenTheRestDontFit() {
        open(fontScale = 2f)
        for (label in listOf("A", "All")) compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("+ D/F#", useUnmergedTree = true).assertIsNotDisplayed()
    }
}
