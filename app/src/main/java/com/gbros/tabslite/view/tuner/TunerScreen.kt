package com.gbros.tabslite.view.tuner

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.TunerReading
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.KeepScreenOn
import com.gbros.tabslite.viewmodel.TunerViewModel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TUNER_ROUTE = "tuner"

fun NavController.navigateToTuner() {
    navigate(TUNER_ROUTE)
}

/**
 * Whether the tuner can use the microphone
 */
enum class MicrophonePermission {
    Granted,
    NotRequested,
    Denied,

    /**
     * Denied with "don't ask again"; can only be granted from the app's settings page
     */
    PermanentlyDenied,
}

fun NavGraphBuilder.tunerScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAccount: () -> Unit,
) {
    composable(TUNER_ROUTE) {
        val context = LocalContext.current
        val app = context.appContainer
        val audioInput = remember { AudioInput(context) }
        val viewModel: TunerViewModel = hiltViewModel<TunerViewModel, TunerViewModel.TunerViewModelFactory> { factory ->
            factory.create(dataAccess = app.dataAccess, account = app.account, audioInput = audioInput)
        }

        var permission by rememberSaveable { mutableStateOf(if (context.hasMicrophonePermission()) MicrophonePermission.Granted else MicrophonePermission.NotRequested) }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onPermissionResult(granted)
            permission = when {
                granted -> MicrophonePermission.Granted
                context.findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true -> MicrophonePermission.Denied
                else -> MicrophonePermission.PermanentlyDenied
            }
        }

        // listen only while the screen is resumed; re-check the permission in case it was changed in settings
        LifecycleResumeEffect(permission) {
            if (context.hasMicrophonePermission()) {
                if (permission != MicrophonePermission.Granted) permission = MicrophonePermission.Granted
                @SuppressLint("MissingPermission") // checked just above
                viewModel.startListening()
            } else if (permission == MicrophonePermission.Granted) {
                permission = MicrophonePermission.NotRequested
            }
            onPauseOrDispose { viewModel.stopListening() }
        }

        KeepScreenOn()

        TunerScreen(
            viewState = viewModel,
            permission = permission,
            onNavigateBack = onNavigateBack,
            onNavigateToAccount = onNavigateToAccount,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onOpenAppSettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            onModeChange = viewModel::setMode,
            onStringClick = viewModel::selectString,
            onPlayTone = viewModel::playReferenceTone,
            onSelectTuning = viewModel::selectTuning,
            onSaveCustomTuning = viewModel::saveCustomTuning,
            onDeleteCustomTuning = viewModel::deleteCustomTuning,
            onA4Change = viewModel::setA4,
            onHapticsChange = viewModel::setHapticsEnabled,
        )
    }
}

