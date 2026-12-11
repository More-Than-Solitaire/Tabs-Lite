package com.gbros.tabslite.ui.tab

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.MicrophoneRequest
import com.gbros.tabslite.utilities.hasMicrophonePermission
import com.gbros.tabslite.utilities.microphoneRequest
import com.gbros.tabslite.utilities.onMicrophonePermissionGranted
import com.gbros.tabslite.utilities.onMicrophonePermissionRefused
import com.gbros.tabslite.utilities.openAppSettings
import com.gbros.tabslite.utilities.recordMicrophonePermissionAsked

/**
 * Listens to the microphone for chord following while it's on and playing and the screen is in
 * front, asking for the microphone permission when it's needed. The first time it asks Android
 * directly; after the user refused once it explains why before asking again, and once Android
 * won't ask any more it offers to open the app's settings instead.
 *
 * @param wantsMicrophone whether chord following is on and playing
 * @param sequence the chords being followed; listening restarts when they change (e.g. transposing)
 * @param onMicrophonePermissionResult called when the user allows or refuses the microphone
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
    // the popup shown before asking (ExplainFirst) or instead of asking (OpenSettings), if any
    var popup by rememberSaveable { mutableStateOf<MicrophoneRequest?>(null) }
    var returningFromSettings by rememberSaveable { mutableStateOf(false) }
    // Android's permission dialog is open. It stays open when the activity is recreated (rotating),
    // and its result comes to the recreated launcher, so the request isn't made again meanwhile.
    var askingAndroid by rememberSaveable { mutableStateOf(false) }
    val currentStart by rememberUpdatedState(startListening)
    val currentStop by rememberUpdatedState(stopListening)
    val currentOnResult by rememberUpdatedState(onMicrophonePermissionResult)
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result ->
        askingAndroid = false
        granted = result
        if (result) context.onMicrophonePermissionGranted() else context.onMicrophonePermissionRefused()
        onMicrophonePermissionResult(result)
    }
    val askAndroid = {
        context.recordMicrophonePermissionAsked()
        askingAndroid = true
        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(wantsMicrophone) {
        // not while Android's dialog is still open (after rotating): having asked, a new request
        // would look refused before and show the popup that sends the user to settings over it
        if (wantsMicrophone && !askingAndroid && !context.hasMicrophonePermission()) {
            when (val request = context.microphoneRequest()) {
                MicrophoneRequest.Direct -> askAndroid()
                MicrophoneRequest.ExplainFirst, MicrophoneRequest.OpenSettings -> popup = request
            }
        }
    }

    // listen only while the screen is resumed; restart when the chords change (e.g. transposing)
    LifecycleResumeEffect(wantsMicrophone, granted, sequence) {
        val hasPermission = context.hasMicrophonePermission()
        if (hasPermission) context.onMicrophonePermissionGranted()
        if (returningFromSettings) {
            returningFromSettings = false
            if (hasPermission) granted = true else currentOnResult(false)
        }
        if (wantsMicrophone && hasPermission) {
            currentStart()
        }
        onPauseOrDispose { currentStop() }
    }

    popup?.let { request ->
        val refuse = {
            popup = null
            onMicrophonePermissionResult(false)
        }
        MicrophonePermissionDialog(
            openSettings = request == MicrophoneRequest.OpenSettings,
            onConfirm = {
                popup = null
                if (request == MicrophoneRequest.OpenSettings) {
                    returningFromSettings = true
                    context.openAppSettings()
                } else {
                    askAndroid()
                }
            },
            onDismiss = refuse,
        )
    }
}

/**
 * Explains why following chords needs the microphone, before asking Android for it again or, once
 * Android won't ask any more, before sending the user to the app's settings
 *
 * @param openSettings whether the confirm button opens the app's settings rather than asking
 */
@Composable
private fun MicrophonePermissionDialog(openSettings: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Mic, contentDescription = null) },
        title = { Text(stringResource(R.string.chord_follow_permission_title)) },
        text = {
            Text(
                stringResource(
                    if (openSettings) R.string.chord_follow_permission_settings_body else R.string.chord_follow_permission_body
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(if (openSettings) R.string.tuner_permission_open_settings else R.string.tuner_permission_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.generic_action_not_now))
            }
        },
    )
}

//#region previews

@Preview
@Composable
private fun MicrophonePermissionDialogPreview() {
    AppTheme {
        MicrophonePermissionDialog(openSettings = false, onConfirm = {}, onDismiss = {})
    }
}

@Preview
@Composable
private fun MicrophonePermissionDialogSettingsPreview() {
    AppTheme {
        MicrophonePermissionDialog(openSettings = true, onConfirm = {}, onDismiss = {})
    }
}

//#endregion
