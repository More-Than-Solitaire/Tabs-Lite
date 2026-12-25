package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument

/**
 * The sheet (or, if [docked], panel) for the chord the user tapped, if any ([TabUiState.chordDetails]), on the tab
 * screen and the remote; a null [onSimplifyClick] leaves simplifying out of its settings.
 */
@Composable
internal fun TabChordSheet(
    state: TabUiState,
    onDismiss: () -> Unit,
    onOriginalChange: (showOriginal: Boolean) -> Unit,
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
        simplified = details.simplified,
        onOriginalChange = onOriginalChange,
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
