package com.gbros.tabslite.ui.tab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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

/**
 * The shapes of a chord the user tapped, with the instrument and chord settings: a bottom sheet, or if [docked] a
 * panel to put at the end of the screen's row, beside the tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    /** The instruments and tunings offered ([TabChordsUiState.instrumentOptions], [TabChordsUiState.tuningOptions]) */
    instrumentOptions: List<Instrument> = Instrument.entries,
    tuningOptions: List<ChordTuning> = ChordTuning.forInstrument(instrument),
    /** The chord [chordVariations] are shapes of when there are none for this one ([ChordDetailsUiState.simplerChord]) */
    simplerChord: String? = null,
    missingReported: Boolean = false,
    /** The two chords to switch between if the one tapped is simplified ([ChordDetailsUiState.simplified]) */
    simplified: SimplifiedChordUiState? = null,
    onOriginalChange: (showOriginal: Boolean) -> Unit = {},
    docked: Boolean = false,
    modifier: Modifier = Modifier,
){
    val content = @Composable { diagramHeight: Dp, headerEnd: (@Composable () -> Unit)? ->
        ChordDetailsContent(
            title = title,
            chordVariations = chordVariations,
            pianoVoicings = pianoVoicings,
            instrument = instrument,
            tuning = tuning,
            isPlus = isPlus,
            useFlats = useFlats,
            loadingState = loadingState,
            onInstrumentSelected = onInstrumentSelected,
            onTuningSelected = onTuningSelected,
            onNavigateToAccount = onNavigateToAccount,
            onUseFlatsToggled = onUseFlatsToggled,
            notation = notation,
            onNotationChange = onNotationChange,
            simplify = simplify,
            onSimplifyClick = onSimplifyClick,
            instrumentOptions = instrumentOptions,
            tuningOptions = tuningOptions,
            simplerChord = simplerChord,
            missingReported = missingReported,
            simplified = simplified,
            onOriginalChange = onOriginalChange,
            diagramHeight = diagramHeight,
            headerEnd = headerEnd,
        )
    }
    if (docked) {
        ChordDetailsPanel(onDismiss = onDismiss, modifier = modifier, content = content)
        return
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val windowSize = currentWindowSize()
    val sheetWidth = minOf(windowSize.width, windowSize.height, 640.dp)
    // where the window is wide, the sheet sits at the end, so the tab stays in view beside it, but clear of the
    // navigation buttons or a cutout there
    val endPadding = WindowInsets.safeDrawing.asPaddingValues().calculateEndPadding(LocalLayoutDirection.current)
    val startPadding = if (windowSize.isWide) (windowSize.width - sheetWidth - 16.dp - endPadding).coerceAtLeast(0.dp) else 0.dp

    ModalBottomSheet(
        modifier = Modifier.padding(start = startPadding, end = endPadding),
        sheetState = sheetState,
        onDismissRequest = onDismiss,
        sheetMaxWidth = sheetWidth
    ) {
        content(DEFAULT_DIAGRAM_HEIGHT, null)
    }
}

/** The chord sheet's [content] as a full-height panel with an X to close it (Back closes it too); the diagrams take the height left. */
@Composable
private fun ChordDetailsPanel(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (diagramHeight: Dp, headerEnd: (@Composable () -> Unit)?) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    // wide enough for the instrument and tuning's names where that leaves the tab most of the window
    val width = (currentWindowSize().width * 0.36f).coerceIn(CHORD_PANEL_MIN_WIDTH, CHORD_PANEL_MAX_WIDTH)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxHeight(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                // clear of the status bar, and of the navigation buttons or a cutout at the end
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                .width(width),
        ) {
            // the header's two rows, the dots and the gaps around the diagram take this much; measured outside
            // the scrolling column, which would leave the height unbounded
            val diagramHeight = (maxHeight - 152.dp).coerceIn(120.dp, DEFAULT_DIAGRAM_HEIGHT)
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp)) {
                content(diagramHeight) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.generic_action_close))
                    }
                }
            }
        }
    }
}

/** The docked chord panel's width in a narrow window */
private val CHORD_PANEL_MIN_WIDTH = 264.dp

/** The docked chord panel's width in a wide window */
private val CHORD_PANEL_MAX_WIDTH = 296.dp

