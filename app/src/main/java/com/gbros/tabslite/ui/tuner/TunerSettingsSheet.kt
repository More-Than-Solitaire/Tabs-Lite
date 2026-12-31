package com.gbros.tabslite.ui.tuner

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.ui.common.ProNeededPrompt
import kotlin.math.roundToInt

/** Tuner settings: reference pitch (Pro, left out if not [showA4], without Pro in this edition) and vibration */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunerSettingsSheet(
    a4Hz: Double,
    hapticsEnabled: Boolean,
    isPlus: Boolean,
    onA4Change: (Double) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onNavigateToAccount: () -> Unit,
    onDismiss: () -> Unit,
    showA4: Boolean = true,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sliderValue by remember { mutableFloatStateOf(a4Hz.toFloat()) }
    LaunchedEffect(a4Hz) { sliderValue = a4Hz.toFloat() }

    var showProNeeded by rememberSaveable { mutableStateOf(false) }
    if (showProNeeded) {
        ProNeededPrompt(feature = ProFeature.ReferencePitch, onGetPro = onNavigateToAccount, onDismiss = { showProNeeded = false })
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.navigationBarsPadding().padding(horizontal = 24.dp)) {
            Text(stringResource(R.string.tuner_action_settings), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))

            if (showA4) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tuner_settings_a4), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (!isPlus) {
                        Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.tuner_plus_locked), modifier = Modifier.size(18.dp))
                    }
                    Text(
                        text = stringResource(R.string.tuner_hz, sliderValue.roundToInt().toString()),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                Slider(
                    value = sliderValue,
                    onValueChange = { if (isPlus) sliderValue = it.roundToInt().toFloat() else showProNeeded = true },
                    onValueChangeFinished = { if (isPlus) onA4Change(sliderValue.toDouble()) },
                    valueRange = Note.MIN_A4_HZ.toFloat()..Note.MAX_A4_HZ.toFloat(),
                    steps = (Note.MAX_A4_HZ - Note.MIN_A4_HZ).toInt() - 1,
                )
                if (isPlus) {
                    TextButton(onClick = { onA4Change(Note.DEFAULT_A4_HZ) }, enabled = a4Hz != Note.DEFAULT_A4_HZ) {
                        Text(stringResource(R.string.tuner_settings_a4_reset))
                    }
                }

                Spacer(Modifier.height(8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.tuner_settings_haptics), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = hapticsEnabled, onCheckedChange = onHapticsChange)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
