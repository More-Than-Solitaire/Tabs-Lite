package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The tuner and its tuning picker: tunings, the reference tone, and what needs Pro. */
@RunWith(RobolectricTestRunner::class)
class TunerTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** The guitar's drop D tuning, a free one. */
    private val dropD = TuningPresets.forInstrument(TuningPresets.GUITAR_STANDARD.instrument).first { it.id == "guitar_drop_d" }
    /** The guitar's half step down tuning, a Pro one. */
    private val halfStepDown = TuningPresets.forInstrument(TuningPresets.GUITAR_STANDARD.instrument).first { it.id == "guitar_half_step_down" }

    @Test
    fun theTunerStartsInStandardTuning() = app.scenario {
        assertEquals(TuningPresets.GUITAR_STANDARD, newTuner().state.shown().tuning)
    }

    @Test
    fun aChosenTuningIsRemembered() = app.scenario {
        newTuningPicker().chooseTuning(dropD)
        settle()

        assertEquals(dropD, newTuner().state.shown().tuning)
    }

    @Test
    fun proTuningsNeedPro() = app.scenario {
        newTuningPicker().chooseTuning(halfStepDown)
        settle()

        assertNotEquals(halfStepDown, newTuner().state.shown().tuning)
    }

    @Test
    fun theTuningPickerGoesBackFromTuningsToInstruments() = app.scenario {
        val picker = newTuningPicker(TunerInstrument.Guitar)
        assertEquals(TunerInstrument.Guitar, picker.state.shown().instrument)

        picker.backToInstruments()
        assertNull(picker.state.shown().instrument)

        picker.openInstrument(TunerInstrument.Ukulele)
        assertEquals(TunerInstrument.Ukulele, picker.state.shown().instrument)
    }

    @Test
    fun theTuningPickerShowsTheTunersTuning() = app.scenario {
        newTuningPicker().chooseTuning(dropD)
        settle()

        assertEquals(dropD, newTuningPicker(instrument = null).state.shown().selected)
    }

    @Test
    fun aDeletedTuningCanBePutBack() = app.scenario {
        signInWithPro("alice")
        val picker = newTuningPicker()
        listOf("First", "Second", "Third").forEach { name ->
            picker.saveCustomTuning(Tuning("", TunerInstrument.Guitar, listOf(38, 45, 50, 55, 59, 62), isPlus = true, customName = name))
            settle()
        }
        val second = picker.state.shown().customTunings[1]
        picker.chooseTuning(second)
        settle()

        picker.deleteCustomTuning(second)
        val deleted = picker.state.shown()
        assertEquals(listOf("First", "Third"), deleted.customTunings.map { it.customName })
        assertEquals(Message.TuningDeleted, deleted.userMessage?.message)

        picker.tapMessageAction(deleted.userMessage?.action!!)
        val restored = picker.state.shown()
        assertEquals(listOf("First", "Second", "Third"), restored.customTunings.map { it.customName })
        assertEquals("Second", restored.selected.customName)
    }

    @Test
    fun aSavedCustomTuningIsUsedUntilItsDeleted() = app.scenario {
        signInWithPro("user-1")
        val picker = newTuningPicker()

        picker.saveCustomTuning(Tuning("", TunerInstrument.Guitar, listOf(38, 45, 50, 55, 59, 62), isPlus = true, customName = "Double drop D"))
        settle()
        val saved = picker.state.shown().customTunings.single()
        assertEquals("Double drop D", newTuner().state.shown().tuning.customName)

        picker.deleteCustomTuning(saved)
        settle()
        assertEquals(emptyList<Tuning>(), picker.state.shown().customTunings)
        assertEquals(TuningPresets.GUITAR_STANDARD, newTuner().state.shown().tuning)
    }

    @Test
    fun deletingTheChosenTuningAfterProEndedKeepsTheInstrument() = app.scenario {
        signInWithPro("user-1")
        val picker = newTuningPicker()
        val ukulele = TuningPresets.forInstrument(TunerInstrument.Ukulele).first()
        picker.saveCustomTuning(ukulele.copy(id = "", isPlus = true, customName = "Mine"))
        settle()
        losePro()

        picker.deleteCustomTuning(picker.state.shown().customTunings.single())
        settle()
        assertEquals(ukulele, newTuner().state.shown().tuning)
    }

    @Test
    fun proUsersCanTuneABaritoneGuitar() = app.scenario {
        val baritone = TuningPresets.forInstrument(TunerInstrument.BaritoneGuitar).first()
        newTuningPicker().chooseTuning(baritone)
        settle()
        assertNotEquals(baritone, newTuner().state.shown().tuning)

        signInWithPro("user-1")
        newTuningPicker().chooseTuning(baritone)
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
    fun theReferenceToneIsBuiltInTheBackground() = app.scenario {
        val tuner = newTuner()

        tuner.tapReferenceTone(0)
        assertNull(speaker.playing) // nothing is built or played on the tap itself
        settle()

        assertNotNull(speaker.playing)
    }

    @Test
    fun pausingTheTunerStopsTheReferenceTone() = app.scenario {
        val tuner = newTuner()
        tuner.tapReferenceTone(0)
        settle()

        tuner.pause()
        settle()

        assertNull(speaker.playing)
    }

    @Test
    fun aToneTappedJustBeforePausingDoesntPlay() = app.scenario {
        val tuner = newTuner()

        tuner.tapReferenceTone(0)
        tuner.pause()
        settle()

        assertNull(speaker.playing)
        assertEquals(0, speaker.tonesPlayed)
    }

    @Test
    fun changingTheTuningMeasuresTheStringItShows() = app.scenario {
        val tuner = newTuner()
        // the high E string, which a ukulele doesn't have
        tuner.tapString(5)
        settle()

        newTuningPicker(TunerInstrument.Ukulele).chooseTuning(TuningPresets.forInstrument(TunerInstrument.Ukulele).first { it.id == "ukulele_standard" })
        settle()
        // G4, the ukulele's first string
        microphone.toneHz = 392.0
        tuner.startListening()

        val state = tuner.state.shown()
        assertEquals(0, state.selectedString)
        assertEquals(0, state.reading?.stringIndex)
    }

    @Test
    fun theReferencePitchNeedsPro() = app.scenario {
        val tuner = newTuner()

        tuner.setA4(432.0)

        assertEquals(Note.DEFAULT_A4_HZ, tuner.state.shown().a4Hz, 0.0)
    }
}
