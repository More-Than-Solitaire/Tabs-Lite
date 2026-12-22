package com.gbros.tabslite.ui.cast

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.R
import com.gbros.tabslite.TabsLiteApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.gbros.tabslite.data.cast.CastDevice
import com.gbros.tabslite.data.cast.CastDeviceKind
import com.gbros.tabslite.data.cast.CastUiState
import com.gbros.tabslite.ui.theme.AppTheme

/** Where a TV without Google Cast opens the page that shows its code */
private const val TV_PAGE = "tabslite.com/tv/cast"

/** Whether the Apple TV app can be installed, so the picker may mention it. Set it once the app is in the App Store. */
private const val APPLE_TV_APP_RELEASED = false

/** Screens shorter than this (a phone on its side), in dp, show the TVs and the code side by side */
private const val SIDE_BY_SIDE_BELOW_HEIGHT_DP = 480

/** What the button shows without an app container to ask */
private val NOT_CASTING: StateFlow<CastUiState> = MutableStateFlow(CastUiState.Idle)

/**
 * The Cast button: opens the picker of TVs, on Android 17+ after asking for the local network permission, which finding
 * Cast TVs and reaching a TV browser over the Wi-Fi need. [tint] colors the icon.
 */
@Composable
fun CastPickerButton(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val context = LocalContext.current
    // previews and tests that render a screen alone have no app container, and so nothing to cast with
    val app = (context.applicationContext as? TabsLiteApplication)?.container
    var open by rememberSaveable { mutableStateOf(false) }
    val casting by (app?.cast?.uiState ?: NOT_CASTING).collectAsStateWithLifecycle()
    // without the permission the picker still opens, and finds nothing
    val askForLocalNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { open = true }
    IconButton(
        modifier = modifier,
        onClick = {
            if (needsLocalNetworkPermission(context)) askForLocalNetwork.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) else open = true
        },
    ) {
        Icon(
            imageVector = if (casting is CastUiState.Connected) Icons.Default.CastConnected else Icons.Default.Cast,
            contentDescription = stringResource(R.string.cast_button),
            tint = tint,
        )
    }
    if (open && app != null) {
        val viewModel = viewModel { CastPickerViewModel(app.cast) }
        DisposableEffect(viewModel) {
            viewModel.opened()
            onDispose { viewModel.closed() }
        }
        val state by viewModel.state.collectAsStateWithLifecycle()
        CastPickerDialog(
            state = state,
            onPick = viewModel::connect,
            onForget = viewModel::forget,
            onCodeChanged = viewModel::onCodeChanged,
            onConnectWithCode = viewModel::connectWithCode,
            onStop = {
                viewModel.stop()
                open = false
            },
            onDismiss = { open = false },
        )
    }
}

/** Whether this is Android 17 or later and the local network permission isn't granted */
private fun needsLocalNetworkPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 37 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED

/**
 * The TVs to cast to, and the code of a TV browser; while casting, what it casts to and the way to stop. Closes itself
 * once a session it started connects.
 */
@Composable
fun CastPickerDialog(
    state: CastPickerUiState,
    onPick: (CastDevice) -> Unit,
    onForget: (CastDevice) -> Unit,
    onCodeChanged: (String) -> Unit,
    onConnectWithCode: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    val connected = state.cast as? CastUiState.Connected
    // a session that connects while the picker is open is the one just picked
    var wasConnected by remember { mutableStateOf(connected != null) }
    LaunchedEffect(connected) {
        if (connected != null && !wasConnected) onDismiss()
        wasConnected = connected != null
    }
    // on a phone on its side the code field would be below the fold, so the TVs and the code go side by side
    val sideBySide = LocalConfiguration.current.screenHeightDp < SIDE_BY_SIDE_BELOW_HEIGHT_DP && state.connectsWithCode
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = if (sideBySide) Modifier.widthIn(max = 760.dp).padding(horizontal = 24.dp) else Modifier,
        properties = DialogProperties(usePlatformDefaultWidth = !sideBySide),
        title = { Text(if (connected != null) stringResource(R.string.cast_picker_casting_to, connected.tvName) else stringResource(R.string.cast_picker_title)) },
        // while casting there's nothing to pick, and an empty body would leave a gap under the title
        text = if (connected != null) {
            null
        } else {
            {
                if (sideBySide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) { Devices(state, onPick, onForget) }
                        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) { CodeSection(state, onCodeChanged, onConnectWithCode) }
                    }
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Devices(state, onPick, onForget)
                        if (state.connectsWithCode) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                            CodeSection(state, onCodeChanged, onConnectWithCode)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (connected != null || state.cast is CastUiState.Reconnecting) {
                TextButton(onClick = onStop) { Text(stringResource(R.string.cast_picker_stop)) }
            } else if ((state.cast as? CastUiState.Connecting)?.waitingForApp == true) {
                TextButton(onClick = onStop) { Text(stringResource(R.string.generic_action_cancel)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cast_picker_close)) } },
    )
}

