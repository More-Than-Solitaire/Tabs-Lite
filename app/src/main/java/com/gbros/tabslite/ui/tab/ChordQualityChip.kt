package com.gbros.tabslite.ui.tab

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordCommonness
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A kind of chord, shown on C with its suffix in bold ("C**maj7**"), that's selected while [kept]; tapping calls
 * [onClick] and a long press explains the kind, even while disabled.
 */
@Composable
fun ChordQualityChip(
    quality: ChordQuality,
    notation: ChordNotation,
    kept: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    var showInfo by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val infoLabel = stringResource(R.string.simplify_quality_info_action)
    val onLongPress = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        showInfo = true
    }
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    FilterChip(
        selected = kept,
        onClick = onClick,
        label = { Text(chordLabel(quality, notation)) },
        enabled = enabled,
        modifier = Modifier
            .onLongPress { currentOnLongPress() }
            .semantics { onLongClick(label = infoLabel) { onLongPress(); true } },
    )
    if (showInfo) {
        ChordQualityInfoDialog(quality, notation, onDismiss = { showInfo = false })
    }
}

/** The chord on C, with its suffix (what makes it this kind of chord) in bold */
private fun chordLabel(quality: ChordQuality, notation: ChordNotation): AnnotatedString {
    val root = notation.display("C")
    val chord = notation.display("C" + quality.suffix)
    return buildAnnotatedString {
        // chip labels are medium weight, so the root is normal weight to make the bold suffix stand out
        withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(root) }
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(chord.removePrefix(root)) }
    }
}

/** What a kind of chord is, what it's used for and how common it is */
@Composable
private fun ChordQualityInfoDialog(quality: ChordQuality, notation: ChordNotation, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(chordLabel(quality, notation)) },
        text = {
            Column {
                Text(stringResource(quality.nameResId()), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(quality.descriptionResId()))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(quality.commonness.resId()), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_done)) }
        },
    )
}

/**
 * Calls [onLongPress] when the element is held for the long press timeout without moving, then swallows the
 * rest of the gesture so the element's own click doesn't happen; works on disabled elements too.
 */
private fun Modifier.onLongPress(onLongPress: () -> Unit): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var ended = false
            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    if (!change.pressed || moved || change.isConsumed) break
                }
                ended = true
            }
            if (ended) return@awaitEachGesture
            onLongPress()
            // swallow the rest of the gesture, so lifting the finger doesn't toggle the chip
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
)

/** The name of this kind of chord. */
@StringRes
private fun ChordQuality.nameResId(): Int = when (this) {
    ChordQuality.MAJOR -> R.string.chord_quality_major
    ChordQuality.MINOR -> R.string.chord_quality_minor
    ChordQuality.DOM7 -> R.string.chord_quality_dom7
    ChordQuality.MIN7 -> R.string.chord_quality_min7
    ChordQuality.MAJ7 -> R.string.chord_quality_maj7
    ChordQuality.SUS4 -> R.string.chord_quality_sus4
    ChordQuality.SUS2 -> R.string.chord_quality_sus2
    ChordQuality.DIM -> R.string.chord_quality_dim
    ChordQuality.AUG -> R.string.chord_quality_aug
    ChordQuality.POWER -> R.string.chord_quality_power
    ChordQuality.SIX -> R.string.chord_quality_six
    ChordQuality.MINOR_SIX -> R.string.chord_quality_minor_six
    ChordQuality.ADD9 -> R.string.chord_quality_add9
    ChordQuality.SEVEN_SUS4 -> R.string.chord_quality_seven_sus4
    ChordQuality.MIN_MAJ7 -> R.string.chord_quality_min_maj7
    ChordQuality.DIM7 -> R.string.chord_quality_dim7
    ChordQuality.HALF_DIM -> R.string.chord_quality_half_dim
}

/** What this kind of chord is and what it's used for. */
@StringRes
private fun ChordQuality.descriptionResId(): Int = when (this) {
    ChordQuality.MAJOR -> R.string.chord_quality_major_description
    ChordQuality.MINOR -> R.string.chord_quality_minor_description
    ChordQuality.DOM7 -> R.string.chord_quality_dom7_description
    ChordQuality.MIN7 -> R.string.chord_quality_min7_description
    ChordQuality.MAJ7 -> R.string.chord_quality_maj7_description
    ChordQuality.SUS4 -> R.string.chord_quality_sus4_description
    ChordQuality.SUS2 -> R.string.chord_quality_sus2_description
    ChordQuality.DIM -> R.string.chord_quality_dim_description
    ChordQuality.AUG -> R.string.chord_quality_aug_description
    ChordQuality.POWER -> R.string.chord_quality_power_description
    ChordQuality.SIX -> R.string.chord_quality_six_description
    ChordQuality.MINOR_SIX -> R.string.chord_quality_minor_six_description
    ChordQuality.ADD9 -> R.string.chord_quality_add9_description
    ChordQuality.SEVEN_SUS4 -> R.string.chord_quality_seven_sus4_description
    ChordQuality.MIN_MAJ7 -> R.string.chord_quality_min_maj7_description
    ChordQuality.DIM7 -> R.string.chord_quality_dim7_description
    ChordQuality.HALF_DIM -> R.string.chord_quality_half_dim_description
}

/** How common this is, as shown in the chord kind's explanation. */
@StringRes
private fun ChordCommonness.resId(): Int = when (this) {
    ChordCommonness.VERY_COMMON -> R.string.chord_commonness_very_common
    ChordCommonness.COMMON -> R.string.chord_commonness_common
    ChordCommonness.UNCOMMON -> R.string.chord_commonness_uncommon
    ChordCommonness.RARE -> R.string.chord_commonness_rare
}

/** Preview of the explanation of maj7 chords. */
@Composable @Preview(showBackground = true)
private fun ChordQualityInfoDialogPreview() {
    AppTheme {
        ChordQualityInfoDialog(ChordQuality.MAJ7, ChordNotation.English, onDismiss = {})
    }
}