/**
 * The instrument and chord settings above a pager of the chord's shapes, or a spinner or error. With a [headerEnd] (the
 * panel's X), where height is short, the chord's name goes between the settings and it rather than on a row of its own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChordDetailsContent(
    title: String,
    chordVariations: List<ChordVariation>,
    pianoVoicings: List<PianoChordVoicing>,
    instrument: Instrument,
    tuning: ChordTuning?,
    isPlus: Boolean,
    useFlats: Boolean,
    loadingState: LoadingState,
    onInstrumentSelected: (Instrument) -> Unit,
    onTuningSelected: (ChordTuning) -> Unit,
    onNavigateToAccount: () -> Unit,
    onUseFlatsToggled: (Boolean) -> Unit,
    notation: ChordNotation,
    onNotationChange: (ChordNotation) -> Unit,
    simplify: SimplifyChordsUiState,
    onSimplifyClick: (() -> Unit)?,
    instrumentOptions: List<Instrument>,
    tuningOptions: List<ChordTuning>,
    simplerChord: String?,
    missingReported: Boolean,
    simplified: SimplifiedChordUiState?,
    onOriginalChange: (showOriginal: Boolean) -> Unit,
    diagramHeight: Dp,
    headerEnd: (@Composable () -> Unit)?,
) {
    // the English chord name, written in the chosen notation
    val shownTitle = notation.display(title)
    val shownSimplerChord = simplerChord?.let(notation::display)
    val fretted = instrument != Instrument.Piano && loadingState is LoadingState.Success
    val missingNote = if (fretted) missingChordNote(shownTitle, chordVariations.isEmpty(), shownSimplerChord, missingReported) else null
    // with nothing to draw there's room to say why; otherwise the diagram needs it
    val missingInfo = missingNote.takeIf { chordVariations.isNotEmpty() }
    // the switch already names the chord, unless the diagrams are of another one
    val titleShown = if (headerEnd == null) simplified == null || shownSimplerChord != null else simplified != null && shownSimplerChord != null
    val settingsButton = @Composable {
        ChordSettingsButton(
            useFlats = useFlats,
            onUseFlatsToggled = onUseFlatsToggled,
            simplify = simplify,
            onSimplifyClick = onSimplifyClick,
            notation = notation,
            onNotationChange = onNotationChange,
        )
    }
    Column {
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
            if (headerEnd == null) settingsButton()
        }
        if (headerEnd != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                settingsButton()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.weight(1f)) {
                    if (simplified != null) {
                        SimplifiedChordSwitch(simplified, notation, onOriginalChange, compact = true)
                    } else {
                        Text(
                            text = shownSimplerChord ?: shownTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (missingInfo != null) InfoTooltipButton(missingInfo)
                    }
                }
                headerEnd()
            }
        } else if (simplified != null) {
            SimplifiedChordSwitch(simplified, notation, onOriginalChange, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp))
        }
        val pagerModifier = Modifier.padding(bottom = if (headerEnd == null) 8.dp else 0.dp)
        if (instrument == Instrument.Piano && pianoVoicings.isNotEmpty()) {
            // piano chords are generated locally, so there's no loading state to wait for
            PianoChordPager(
                title = shownTitle,
                voicings = pianoVoicings,
                useFlats = useFlats,
                notation = notation,
                modifier = pagerModifier,
                diagramHeight = diagramHeight,
                titleShown = simplified == null && headerEnd == null,
            )
        } else if (fretted) {
            ChordPager(
                // the chord the diagrams are of; the info icon says which one was tapped
                title = shownSimplerChord ?: shownTitle,
                chordVariations = chordVariations,
                modifier = pagerModifier,
                info = missingInfo,
                note = missingNote.takeIf { chordVariations.isEmpty() },
                diagramHeight = diagramHeight,
                titleShown = titleShown,
            )
        } else {
            Box(
                modifier = Modifier
                    // about as tall as the pager, so the sheet doesn't jump when the shapes load
                    .height(diagramHeight + if (headerEnd == null) 104.dp else 42.dp)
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

/** Switches between the simpler chord shown in the tab and the one the tab has, in place of the chord's name; [compact] fits it on a row of buttons */
@Composable
private fun SimplifiedChordSwitch(
    simplified: SimplifiedChordUiState,
    notation: ChordNotation,
    onOriginalChange: (showOriginal: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val options = listOf(
        Triple(false, simplified.simpler, R.string.chord_shown_simplified),
        Triple(true, simplified.original, R.string.chord_shown_original),
    )
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (original, chord, label) ->
            SegmentedButton(
                selected = simplified.showsOriginal == original,
                onClick = { onOriginalChange(original) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                // the names need the room a check mark would take, and the color says which is chosen
                icon = {},
                contentPadding = if (compact) PaddingValues(horizontal = 4.dp, vertical = 2.dp) else SegmentedButtonDefaults.ContentPadding,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = if (compact) 0.dp else 4.dp)) {
                    val typography = MaterialTheme.typography
                    Text(notation.display(chord), style = if (compact) typography.titleMedium else typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(label), style = if (compact) typography.labelSmall else typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** What to say when [chord] has no shapes or [simplerChord]'s are shown (plus that it was [reported]), or null if neither. */
@Composable
private fun missingChordNote(chord: String, noShapes: Boolean, simplerChord: String?, reported: Boolean): String? {
    val missing = when {
        simplerChord != null -> stringResource(R.string.chord_missing_simpler_shown, chord, simplerChord)
        noShapes -> stringResource(R.string.chord_missing, chord)
        else -> return null
    }
    return if (reported) missing + " " + stringResource(R.string.chord_missing_reported) else missing
}

/** Preview of the chord sheet for Am, open if [showModal]. */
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

/** Preview of the chord sheet open. */
@Preview
@Composable
private fun ChordModalBottomSheetExpandedPreview() {
    ChordModalBottomSheetPreview(true)
}

/** Preview of the chord sheet closed. */
@Preview
@Composable
private fun ChordModalBottomSheetClosedPreview() {
    ChordModalBottomSheetPreview(false)
}

