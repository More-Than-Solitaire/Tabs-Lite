package com.gbros.tabslite.ui.tab

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.utilities.hasMicrophonePermission

/**
 * Listens to the microphone for chord following while it's on and playing and the screen is in
 * front, asking for the microphone permission the first time it's needed
 *
 * @param wantsMicrophone whether chord following is on and playing
 * @param sequence the chords being followed; listening restarts when they change (e.g. transposing)
 * @param startListening start listening; only called once the microphone permission is granted
 */
@Composable
fun ChordFollowMicrophone(
    wantsMicrophone: Boolean,
    sequence: ChordSequence,
    onMicrophonePermissionResult: (granted: Boolean) -> Unit,
    startListening: () -> Unit,
    stopListening: () -> Unit,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.hasMicrophonePermission()) }
    val currentStart by rememberUpdatedState(startListening)
    val currentStop by rememberUpdatedState(stopListening)
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result ->
        granted = result
        onMicrophonePermissionResult(result)
    }

    LaunchedEffect(wantsMicrophone) {
        if (wantsMicrophone && !context.hasMicrophonePermission()) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // listen only while the screen is resumed; restart when the chords change (e.g. transposing)
    LifecycleResumeEffect(wantsMicrophone, granted, sequence) {
        if (wantsMicrophone && context.hasMicrophonePermission()) {
            currentStart()
        }
        onPauseOrDispose { currentStop() }
    }
}
