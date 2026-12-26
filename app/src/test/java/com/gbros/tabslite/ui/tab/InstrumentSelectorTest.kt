package com.gbros.tabslite.ui.tab

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Picking what the chord diagrams are for */
@RunWith(RobolectricTestRunner::class)
class InstrumentSelectorTest {
    /** Shows the pickers */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aProInstrumentSaysItNeedsProBeforeOpeningTheAccountScreen() {
        val opened = mutableListOf<String>()
        compose.setContent {
            AppTheme {
                InstrumentSelector(
                    Instrument.Guitar, ChordTuning.standard(Instrument.Guitar), isPlus = false,
                    onInstrumentSelected = { opened += it.name }, onTuningSelected = {}, onNavigateToAccount = { opened += "account" },
                )
            }
        }

        compose.onNodeWithText("Guitar").performClick()
        compose.onNodeWithText("Tenor banjo").performClick()
        compose.onNodeWithText("This instrument needs Tabs Lite Pro.").assertExists()
        assertEquals(emptyList<String>(), opened)

        compose.onNodeWithText("Get Pro").performClick()
        assertEquals(listOf("account"), opened)
        compose.onNodeWithText("This instrument needs Tabs Lite Pro.").assertDoesNotExist()
    }
}
