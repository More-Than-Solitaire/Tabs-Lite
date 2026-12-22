package com.gbros.tabslite.ui.tab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.ui.theme.AppTheme

/** What the calibration panel's buttons do */
data class ChordCalibrationActions(
    /** The player moved on to the next chord */
    val onNext: () -> Unit = {},
    /** The player has played enough and wants the calibration worked out */
    val onDone: () -> Unit = {},
    /** The player stopped calibrating without changing anything */
    val onCancel: () -> Unit = {},
)

/**
 * The panel at the bottom of the tab while calibrating chord following, in place of the autoscroll button:
 * how to calibrate, how far along it is, and the Next chord button; Back cancels. Place it as an overlay filling the screen.
 */
@Composable
fun ChordCalibrationPanel(
    state: ChordCalibrationUiState,
    actions: ChordCalibrationActions,
    modifier: Modifier = Modifier,
    notation: ChordNotation = ChordNotation.English,
) {
    // Back stops calibrating rather than leaving the tab, which would lose what was played
    BackHandler(enabled = !state.fitting, onBack = actions.onCancel)
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.BottomCenter,
    ) {
        ElevatedCard(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.chord_follow_calibration_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (state.fitting) {
                    Text(stringResource(R.string.chord_follow_calibration_fitting), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    return@Column
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = stringResource(R.string.chord_follow_calibration_now, notation.display(state.chord)),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = state.nextChord?.let { stringResource(R.string.chord_follow_calibration_up_next, notation.display(it)) }
                            ?: stringResource(R.string.chord_follow_calibration_last_chord),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.chord_follow_calibration_instructions), style = MaterialTheme.typography.bodyMedium)
                // only until the player starts, so the panel then covers less of the tab
                if (state.chordChanges == 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.chord_follow_calibration_tips),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (state.canFinish) {
                        stringResource(R.string.chord_follow_calibration_ready)
                    } else {
                        stringResource(R.string.chord_follow_calibration_progress, state.chordChanges, state.minChordChanges)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = actions.onNext, enabled = state.nextChord != null, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Text(stringResource(R.string.chord_follow_calibration_next), style = MaterialTheme.typography.titleMedium)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = actions.onCancel) { Text(stringResource(R.string.generic_action_cancel)) }
                    TextButton(onClick = actions.onDone, enabled = state.canFinish) {
                        Text(stringResource(R.string.chord_follow_calibration_done))
                    }
                }
            }
        }
    }
}

/** Preview of the panel early in calibrating */
@Preview(showBackground = true)
@Composable
private fun ChordCalibrationPanelPreview() {
    AppTheme {
        ChordCalibrationPanel(ChordCalibrationUiState(chord = "G", nextChord = "Cadd9"), ChordCalibrationActions())
    }
}

/** Preview of the panel once there's enough to finish */
@Preview(showBackground = true)
@Composable
private fun ChordCalibrationPanelReadyPreview() {
    AppTheme {
        ChordCalibrationPanel(ChordCalibrationUiState(chord = "Em7", nextChord = "D", chordChanges = 7, canFinish = true), ChordCalibrationActions())
    }
}

/** Preview of the panel while the calibration is worked out */
@Preview(showBackground = true)
@Composable
private fun ChordCalibrationPanelFittingPreview() {
    AppTheme {
        ChordCalibrationPanel(ChordCalibrationUiState(chordChanges = 7, canFinish = true, fitting = true), ChordCalibrationActions())
    }
}