/**
 * The instrument tuner: a scrolling pitch trail with the detected note above a row of string
 * buttons
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunerScreen(
    viewState: ITunerViewState,
    permission: MicrophonePermission,
    onNavigateBack: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onModeChange: (TunerMode) -> Unit,
    onStringClick: (Int) -> Unit,
    onPlayTone: (stringIndex: Int?) -> Unit,
    onSelectTuning: (Tuning) -> Unit,
    onSaveCustomTuning: (Tuning) -> Unit,
    onDeleteCustomTuning: (Tuning) -> Unit,
    onA4Change: (Double) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
) {
    val reading by viewState.reading.observeAsState(null)
    val trail by viewState.trail.observeAsState(emptyList())
    val tuning by viewState.tuning.observeAsState(TuningPresets.GUITAR_STANDARD)
    val customTunings by viewState.customTunings.observeAsState(emptyList())
    val mode by viewState.mode.observeAsState(TunerMode.Auto)
    val selectedString by viewState.selectedString.observeAsState(0)
    val tunedStrings by viewState.tunedStrings.observeAsState(emptySet())
    val a4Hz by viewState.a4Hz.observeAsState(Note.DEFAULT_A4_HZ)
    val hapticsEnabled by viewState.hapticsEnabled.observeAsState(true)
    val useFlats by viewState.useFlats.observeAsState(false)
    val isPlus by viewState.isPlus.observeAsState(false)
    val microphoneError by viewState.microphoneError.observeAsState(false)

    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var editorInstrument by remember { mutableStateOf<TunerInstrument?>(null) }
    var editingTuning by remember { mutableStateOf<Tuning?>(null) }

    // vibrate when a string reaches pitch
    val haptics = LocalHapticFeedback.current
    var previousTunedCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(tunedStrings.size) {
        if (tunedStrings.size > previousTunedCount && hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        previousTunedCount = tunedStrings.size
    }

    val activeIndex = if (mode == TunerMode.Manual) selectedString else reading?.stringIndex

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                TextButton(onClick = { showPicker = true }) {
                    Text(
                        text = stringResource(R.string.tuner_tuning_label, stringResource(tuning.instrument.nameRes), tuningName(tuning)),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.tuner_action_choose_tuning))
                }
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.generic_action_back))
                }
            },
            actions = {
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.tuner_action_settings))
                }
            }
        )

        val trailArea = @Composable { modifier: Modifier ->
            if (permission == MicrophonePermission.Granted && !microphoneError) {
                TrailWithBubble(reading = reading, trail = trail, useFlats = useFlats, modifier = modifier)
            } else {
                Box(modifier = modifier, contentAlignment = Alignment.Center) {
                    MicrophoneCard(
                        permission = permission,
                        microphoneError = microphoneError,
                        onRequestPermission = onRequestPermission,
                        onOpenAppSettings = onOpenAppSettings
                    )
                }
            }
        }
        val controls = @Composable { modifier: Modifier ->
            Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                StatusLine(reading = reading, allTuned = tunedStrings.size == tuning.strings.size && mode != TunerMode.Chromatic, useFlats = useFlats)
                Spacer(Modifier.height(12.dp))
                StringChips(
                    strings = tuning.strings,
                    useFlats = useFlats,
                    activeIndex = activeIndex,
                    tunedStrings = tunedStrings,
                    onStringClick = onStringClick,
                    onStringLongClick = { onPlayTone(it) },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                        val modes = TunerMode.entries
                        modes.forEachIndexed { index, option ->
                            SegmentedButton(
                                selected = mode == option,
                                onClick = { onModeChange(option) },
                                shape = SegmentedButtonDefaults.itemShape(index, modes.size)
                            ) {
                                Text(stringResource(option.labelRes()), maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalIconButton(onClick = { onPlayTone(null) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.tuner_action_play_tone))
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            Row(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                trailArea(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 16.dp))
                controls(Modifier.weight(1f).fillMaxHeight().padding(top = 8.dp))
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                trailArea(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp))
                Spacer(Modifier.height(8.dp))
                controls(Modifier.fillMaxWidth())
            }
        }
    }

    if (showPicker) {
        TuningPickerSheet(
            selected = tuning,
            customTunings = customTunings,
            isPlus = isPlus,
            useFlats = useFlats,
            onSelect = {
                onSelectTuning(it)
                showPicker = false
            },
            onCreateCustom = { editingTuning = null; editorInstrument = it },
            onEditCustom = { editingTuning = it; editorInstrument = it.instrument },
            onDeleteCustom = onDeleteCustomTuning,
            onNavigateToAccount = {
                showPicker = false
                onNavigateToAccount()
            },
            onDismiss = { showPicker = false }
        )
    }

    editorInstrument?.let { instrument ->
        CustomTuningEditor(
            existing = editingTuning,
            initialInstrument = instrument,
            useFlats = useFlats,
            onSave = {
                onSaveCustomTuning(it)
                editorInstrument = null
                editingTuning = null
                showPicker = false
            },
            onDismiss = {
                editorInstrument = null
                editingTuning = null
            }
        )
    }

    if (showSettings) {
        TunerSettingsSheet(
            a4Hz = a4Hz,
            hapticsEnabled = hapticsEnabled,
            isPlus = isPlus,
            onA4Change = onA4Change,
            onHapticsChange = onHapticsChange,
            onNavigateToAccount = {
                showSettings = false
                onNavigateToAccount()
            },
            onDismiss = { showSettings = false }
        )
    }
}

@Composable
private fun TrailWithBubble(reading: TunerReading?, trail: List<Float?>, useFlats: Boolean, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier) {
        val bubbleSize = if (maxHeight < 260.dp) 88.dp else 112.dp
        val bubbleCenterPx = with(LocalDensity.current) { (bubbleSize / 2 + 8.dp).toPx() }
        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("−50¢", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text("+50¢", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                PitchTrail(trail = trail, topInset = bubbleCenterPx, modifier = Modifier.fillMaxSize())
                NoteBubble(
                    reading = reading,
                    useFlats = useFlats,
                    diameter = bubbleSize,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusLine(reading: TunerReading?, allTuned: Boolean, useFlats: Boolean) {
    val status = when {
        reading == null && allTuned -> stringResource(R.string.tuner_all_strings_tuned)
        reading == null -> stringResource(R.string.tuner_status_listening)
        reading.inTune -> stringResource(R.string.tuner_status_in_tune)
        abs(reading.cents) <= 5 -> stringResource(R.string.tuner_status_almost)
        reading.cents < 0 -> stringResource(R.string.tuner_status_tune_up)
        else -> stringResource(R.string.tuner_status_tune_down)
    }
    val locale = LocalLocale.current.platformLocale
    val hz = reading?.let { stringResource(R.string.tuner_hz, String.format(locale, "%.1f", it.hz)) }

    // screen reader announcement, updated at most once a second
    val currentAnnouncement by rememberUpdatedState(reading?.let { announcement(it, useFlats) } ?: status)
    var announcement by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            announcement = currentAnnouncement
            delay(1000)
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = status,
            style = MaterialTheme.typography.titleLarge,
            color = if (reading == null) MaterialTheme.colorScheme.onSurfaceVariant else tuningColor(reading.cents.toFloat()),
            modifier = Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announcement
            }
        )
        Text(
            text = hz ?: " ",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun announcement(reading: TunerReading, useFlats: Boolean): String {
    val note = Note.nameWithOctave(reading.targetMidi, useFlats)
    val cents = reading.cents.roundToInt()
    return when {
        reading.inTune || cents == 0 -> stringResource(R.string.tuner_a11y_in_tune, note)
        cents > 0 -> pluralStringResource(R.plurals.tuner_a11y_sharp, cents, note, cents)
        else -> pluralStringResource(R.plurals.tuner_a11y_flat, -cents, note, -cents)
    }
}

@Composable
private fun MicrophoneCard(
    permission: MicrophonePermission,
    microphoneError: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer), shape = MaterialTheme.shapes.extraLarge) {
        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            if (microphoneError && permission == MicrophonePermission.Granted) {
                Text(stringResource(R.string.tuner_microphone_error), textAlign = TextAlign.Center)
                return@Column
            }
            Text(stringResource(R.string.tuner_permission_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(if (permission == MicrophonePermission.NotRequested) R.string.tuner_permission_body else R.string.tuner_permission_denied_body),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(16.dp))
            if (permission == MicrophonePermission.PermanentlyDenied) {
                OutlinedButton(onClick = onOpenAppSettings) { Text(stringResource(R.string.tuner_permission_open_settings)) }
            } else {
                Button(onClick = onRequestPermission) { Text(stringResource(R.string.tuner_permission_action)) }
            }
        }
    }
}

private fun TunerMode.labelRes(): Int = when (this) {
    TunerMode.Auto -> R.string.tuner_mode_auto
    TunerMode.Manual -> R.string.tuner_mode_manual
    TunerMode.Chromatic -> R.string.tuner_mode_chromatic
}

private fun Context.hasMicrophonePermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

//#region previews

private class TunerViewStateForTest(
    override val reading: LiveData<TunerReading?> = MutableLiveData(TunerReading(110.3, 45, 4.2, 1, inTune = false)),
    override val trail: LiveData<List<Float?>> = MutableLiveData(List(140) { i -> 30f * kotlin.math.sin(i / 10f) * (1f - i / 140f) + 4f }),
    override val tuning: LiveData<Tuning> = MutableLiveData(TuningPresets.GUITAR_STANDARD),
    override val customTunings: LiveData<List<Tuning>> = MutableLiveData(emptyList()),
    override val mode: LiveData<TunerMode> = MutableLiveData(TunerMode.Auto),
    override val selectedString: LiveData<Int> = MutableLiveData(0),
    override val tunedStrings: LiveData<Set<Int>> = MutableLiveData(setOf(0)),
    override val a4Hz: LiveData<Double> = MutableLiveData(440.0),
    override val hapticsEnabled: LiveData<Boolean> = MutableLiveData(true),
    override val useFlats: LiveData<Boolean> = MutableLiveData(false),
    override val isPlus: LiveData<Boolean> = MutableLiveData(false),
    override val microphoneError: LiveData<Boolean> = MutableLiveData(false),
) : ITunerViewState

@Composable
private fun TunerScreenForPreview(permission: MicrophonePermission) {
    AppTheme {
        Surface {
            TunerScreen(
                viewState = TunerViewStateForTest(),
                permission = permission,
                onNavigateBack = {},
                onNavigateToAccount = {},
                onRequestPermission = {},
                onOpenAppSettings = {},
                onModeChange = {},
                onStringClick = {},
                onPlayTone = {},
                onSelectTuning = {},
                onSaveCustomTuning = {},
                onDeleteCustomTuning = {},
                onA4Change = {},
                onHapticsChange = {},
            )
        }
    }
}

@Preview(widthDp = 380, heightDp = 780)
@Composable
private fun TunerScreenPreview() = TunerScreenForPreview(MicrophonePermission.Granted)

@Preview(widthDp = 380, heightDp = 780)
@Composable
private fun TunerScreenPermissionPreview() = TunerScreenForPreview(MicrophonePermission.NotRequested)

@Preview(widthDp = 800, heightDp = 380)
@Composable
private fun TunerScreenLandscapePreview() = TunerScreenForPreview(MicrophonePermission.Granted)

//#endregion
