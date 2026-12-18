package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Finger
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabText
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.currentWindowSize

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChordModalBottomSheet(
    title: String,
    chordVariations: List<ChordVariation>,
    pianoVoicings: List<PianoChordVoicing>,
    instrument: Instrument,
    tuning: ChordTuning?,
    isPlus: Boolean,
    useFlats: Boolean,
    loadingState: LoadingState,
    onDismiss: () -> Unit,
    onInstrumentSelected: (Instrument) -> Unit,
    onTuningSelected: (ChordTuning) -> Unit,
    onNavigateToAccount: () -> Unit,
    onUseFlatsToggled: (Boolean) -> Unit,
    notation: ChordNotation = ChordNotation.English,
    onNotationChange: (ChordNotation) -> Unit = {},
    simplify: SimplifyChordsUiState = SimplifyChordsUiState(),
    /** Null to leave simplifying chords out of the sheet's settings */
    onSimplifyClick: (() -> Unit)? = null,
    /**
     * The instruments and tunings offered ([TabChordsUiState.instrumentOptions], [TabChordsUiState.tuningOptions])
     */
    instrumentOptions: List<Instrument> = Instrument.entries,
    tuningOptions: List<ChordTuning> = ChordTuning.forInstrument(instrument),
    /**
     * The chord [chordVariations] are shapes of when there are none for this one ([ChordDetailsUiState.simplerChord])
     */
    simplerChord: String? = null,
    missingReported: Boolean = false,
){
    // the English chord name, written in the chosen notation
    val shownTitle = notation.display(title)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val windowSize = currentWindowSize()
    // a phone in landscape: the settings and chord name go beside the diagrams, in a wider sheet with no drag
    // handle, so the diagrams aren't squeezed into what's left of the height
    val sideBySide = windowSize.isShortAndWide
    val sheetWidth = if (sideBySide) minOf(windowSize.width, 720.dp) else minOf(windowSize.width, windowSize.height, 640.dp)
    // where the window is wide, the sheet sits at the end, so the tab stays in view beside it, but clear of the
    // navigation buttons or a cutout there
    val endPadding = WindowInsets.safeDrawing.asPaddingValues().calculateEndPadding(LocalLayoutDirection.current)
    val startPadding = if (windowSize.isWide) (windowSize.width - sheetWidth - 16.dp - endPadding).coerceAtLeast(0.dp) else 0.dp

    ModalBottomSheet(
        modifier = Modifier.padding(start = startPadding, end = endPadding),
        sheetState = sheetState,
        onDismissRequest = onDismiss,
        sheetMaxWidth = sheetWidth,
        dragHandle = if (sideBySide) null else ({ BottomSheetDefaults.DragHandle() }),
    ) {
        val header = @Composable {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                InstrumentSelector(
                    instrument = instrument,
                    tuning = tuning,
                    isPlus = isPlus,
                    onInstrumentSelected = onInstrumentSelected,
                    onTuningSelected = onTuningSelected,
                    onNavigateToAccount = onNavigateToAccount,
                    instruments = instrumentOptions,
                    tunings = tuningOptions,
                )
                ChordSettingsButton(
                    useFlats = useFlats,
                    onUseFlatsToggled = onUseFlatsToggled,
                    simplify = simplify,
                    onSimplifyClick = onSimplifyClick,
                    notation = notation,
                    onNotationChange = onNotationChange,
                )
            }
        }
        Column(modifier = if (sideBySide) Modifier.padding(top = 16.dp) else Modifier) {
            if (!sideBySide) header()
            if (instrument == Instrument.Piano && pianoVoicings.isNotEmpty()) {
                // piano chords are generated locally, so there's no loading state to wait for
                PianoChordPager(
                    title = shownTitle,
                    voicings = pianoVoicings,
                    useFlats = useFlats,
                    notation = notation,
                    modifier = Modifier.padding(bottom = 8.dp),
                    sideBySide = sideBySide,
                    header = header,
                )
            } else if (instrument != Instrument.Piano && loadingState is LoadingState.Success) {
                val shownSimplerChord = simplerChord?.let(notation::display)
                val missingNote = missingChordNote(shownTitle, chordVariations.isEmpty(), shownSimplerChord, missingReported)
                ChordPager(
                    // the chord the diagrams are of; the info icon says which one was tapped
                    title = shownSimplerChord ?: shownTitle,
                    chordVariations = chordVariations,
                    modifier = Modifier.padding(bottom = 8.dp),
                    // with nothing to draw there's room to say why; otherwise the diagram needs it
                    info = missingNote.takeIf { chordVariations.isNotEmpty() },
                    note = missingNote.takeIf { chordVariations.isEmpty() },
                    sideBySide = sideBySide,
                    header = header,
                )
            } else {
                if (sideBySide) header()
                // show loading progress indicator
                Box(
                    modifier = Modifier
                        // the size of the components above added together, minus the text
                        .height(if (sideBySide) 240.dp else 344.dp)
                        .fillMaxWidth()
                        .padding(all = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // a piano chord with no voicings means we couldn't understand the chord name
                    if (loadingState is LoadingState.Error || instrument == Instrument.Piano) {
                        ErrorCard(
                            text = String.format(
                                stringResource(id = R.string.message_chord_load_failed),
                                shownTitle
                            )
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

/**
 * What to say when there are no shapes for [chord]: that they're [simplerChord]'s, if it has one,
 * and that the developer knows, if they were told. Null when the chord's own shapes are shown.
 */
@Composable
private fun missingChordNote(chord: String, noShapes: Boolean, simplerChord: String?, reported: Boolean): String? {
    val missing = when {
        simplerChord != null -> stringResource(R.string.chord_missing_simpler_shown, chord, simplerChord)
        noShapes -> stringResource(R.string.chord_missing, chord)
        else -> return null
    }
    return if (reported) missing + " " + stringResource(R.string.chord_missing_reported) else missing
}

@Composable
private fun ChordModalBottomSheetPreview (showModal: Boolean) {
    AppTheme {
        val testCase1 = TabText("""
        [tab]     [ch]C[/ch]                   [ch]Am[/ch] 
        That David played and it pleased the Lord[/tab]
    """.trimIndent())
        var bottomSheetTrigger by remember { mutableStateOf(showModal) }
        var chordToShow by remember { mutableStateOf("Am") }
        val chords = listOf(
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(fret = 1, string = 4, finger = Finger.INDEX),
                ChordMarker.Note(fret = 2, string = 3, finger = Finger.MIDDLE),
                ChordMarker.Note(fret = 2, string = 2, finger = Finger.RING)
            ),
            arrayListOf(
                ChordMarker.Open(1),
                ChordMarker.Open(5)
            ),
            arrayListOf(
                ChordMarker.Muted(6)
            ),
            arrayListOf(),
            Instrument.Guitar,
            "E A D G B E"
        ),
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(fret = 1, string = 4, finger = Finger.INDEX),
                ChordMarker.Note(fret = 2, string = 3, finger = Finger.MIDDLE),
                ChordMarker.Note(fret = 2, string = 2, finger = Finger.RING)
            ),
            arrayListOf(
                ChordMarker.Open(1),
                ChordMarker.Open(5)
            ),
            arrayListOf(
                ChordMarker.Muted(6)
            ),
            arrayListOf(),
            Instrument.Guitar,
            "E A D G B E"
        ),
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(fret = 1, string = 4, finger = Finger.INDEX),
                ChordMarker.Note(fret = 2, string = 3, finger = Finger.MIDDLE),
                ChordMarker.Note(fret = 2, string = 2, finger = Finger.RING)
            ),
            arrayListOf(
                ChordMarker.Open(1),
                ChordMarker.Open(5)
            ),
            arrayListOf(
                ChordMarker.Muted(6)
            ),
            arrayListOf(),
            Instrument.Guitar,
            "E A D G B E"
        )
    )

        val blocks = listOf(TabContentBlock(testCase1, tab = true))

        if (bottomSheetTrigger) {
            ChordModalBottomSheet(
                title = chordToShow,
                chordVariations = chords,
                pianoVoicings = emptyList(),
                instrument = Instrument.Guitar,
                tuning = ChordTuning.standard(Instrument.Guitar),
                isPlus = false,
                useFlats = false,
                loadingState = LoadingState.Success,
                onDismiss = { },
                onInstrumentSelected = { },
                onTuningSelected = { },
                onNavigateToAccount = { },
                onUseFlatsToggled = { }
            )
        }
    }
}

@Preview
@Composable
private fun ChordModalBottomSheetExpandedPreview() {
    ChordModalBottomSheetPreview(true)
}

@Preview
@Composable
private fun ChordModalBottomSheetClosedPreview() {
    ChordModalBottomSheetPreview(false)
}

