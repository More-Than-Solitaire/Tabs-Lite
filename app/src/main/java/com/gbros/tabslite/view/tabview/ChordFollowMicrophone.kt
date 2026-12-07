package com.gbros.tabslite.view.tabview

import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gbros.tabslite.utilities.hasMicrophonePermission
import com.gbros.tabslite.viewmodel.TabViewModel

/**
 * Listens to the microphone for chord following while it's on and playing and the screen is in
 * front, asking for the microphone permission the first time it's needed
 */
@Composable
fun ChordFollowMicrophone(viewModel: TabViewModel) {
    val context = LocalContext.current
    val wantsMicrophone by viewModel.wantsMicrophone.observeAsState(false)
    val sequence by viewModel.chordSequence.observeAsState()
    var granted by remember { mutableStateOf(context.hasMicrophonePermission()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result ->
        granted = result
        viewModel.onMicrophonePermissionResult(result)
    }

    LaunchedEffect(wantsMicrophone) {
        if (wantsMicrophone && !context.hasMicrophonePermission()) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // listen only while the screen is resumed; restart when the chords change (e.g. transposing)
    LifecycleResumeEffect(wantsMicrophone, granted, sequence) {
        if (wantsMicrophone && context.hasMicrophonePermission()) {
            @SuppressLint("MissingPermission") // checked just above
            viewModel.startListening()
        }
        onPauseOrDispose { viewModel.stopListening() }
    }
}
