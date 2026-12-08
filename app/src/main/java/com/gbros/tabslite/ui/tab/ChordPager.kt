package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.chrynan.chords.compose.ChordWidget
import com.chrynan.chords.model.Chord
import com.chrynan.chords.model.ChordChart
import com.chrynan.chords.model.ChordMarker
import com.chrynan.chords.model.ChordViewData
import com.chrynan.chords.model.Finger
import com.chrynan.chords.model.FretNumber
import com.chrynan.chords.model.StringLabel
import com.chrynan.chords.model.StringLabelState
import com.chrynan.chords.model.StringNumber
import com.chrynan.chords.util.maxFret
import com.chrynan.chords.util.minFret
import com.chrynan.colors.RgbaColor
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.math.max
import kotlin.math.min

/**
 * The chord title above a pager of chord diagrams, shared by the fret and piano chord pagers
 */
@Composable
private fun TitledChordPager(
    title: String,
    pageCount: Int,
    modifier: Modifier = Modifier,
    page: @Composable (page: Int) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            fontSize = MaterialTheme.typography.headlineLarge.fontSize,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .fillMaxWidth(),
        )

        HorizontalIndicatorPager(
            modifier = modifier,
            pageCount = pageCount
        ) { pageIndex ->
            page(pageIndex)
        }
    }
}

/**
 * Pager of piano keyboard diagrams for one chord: root position first, then its inversions
 */
@Composable
fun PianoChordPager(
    title: String,
    voicings: List<PianoChordVoicing>,
    useFlats: Boolean,
    modifier: Modifier = Modifier,
) {
    TitledChordPager(title = title, pageCount = voicings.size, modifier = modifier) { page ->
        val voicing = voicings[page]
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PianoKeyboard(
                voicing = voicing,
                showNoteNames = true,
                useFlats = useFlats,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            Text(
                text = if (voicing.inversion == 0) {
                    stringResource(R.string.piano_root_position)
                } else {
                    stringResource(R.string.piano_inversion, voicing.inversion)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalUnsignedTypes::class)
@Composable
fun ChordPager(
    title: String,
    modifier: Modifier = Modifier,
    chordVariations: List<ChordVariation>
) {
    TitledChordPager(title = title, pageCount = chordVariations.size, modifier = modifier) { page ->

            val chord = chordVariations[page].toChrynanChord()
            val chartLayout = chordChart(chordVariations[page], chord)

            ChordWidget(
                chord = chord,
                chart = chartLayout,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                viewData = ChordViewData(
                    noteColor = MaterialTheme.colorScheme.primary.toChrynanRgba(),
                    noteLabelTextColor = MaterialTheme.colorScheme.onPrimary.toChrynanRgba(),
                    fretColor = MaterialTheme.colorScheme.onBackground.toChrynanRgba(),
                    fretLabelTextColor = MaterialTheme.colorScheme.onBackground.toChrynanRgba(),
                    stringColor = MaterialTheme.colorScheme.onBackground.toChrynanRgba(),
                    stringLabelTextColor = MaterialTheme.colorScheme.onBackground.toChrynanRgba(),
                    stringLabelState = StringLabelState.SHOW_LABEL,
                    fitToHeight = true
                )
            )
    }
}

/**
 * A chart for [chord] ([variation] as a chrynan chord) with one string, labelled with its note, for
 * each string of [variation]'s instrument in its tuning. It shows at least three frets, from the
 * first fret unless the shape is higher up the neck.
 */
@OptIn(ExperimentalUnsignedTypes::class)
fun chordChart(variation: ChordVariation, chord: Chord): ChordChart {
    // a shape with no fretted notes (every string open or muted) has no fret range of its own
    val hasNotes = chord.markers.any { it is ChordMarker.Note || it is ChordMarker.Bar }
    val endFret = if (hasNotes) max(chord.maxFret, 3) else 3
    val startFret = if (hasNotes) min(chord.minFret, max(chord.maxFret - 2, 1)).coerceAtLeast(1) else 1
    val stringNames = ChordTuning.stringLabels(variation.instrument, variation.tuning)
    return ChordChart(
        fretStart = FretNumber(startFret),
        fretEnd = FretNumber(endFret),
        stringCount = stringNames.size,
        stringLabels = stringNames.mapIndexed { index, name -> StringLabel(StringNumber(index + 1), name) }.toSet(),
    )
}

fun Color.toChrynanRgba() : RgbaColor {
    return RgbaColor(red, green, blue, alpha)
}

//region preview

@Preview
@Composable
fun PianoChordPagerPreview() {
    AppTheme {
        PianoChordPager(title = "G/B", voicings = PianoChord.voicings("G/B")!!, useFlats = false)
    }
}

@Preview
@Composable
fun UkulelePreview() {
    /**
     * Automatically add these chords to an empty constructor
     */
    val chords = listOf(
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(FretNumber(1), Finger.INDEX, StringNumber(4)),
                ChordMarker.Note(FretNumber(2), Finger.MIDDLE, StringNumber(3)),
                ChordMarker.Note(FretNumber(2), Finger.RING, StringNumber(2))
            ),
            arrayListOf(
                ChordMarker.Open(StringNumber(1)),
            ),
            arrayListOf(),
            arrayListOf(),
            Instrument.Ukulele,
            "G C E A"
        ),
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(FretNumber(1), Finger.INDEX, StringNumber(4)),
                ChordMarker.Note(FretNumber(2), Finger.MIDDLE, StringNumber(3)),
                ChordMarker.Note(FretNumber(2), Finger.RING, StringNumber(2))
            ),
            arrayListOf(
                ChordMarker.Open(StringNumber(1)),
                ChordMarker.Open(StringNumber(5))
            ),
            arrayListOf(
                ChordMarker.Muted(StringNumber(6))
            ),
            arrayListOf(),
            Instrument.Ukulele,
            "G C E A"
        ),
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(FretNumber(1), Finger.INDEX, StringNumber(4)),
                ChordMarker.Note(FretNumber(2), Finger.MIDDLE, StringNumber(3)),
                ChordMarker.Note(FretNumber(2), Finger.RING, StringNumber(2))
            ),
            arrayListOf(
                ChordMarker.Open(StringNumber(1)),
                ChordMarker.Open(StringNumber(5))
            ),
            arrayListOf(
                ChordMarker.Muted(StringNumber(6))
            ),
            arrayListOf(),
            Instrument.Ukulele,
            "G C E A"
        )
    )

    AppTheme {
        ChordPager(title = "Am", chordVariations = chords)
    }
}