/** The TVs found, or that it's looking for them */
@Composable
private fun Devices(state: CastPickerUiState, onPick: (CastDevice) -> Unit, onForget: (CastDevice) -> Unit) {
    val connecting = state.cast as? CastUiState.Connecting
    val connectingTo = connecting?.tvName
    state.devices.forEach { device ->
        Row(
            modifier = Modifier.fillMaxWidth().clickable(enabled = connectingTo == null) { onPick(device) }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Tv, contentDescription = null)
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val hint = when {
                    connecting?.waitingForApp == true && connectingTo == device.name -> R.string.cast_picker_waiting
                    device.needsOpening && connectingTo == null -> R.string.cast_picker_needs_opening
                    else -> null
                }
                if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (connectingTo == device.name) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else if (device.saved && device.needsOpening && connectingTo == null) {
                IconButton(onClick = { onForget(device) }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cast_picker_forget, device.name))
                }
            }
        }
    }
    if (state.devices.isEmpty()) {
        Row(modifier = Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(16.dp))
            Text(stringResource(R.string.cast_picker_searching), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (APPLE_TV_APP_RELEASED && state.devices.none { it.kind == CastDeviceKind.APPLE_TV }) {
        Text(stringResource(R.string.cast_picker_apple_tv_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** How to cast to a TV browser, and its code field */
@Composable
private fun CodeSection(state: CastPickerUiState, onCodeChanged: (String) -> Unit, onConnectWithCode: () -> Unit) {
    Text(stringResource(R.string.cast_picker_code_heading), style = MaterialTheme.typography.titleSmall)
    Text(
        stringResource(R.string.cast_picker_code_instructions, TV_PAGE),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
    )
    CodeField(state, onCodeChanged, onConnectWithCode)
}

/** The code field and its Connect button, with why the last code didn't connect */
@Composable
private fun CodeField(state: CastPickerUiState, onCodeChanged: (String) -> Unit, onConnectWithCode: () -> Unit) {
    // the field shows what's typed at once; the ViewModel's copy only decides whether it can connect
    var code by rememberSaveable(state.codeRevision) { mutableStateOf(state.code) }
    val connecting = state.cast is CastUiState.Connecting
    val error = when (state.codeError) {
        CastCodeError.NOT_FOUND -> stringResource(R.string.cast_picker_code_not_found)
        CastCodeError.TIMED_OUT -> stringResource(R.string.cast_picker_code_timed_out)
        CastCodeError.FAILED -> stringResource(R.string.cast_picker_code_failed)
        null -> null
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = code,
            onValueChange = {
                code = it
                onCodeChanged(it)
            },
            label = { Text(stringResource(R.string.cast_picker_code_label)) },
            singleLine = true,
            isError = error != null,
            enabled = !connecting,
            textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (state.codeComplete) onConnectWithCode() }),
            modifier = Modifier.weight(1f),
        )
        if (connecting && state.code.isNotEmpty()) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            TextButton(onClick = onConnectWithCode, enabled = state.codeComplete && !connecting) { Text(stringResource(R.string.cast_picker_connect)) }
        }
    }
    if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Preview of [CastPickerDialog] listing two TVs */
@Composable
@Preview
private fun CastPickerDialogPreview() {
    AppTheme {
        CastPickerDialog(
            state = CastPickerUiState(
                devices = listOf(CastDevice("1", "Living Room TV", CastDeviceKind.GOOGLE_CAST), CastDevice("2", "Bedroom", CastDeviceKind.GOOGLE_CAST)),
                connectsWithCode = true,
            ),
            onPick = {}, onForget = {}, onCodeChanged = {}, onConnectWithCode = {}, onStop = {}, onDismiss = {},
        )
    }
}

/** Preview of [CastPickerDialog] with an Apple TV that has the app closed */
@Composable
@Preview
private fun CastPickerDialogNeedsOpeningPreview() {
    AppTheme {
        CastPickerDialog(
            state = CastPickerUiState(devices = listOf(CastDevice("1", "Living Room", CastDeviceKind.APPLE_TV, saved = true, needsOpening = true)), connectsWithCode = true),
            onPick = {}, onForget = {}, onCodeChanged = {}, onConnectWithCode = {}, onStop = {}, onDismiss = {},
        )
    }
}

/** Preview of [CastPickerDialog] after a code no TV shows */
@Composable
@Preview
private fun CastPickerDialogCodeErrorPreview() {
    AppTheme {
        CastPickerDialog(
            state = CastPickerUiState(connectsWithCode = true, code = "ABC234", codeComplete = true, codeError = CastCodeError.NOT_FOUND),
            onPick = {}, onForget = {}, onCodeChanged = {}, onConnectWithCode = {}, onStop = {}, onDismiss = {},
        )
    }
}

/** Preview of [CastPickerDialog] while casting */
@Composable
@Preview
private fun CastPickerDialogCastingPreview() {
    AppTheme {
        CastPickerDialog(
            state = CastPickerUiState(cast = CastUiState.Connected("Living Room TV"), connectsWithCode = true),
            onPick = {}, onForget = {}, onCodeChanged = {}, onConnectWithCode = {}, onStop = {}, onDismiss = {},
        )
    }
}
