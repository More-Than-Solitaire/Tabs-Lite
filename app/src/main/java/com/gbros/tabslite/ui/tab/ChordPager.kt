package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Finger
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.launch

/** The chord [title] (with an info icon showing [info], if any), unless not [titleShown], and [note] above a pager of [pageCount] diagrams. */
@Composable
private fun TitledChordPager(
    title: String,
    pageCount: Int,
    modifier: Modifier = Modifier,
    info: String? = null,
    note: String? = null,
    titleShown: Boolean = true,
    page: @Composable (page: Int) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (titleShown) Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = MaterialTheme.typography.headlineLarge.fontSize,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (info != null) InfoTooltipButton(info)
        }

        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            )
        }

        // another chord starts at its first shape, not at the page the last one was left on
        key(title) {
            HorizontalIndicatorPager(
                modifier = modifier,
                pageCount = pageCount,
                pageDescription = { stringResource(R.string.chord_shape_number, it + 1, pageCount) },
            ) { pageIndex ->
                page(pageIndex)
            }
        }
    }
}

/** An info icon that shows [text] in a tooltip when it's tapped, until something else is */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InfoTooltipButton(text: String) {
    val tooltip = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    // the tooltip may go up to the edge of the window, under the navigation buttons in landscape
    val navigationBars = WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal).asPaddingValues()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { RichTooltip(modifier = Modifier.padding(navigationBars).padding(horizontal = 8.dp)) { Text(text) } },
        state = tooltip,
    ) {
        IconButton(onClick = { scope.launch { tooltip.show() } }) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.chord_missing_info_description),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The height of a chord diagram where there's room for it, as in the chord sheet */
internal val DEFAULT_DIAGRAM_HEIGHT = 240.dp

/** Pager of piano keyboard diagrams of one chord's [voicings], each labelled with its inversion */
@Composable
fun PianoChordPager(
    title: String,
    voicings: List<PianoChordVoicing>,
    useFlats: Boolean,
    modifier: Modifier = Modifier,
    notation: ChordNotation = ChordNotation.English,
    diagramHeight: Dp = DEFAULT_DIAGRAM_HEIGHT,
    titleShown: Boolean = true,
) {
    TitledChordPager(title = title, pageCount = voicings.size, modifier = modifier, titleShown = titleShown) { page ->
        val voicing = voicings[page]
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(diagramHeight)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PianoKeyboard(
                voicing = voicing,
                showNoteNames = true,
                useFlats = useFlats,
                notation = notation,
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

/** Pager of fret diagrams for one chord, with [info] behind an icon beside the title and [note] under it. */
@Composable
fun ChordPager(
    title: String,
    modifier: Modifier = Modifier,
    chordVariations: List<ChordVariation>,
    info: String? = null,
    note: String? = null,
    diagramHeight: Dp = DEFAULT_DIAGRAM_HEIGHT,
    titleShown: Boolean = true,
) {
    TitledChordPager(title = title, pageCount = chordVariations.size, modifier = modifier, info = info, note = note, titleShown = titleShown) { page ->
        ChordDiagram(
            variation = chordVariations[page],
            modifier = Modifier
                .fillMaxWidth()
                .height(diagramHeight),
        )
    }
}

/** Preview of the piano pager for G/B. */
@Preview
@Composable
fun PianoChordPagerPreview() {
    AppTheme {
        PianoChordPager(title = "G/B", voicings = PianoChord.voicings("G/B")!!, useFlats = false)
    }
}

/** Preview of the pager with ukulele shapes. */
@Preview
@Composable
fun UkulelePreview() {
    val chords = listOf(
        ChordVariation("varid1234", "Am",
            arrayListOf(
                ChordMarker.Note(fret = 1, string = 4, finger = Finger.INDEX),
                ChordMarker.Note(fret = 2, string = 3, finger = Finger.MIDDLE),
                ChordMarker.Note(fret = 2, string = 2, finger = Finger.RING)
            ),
            arrayListOf(
                ChordMarker.Open(1),
            ),
            arrayListOf(),
            arrayListOf(),
            Instrument.Ukulele,
            "G C E A"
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
            Instrument.Ukulele,
            "G C E A"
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
            Instrument.Ukulele,
            "G C E A"
        )
    )

    AppTheme {
        ChordPager(title = "Am", chordVariations = chords)
    }
}

/** Preview of the pager with guitar shapes. */
@Composable @Preview
fun ChordPagerPreview() {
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

    AppTheme {
        ChordPager(title = "Am", chordVariations = chords)
    }
}


/** Preview of the pager with a barred guitar shape. */
@Composable @Preview
fun ChordPagerBarredChordsPreview() {
    val chords = listOf(
        ChordVariation("varid1234", "Am",
            noteChordMarkers = arrayListOf(
                ChordMarker.Note(fret = 4, string = 2, finger = Finger.MIDDLE),
                ChordMarker.Note(fret = 5, string = 3, finger = Finger.RING),
                ChordMarker.Note(fret = 5, string = 4, finger = Finger.PINKY)
            ),
            openChordMarkers = arrayListOf(),
            mutedChordMarkers = arrayListOf(
                ChordMarker.Muted(6)
            ),
            barChordMarkers = arrayListOf(
                ChordMarker.Bar(fret = 3, startString = 1, endString = 5, finger = Finger.INDEX)
            ),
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

    AppTheme {
        ChordPager(title = "Am", chordVariations = chords)
    }
}
