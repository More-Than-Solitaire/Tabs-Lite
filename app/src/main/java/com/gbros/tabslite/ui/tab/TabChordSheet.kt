package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument

/**
 * The sheet for the chord the user tapped, if they did ([TabUiState.chordDetails]), on the tab screen
 * and on the remote
 *
 * @param useFlats Whether chords are written with flats, which the remote takes from the TV
 * @param onSimplifyClick Null to leave simplifying chords out of the sheet's settings
 * @param docked A panel down the side rather than a sheet (see [ChordModalBottomSheet])
 */
@Composable
internal fun TabChordSheet(
    state: TabUiState,
    onDismiss: () -> Unit,
    onInstrumentSelected: (Instrument) -> Unit,
    onTuningSelected: (ChordTuning) -> Unit,
    onNavigateToAccount: () -> Unit,
    onUseFlatsToggled: (Boolean) -> Unit,
    onNotationChange: (ChordNotation) -> Unit,
    useFlats: Boolean = state.chords.useFlats,
    onSimplifyClick: (() -> Unit)? = null,
    docked: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val details = state.chordDetails ?: return
    ChordModalBottomSheet(
        title = details.chord,
        chordVariations = details.variations,
        pianoVoicings = details.pianoVoicings,
        instrument = state.chords.instrument,
        tuning = state.chords.tuning,
        isPlus = state.chords.isPlus,
        instrumentOptions = state.chords.instrumentOptions,
        tuningOptions = state.chords.tuningOptions,
        useFlats = useFlats,
        loadingState = details.loadingState,
        simplerChord = details.simplerChord,
        missingReported = details.missingReported,
        onDismiss = onDismiss,
        onInstrumentSelected = onInstrumentSelected,
        onTuningSelected = onTuningSelected,
        onNavigateToAccount = onNavigateToAccount,
        onUseFlatsToggled = onUseFlatsToggled,
        notation = state.chords.chordNotation,
        onNotationChange = onNotationChange,
        simplify = state.chords.simplify,
        onSimplifyClick = onSimplifyClick,
        docked = docked,
        modifier = modifier,
    )
}
