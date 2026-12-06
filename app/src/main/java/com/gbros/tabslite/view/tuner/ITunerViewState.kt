package com.gbros.tabslite.view.tuner

import androidx.lifecycle.LiveData
import com.gbros.tabslite.audio.TunerReading
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning

interface ITunerViewState {
    /**
     * The current pitch reading, or null when nothing is being heard
     */
    val reading: LiveData<TunerReading?>

    /**
     * Recent cents readings, oldest first, one per audio frame. Null entries are frames where
     * nothing was heard.
     */
    val trail: LiveData<List<Float?>>

    /**
     * The tuning in use. Falls back to a free tuning if the saved one needs Plus and the user
     * doesn't have it.
     */
    val tuning: LiveData<Tuning>

    /**
     * The user's custom tunings
     */
    val customTunings: LiveData<List<Tuning>>

    val mode: LiveData<TunerMode>

    /**
     * The string picked in manual mode
     */
    val selectedString: LiveData<Int>

    /**
     * Indexes of the strings that have reached their target pitch since the tuning was chosen
     */
    val tunedStrings: LiveData<Set<Int>>

    /**
     * The reference pitch for A4 in Hz
     */
    val a4Hz: LiveData<Double>

    val hapticsEnabled: LiveData<Boolean>

    /**
     * Whether to name notes with flats instead of sharps
     */
    val useFlats: LiveData<Boolean>

    val isPlus: LiveData<Boolean>

    /**
     * Whether the microphone couldn't be opened
     */
    val microphoneError: LiveData<Boolean>
}
