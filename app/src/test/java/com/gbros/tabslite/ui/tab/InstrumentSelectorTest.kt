package com.gbros.tabslite.ui.tab

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.LocalSignInPromptViewModel
import com.gbros.tabslite.ui.theme.AppTheme
import androidx.compose.runtime.CompositionLocalProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Picking what the chord diagrams are for */
@RunWith(RobolectricTestRunner::class)
class InstrumentSelectorTest {
    /** Shows the pickers */
    @get:Rule(order = 1)
    val compose = createComposeRule()

    /** Whose account the popup asks about; signed out */
    @get:Rule(order = 0)
    val app = TestApp()

    @Test
    fun aProInstrumentPickedSignedOutSaysItNeedsProAndAnAccount() {
        val opened = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(LocalSignInPromptViewModel provides app::newSignInPromptViewModel) {
                AppTheme {
                    InstrumentSelector(
                        Instrument.Guitar, ChordTuning.standard(Instrument.Guitar), isPlus = false,
                        onInstrumentSelected = { opened += it.name }, onTuningSelected = {}, onNavigateToAccount = { opened += "account" },
                    )
                }
            }
        }

        compose.onNodeWithText("Guitar").performClick()
        compose.onNodeWithText("Tenor banjo").performClick()
        compose.onNodeWithText("This instrument needs Tabs Lite Pro.").assertExists()
        // the account comes first, so nothing is offered for sale yet
        compose.onNodeWithText("Sign in with Google").assertExists()
        compose.onNodeWithText("Get Pro").assertDoesNotExist()
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun aProInstrumentPickedWithAFreeAccountOffersPro() {
        app.signIn("free-user")
        val opened = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(LocalSignInPromptViewModel provides app::newSignInPromptViewModel) {
                AppTheme {
                    InstrumentSelector(
                        Instrument.Guitar, ChordTuning.standard(Instrument.Guitar), isPlus = false,
                        onInstrumentSelected = { opened += it.name }, onTuningSelected = {}, onNavigateToAccount = { opened += "account" },
                    )
                }
            }
        }
        compose.onNodeWithText("Guitar").performClick()
        compose.onNodeWithText("Tenor banjo").performClick()

        compose.onNodeWithText("Sign in with Google").assertDoesNotExist()
        compose.onNodeWithText("Get Pro").performClick()
        assertEquals(listOf("account"), opened)
        compose.onNodeWithText("This instrument needs Tabs Lite Pro.").assertDoesNotExist()
    }
}
