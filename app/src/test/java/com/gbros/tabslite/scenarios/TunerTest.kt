package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TunerTest {
    @get:Rule
    val app = TestApp()

    private val dropD = TuningPresets.forInstrument(TuningPresets.GUITAR_STANDARD.instrument).first { it.id == "guitar_drop_d" }
    private val halfStepDown = TuningPresets.forInstrument(TuningPresets.GUITAR_STANDARD.instrument).first { it.id == "guitar_half_step_down" }

    @Test
    fun theTunerStartsInStandardTuning() = app.scenario {
        assertEquals(TuningPresets.GUITAR_STANDARD, newTuner().state.shown().tuning)
    }

    @Test
    fun aChosenTuningIsRemembered() = app.scenario {
        newTuner().chooseTuning(dropD)
        settle()

        assertEquals(dropD, newTuner().state.shown().tuning)
    }

    @Test
    fun proTuningsNeedPro() = app.scenario {
        newTuner().chooseTuning(halfStepDown)
        settle()

        assertNotEquals(halfStepDown, newTuner().state.shown().tuning)
    }

    @Test
    fun proUsersCanTuneABaritoneGuitar() = app.scenario {
        val baritone = TuningPresets.forInstrument(TuningPresets.GUITAR_STANDARD.instrument).first { it.id == "guitar_baritone_b" }
        newTuner().chooseTuning(baritone)
        settle()
        assertNotEquals(baritone, newTuner().state.shown().tuning)

        signInWithPro("user-1")
        newTuner().chooseTuning(baritone)
        settle()

        val shown = newTuner().state.shown().tuning
        assertEquals(baritone, shown)
        // B1 E2 A2 D3 F#3 B3
        assertEquals(listOf(35, 40, 45, 50, 54, 59), shown.strings)
    }

    @Test
    fun tappingAStringTunesItManually() = app.scenario {
        val tuner = newTuner()

        tuner.tapString(2)

        val state = tuner.state.shown()
        assertEquals(TunerMode.Manual, state.mode)
        assertEquals(2, state.selectedString)
    }

    @Test
    fun theReferencePitchNeedsPro() = app.scenario {
        val tuner = newTuner()

        tuner.setA4(432.0)

        assertEquals(Note.DEFAULT_A4_HZ, tuner.state.shown().a4Hz, 0.0)
    }
}