@Composable @Preview
fun ChordPagerPreview() {
    /**
     * Automatically add these chords to an empty constructor
     */
    val chords = listOf(
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(FretNumber(1), Finger.INDEX, StringNumber(4)),
                ChordMarker.Note(FretNumber(2), Finger.MIDDLE, StringNumber(3)),
                ChordMarker.Note(FretNumber(2), Finger.RING, StringNumber(2))
            ),
            arrayListOf(
                ChordMarker.Open(StringNumber(1)),
                ChordMarker.Open(StringNumber(5))
            ),
            arrayListOf(
                ChordMarker.Muted(StringNumber(6))
            ),
            arrayListOf(),
            Instrument.Guitar,
            "E A D G B E"
        ),
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(FretNumber(1), Finger.INDEX, StringNumber(4)),
                ChordMarker.Note(FretNumber(2), Finger.MIDDLE, StringNumber(3)),
                ChordMarker.Note(FretNumber(2), Finger.RING, StringNumber(2))
            ),
            arrayListOf(
                ChordMarker.Open(StringNumber(1)),
                ChordMarker.Open(StringNumber(5))
            ),
            arrayListOf(
                ChordMarker.Muted(StringNumber(6))
            ),
            arrayListOf(),
            Instrument.Guitar,
            "E A D G B E"
        ),
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(FretNumber(1), Finger.INDEX, StringNumber(4)),
                ChordMarker.Note(FretNumber(2), Finger.MIDDLE, StringNumber(3)),
                ChordMarker.Note(FretNumber(2), Finger.RING, StringNumber(2))
            ),
            arrayListOf(
                ChordMarker.Open(StringNumber(1)),
                ChordMarker.Open(StringNumber(5))
            ),
            arrayListOf(
                ChordMarker.Muted(StringNumber(6))
            ),
            arrayListOf(),
            Instrument.Guitar,
            "E A D G B E"
        )
    )

    AppTheme {
        ChordPager(title = "Am", chordVariations = chords)
    }
}


@Composable @Preview
fun ChordPagerBarredChordsPreview() {
    /**
     * Automatically add these chords to an empty constructor
     */
    val chords = listOf(
        ChordVariation("varid1234", "Am",
            noteChordMarkers = arrayListOf(
                ChordMarker.Note(FretNumber(4), Finger.MIDDLE, StringNumber(2)),
                ChordMarker.Note(FretNumber(5), Finger.RING, StringNumber(3)),
                ChordMarker.Note(FretNumber(5), Finger.PINKY, StringNumber(4))
            ),
            openChordMarkers = arrayListOf(),
            mutedChordMarkers = arrayListOf(
                ChordMarker.Muted(StringNumber(6))
            ),
            barChordMarkers = arrayListOf(
                ChordMarker.Bar(FretNumber(3), Finger.INDEX, StringNumber(1), StringNumber(5))
            ),
            Instrument.Guitar,
            "E A D G B E"
        ),
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(FretNumber(1), Finger.INDEX, StringNumber(4)),
                ChordMarker.Note(FretNumber(2), Finger.MIDDLE, StringNumber(3)),
                ChordMarker.Note(FretNumber(2), Finger.RING, StringNumber(2))
            ),
            arrayListOf(
                ChordMarker.Open(StringNumber(1)),
                ChordMarker.Open(StringNumber(5))
            ),
            arrayListOf(
                ChordMarker.Muted(StringNumber(6))
            ),
            arrayListOf(),
            Instrument.Guitar,
            "E A D G B E"
        ),
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(FretNumber(1), Finger.INDEX, StringNumber(4)),
                ChordMarker.Note(FretNumber(2), Finger.MIDDLE, StringNumber(3)),
                ChordMarker.Note(FretNumber(2), Finger.RING, StringNumber(2))
            ),
            arrayListOf(
                ChordMarker.Open(StringNumber(1)),
                ChordMarker.Open(StringNumber(5))
            ),
            arrayListOf(
                ChordMarker.Muted(StringNumber(6))
            ),
            arrayListOf(),
            Instrument.Guitar,
            "E A D G B E"
        )
    )

    AppTheme {
        ChordPager(title = "Am", chordVariations = chords)
    }
}

//endregion
