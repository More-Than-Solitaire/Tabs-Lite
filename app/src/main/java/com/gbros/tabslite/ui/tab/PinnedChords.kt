package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chrynan.chords.compose.ChordWidget
import com.chrynan.chords.model.ChordMarker
import com.chrynan.chords.model.ChordViewData
import com.chrynan.chords.model.FretNumber
import com.chrynan.chords.model.StringNumber
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Displays a pinned list of all chords used in the tab with chord diagrams
 */
@Composable
fun PinnedChords(
    chords: List<ChordVariation>,
    instrument: Instrument,
    modifier: Modifier = Modifier,
    pianoChords: List<PianoChordVoicing> = emptyList(),
    onChordClick: (String) -> Unit = {}
) {
    // Calculate top padding: status bar
    val topPadding = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .shadow(elevation = 4.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
    ) {
        Spacer(Modifier.height(topPadding))
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (instrument == Instrument.Piano) {
                pianoChords.forEach { voicing ->
                    PianoChordChip(
                        voicing = voicing,
                        onClick = { onChordClick(voicing.chordId) }
                    )
                }
            } else {
                chords.forEach { chord ->
                    ChordDiagramChip(
                        chord = chord,
                        onClick = { onChordClick(chord.chordId) }
                    )
                }
            }
        }
    }
}

/**
 * Individual piano chord chip, showing the chord's root position on a small keyboard
 */
@Composable
private fun PianoChordChip(
    voicing: PianoChordVoicing,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    Column(
        modifier = modifier
            .width(110.dp)
            .clickable(onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = voicing.chordId,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 2.dp)
        )
        PianoKeyboard(
            voicing = voicing,
            modifier = Modifier
                .width(106.dp)
                .height(60.dp)
        )
    }
}

/**
 * Individual chord diagram chip
 */
@OptIn(ExperimentalUnsignedTypes::class)
@Composable
private fun ChordDiagramChip(
    chord: ChordVariation,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    Column(
        modifier = modifier
            .width(90.dp)
            .clickable(onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = chord.chordId,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 2.dp)
        )
        
        val variation = chord
        val chord = variation.toChrynanChord()
        val chartLayout = chordChart(variation, chord)

        ChordWidget(
            chord = chord,
            chart = chartLayout,
            modifier = Modifier
                .width(80.dp)
                .height(100.dp),
            viewData = ChordViewData(
                noteColor = MaterialTheme.colorScheme.primary.toChrynanRgba(),
                noteLabelTextColor = MaterialTheme.colorScheme.onPrimary.toChrynanRgba(),
                fretColor = MaterialTheme.colorScheme.onBackground.toChrynanRgba(),
                fretLabelTextColor = MaterialTheme.colorScheme.onBackground.toChrynanRgba(),
                stringColor = MaterialTheme.colorScheme.onBackground.toChrynanRgba(),
                stringLabelTextColor = MaterialTheme.colorScheme.onBackground.toChrynanRgba(),
                mutedStringText = "x",
                openStringText = "",
                showFingerNumbers = false,
                // a diagram as tall as the chip is too wide for it with more than six strings, so
                // the fret numbers would overlap the strings
                fitToHeight = chartLayout.stringCount <= 6
            )
        )
    }
}


@Preview
@Composable
private fun PinnedChordsPreview() {
    val chords = listOf(
        ChordVariation("Am_1", "Am", arrayListOf(
            ChordMarker.Note(fret = FretNumber(1), string = StringNumber(2)),
            ChordMarker.Note(fret = FretNumber(2), string = StringNumber(3)),
            ChordMarker.Note(fret = FretNumber(2), string = StringNumber(4))
        ), arrayListOf(
            ChordMarker.Open(string = StringNumber(1))
        ), arrayListOf(
            ChordMarker.Muted(string = StringNumber(6))
        ), arrayListOf(), Instrument.Guitar, "E A D G B E"),
        ChordVariation("G_1", "G", arrayListOf(
            ChordMarker.Note(fret = FretNumber(3), string = StringNumber(1)),
            ChordMarker.Note(fret = FretNumber(2), string = StringNumber(5)),
            ChordMarker.Note(fret = FretNumber(3), string = StringNumber(6))
        ), arrayListOf(
            ChordMarker.Open(string = StringNumber(2)),
            ChordMarker.Open(string = StringNumber(3)),
            ChordMarker.Open(string = StringNumber(4))
        ), arrayListOf(), arrayListOf(), Instrument.Guitar, "E A D G B E"),
        ChordVariation("C_1", "C", arrayListOf(
            ChordMarker.Note(fret = FretNumber(1), string = StringNumber(2)),
            ChordMarker.Note(fret = FretNumber(2), string = StringNumber(4)),
            ChordMarker.Note(fret = FretNumber(3), string = StringNumber(5))
        ), arrayListOf(
            ChordMarker.Open(string = StringNumber(1)),
            ChordMarker.Open(string = StringNumber(3))
        ), arrayListOf(
            ChordMarker.Muted(string = StringNumber(6))
        ), arrayListOf(), Instrument.Guitar, "E A D G B E"),
        ChordVariation(
            "F_1",
            "F",
            arrayListOf(
                ChordMarker.Note(fret = FretNumber(2), string = StringNumber(3)),
                ChordMarker.Note(fret = FretNumber(3), string = StringNumber(4)),
                ChordMarker.Note(fret = FretNumber(3), string = StringNumber(5))
            ),
            arrayListOf(),
            arrayListOf(),
            arrayListOf(ChordMarker.Bar(fret = FretNumber(1), startString = StringNumber(1), endString = StringNumber(6)),),
            Instrument.Guitar,
            "E A D G B E"
        )
    )

    AppTheme {
        PinnedChords(chords = chords, instrument = Instrument.Guitar)
    }
}

@Preview
@Composable
private fun PinnedSevenStringChordsPreview() {
    // frets string 1 (high e) first, the low B last; -1 is muted
    val shapes = mapOf(
        "C" to listOf(0, 1, 0, 2, 3, -1, -1),
        "E" to listOf(0, 0, 1, 2, 2, 0, -1),
        "G" to listOf(3, 0, 0, 0, 2, 3, -1),
        "Bb" to listOf(1, 3, 3, 3, 1, -1, -1),
    )
    val chords = shapes.map { (name, frets) ->
        ChordVariation(
            "${name}_1",
            name,
            frets.withIndex().filter { it.value > 0 }.mapTo(ArrayList()) { ChordMarker.Note(fret = FretNumber(it.value), string = StringNumber(it.index + 1)) },
            frets.withIndex().filter { it.value == 0 }.mapTo(ArrayList()) { ChordMarker.Open(string = StringNumber(it.index + 1)) },
            frets.withIndex().filter { it.value < 0 }.mapTo(ArrayList()) { ChordMarker.Muted(string = StringNumber(it.index + 1)) },
            arrayListOf(),
            Instrument.SevenStringGuitar,
            "B E A D G B E",
        )
    }

    AppTheme {
        PinnedChords(chords = chords, instrument = Instrument.SevenStringGuitar)
    }
}

@Preview
@Composable
private fun PinnedPianoChordsPreview() {
    val pianoChords = listOf("Am", "G/B", "C", "Fmaj7").mapNotNull { PianoChord.voicings(it)?.firstOrNull() }

    AppTheme {
        PinnedChords(chords = emptyList(), pianoChords = pianoChords, instrument = Instrument.Piano)
    }
}
