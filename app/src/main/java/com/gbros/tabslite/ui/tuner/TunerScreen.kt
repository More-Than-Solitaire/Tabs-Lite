package com.gbros.tabslite.ui.tuner

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import com.gbros.tabslite.ui.common.opaqueScreen
import kotlinx.serialization.Serializable
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.common.nameRes
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.audio.TunerReading
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.KeepScreenOn
import com.gbros.tabslite.utilities.MicrophoneRequest
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.hasMicrophonePermission
import com.gbros.tabslite.utilities.microphoneRequest
import com.gbros.tabslite.utilities.onMicrophonePermissionGranted
import com.gbros.tabslite.utilities.onMicrophonePermissionRefused
import com.gbros.tabslite.utilities.openAppSettings
import com.gbros.tabslite.utilities.recordMicrophonePermissionAsked
import com.gbros.tabslite.utilities.tryOpenUri
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The instrument tuner's route */
@Serializable
data object TunerRoute

/** Opens the tuner */
fun NavController.navigateToTuner() {
    navigate(TunerRoute)
}

/** Whether the tuner can use the microphone */
enum class MicrophonePermission {
    Granted,

    /** Not granted, and Android will show its dialog: the user hasn't refused, or only dismissed it */
    NotRequested,

    /** Refused once; Android will ask once more */
    Denied,

    /** Refused twice, so Android won't ask again; can only be granted from the app's settings page */
    PermanentlyDenied,
}

/** Whether the app has the microphone permission now, and if not, how it can still be asked for */
private fun Context.microphonePermission(): MicrophonePermission =
    if (hasMicrophonePermission()) {
        MicrophonePermission.Granted
    } else {
        when (microphoneRequest()) {
            MicrophoneRequest.Direct -> MicrophonePermission.NotRequested
            MicrophoneRequest.ExplainFirst -> MicrophonePermission.Denied
            MicrophoneRequest.OpenSettings -> MicrophonePermission.PermanentlyDenied
        }
    }

/** Registers the tuner's destination, which listens to the microphone while it's resumed */
fun NavGraphBuilder.tunerScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToTuningPicker: (TunerInstrument) -> Unit,
) {
    opaqueScreen<TunerRoute> {
        val context = LocalContext.current
        val app = context.appContainer
        val viewModel = viewModel { TunerViewModel(app.settings, app.account, app.newAudioInput(), app.newAudioOutput(), app.feedback) }
        val state by viewModel.state.collectAsStateWithLifecycle()

        var permission by remember { mutableStateOf(context.microphonePermission()) }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onPermissionResult(granted)
            if (granted) context.onMicrophonePermissionGranted() else context.onMicrophonePermissionRefused()
            permission = context.microphonePermission()
        }

        // listen only while the screen is resumed; re-check the permission in case it was changed in settings
        // or has lapsed ("Only this time", or Android resetting unused apps' permissions)
        LifecycleResumeEffect(permission) {
            if (context.hasMicrophonePermission()) {
                context.onMicrophonePermissionGranted()
                if (permission != MicrophonePermission.Granted) permission = MicrophonePermission.Granted
                @SuppressLint("MissingPermission") // checked just above
                viewModel.startListening()
            } else {
                permission = context.microphonePermission()
            }
            onPauseOrDispose { viewModel.stopListening() }
        }

        KeepScreenOn()

        TunerScreen(
            state = state,
            permission = permission,
            onNavigateBack = onNavigateBack,
            onNavigateToAccount = onNavigateToAccount,
            onNavigateToTuningPicker = onNavigateToTuningPicker,
            onRequestPermission = {
                context.recordMicrophonePermissionAsked()
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onOpenAppSettings = context::openAppSettings,
            onRetryMicrophone = {
                if (context.hasMicrophonePermission()) {
                    @SuppressLint("MissingPermission") // checked just above
                    viewModel.startListening()
                } else {
                    permission = context.microphonePermission()
                }
            },
            onModeChange = viewModel::setMode,
            onStringClick = viewModel::selectString,
            onPlayTone = viewModel::playReferenceTone,
            onA4Change = viewModel::setA4,
            onHapticsChange = viewModel::setHapticsEnabled,
            onSelectFavorite = viewModel::selectFavorite,
            onSendFeedback = viewModel::sendFeedback,
            onUserMessageShown = viewModel::onUserMessageShown,
        )
    }
}

/**
 * The instrument tuner: a scrolling pitch trail with the detected note, above or beside the string buttons, and the
 * favorite tunings to switch between if there are any
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunerScreen(
    state: TunerUiState,
    permission: MicrophonePermission,
    onNavigateBack: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToTuningPicker: (TunerInstrument) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRetryMicrophone: () -> Unit,
    onModeChange: (TunerMode) -> Unit,
    onStringClick: (Int) -> Unit,
    onPlayTone: (stringIndex: Int?) -> Unit,
    onA4Change: (Double) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onSelectFavorite: (Tuning) -> Unit,
    onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit,
    onUserMessageShown: () -> Unit,
) {
    val reading = state.reading
    val trail = state.trail
    val tuning = state.tuning
    val mode = state.mode
    val selectedString = state.selectedString
    val tunedStrings = state.tunedStrings
    val a4Hz = state.a4Hz
    val hapticsEnabled = state.hapticsEnabled
    val useFlats = state.useFlats
    val notation = state.notation
    val isPlus = state.isPlus
    val microphoneError = state.microphoneError

    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    val haptics = LocalHapticFeedback.current
    // strings tuned before this was shown (the screen was rotated, or returned to) don't count
    var previousTunedCount by remember { mutableIntStateOf(tunedStrings.size) }
    LaunchedEffect(tunedStrings.size) {
        if (tunedStrings.size > previousTunedCount && hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        previousTunedCount = tunedStrings.size
    }

    val activeIndex = if (mode == TunerMode.Manual) selectedString else reading?.stringIndex

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                TextButton(onClick = { onNavigateToTuningPicker(tuning.instrument) }) {
                    Text(
                        text = stringResource(R.string.tuner_tuning_label, stringResource(tuning.instrument.nameRes), tuningName(tuning)),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // keeps the arrow in sight beside a long name
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.tuner_action_choose_tuning))
                }
            },
            navigationIcon = { BackButton(onClick = onNavigateBack) },
            actions = {
                TunerMenu(
                    onOpenSettings = { showSettings = true },
                    onSendFeedback = {
                        if (state.sendsFeedbackByEmail) {
                            uriHandler.tryOpenUri(supportEmailUri(context, subject = "Tabs Lite feedback", about = "Screen: Tuner"))
                        } else {
                            showFeedbackSheet = true
                        }
                    }
                )
            }
        )

        val trailArea = @Composable { modifier: Modifier ->
            if (permission == MicrophonePermission.Granted && !microphoneError) {
                TrailWithBubble(reading = reading, trail = trail, useFlats = useFlats, notation = notation, modifier = modifier)
            } else {
                Box(modifier = modifier, contentAlignment = Alignment.Center) {
                    MicrophoneCard(
                        permission = permission,
                        microphoneError = microphoneError,
                        onRequestPermission = onRequestPermission,
                        onOpenAppSettings = onOpenAppSettings,
                        onRetryMicrophone = onRetryMicrophone,
                    )
                }
            }
        }
        val controls = @Composable { modifier: Modifier ->
            Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                StatusLine(reading = reading, allTuned = tunedStrings.size == tuning.strings.size && mode != TunerMode.Chromatic, useFlats = useFlats, notation = notation)
                Spacer(Modifier.height(12.dp))
                StringChips(
                    strings = tuning.strings,
                    useFlats = useFlats,
                    notation = notation,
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

        if (currentWindowSize().isWide) {
            Row(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    FavoriteTunings(favorites = state.favorites, selected = tuning, onSelect = onSelectFavorite)
                    trailArea(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp))
                }
                controls(Modifier.weight(1f).fillMaxHeight().padding(top = 8.dp))
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                FavoriteTunings(favorites = state.favorites, selected = tuning, onSelect = onSelectFavorite)
                trailArea(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp))
                Spacer(Modifier.height(8.dp))
                controls(Modifier.fillMaxWidth())
            }
        }
    }

    if (showSettings) {
        TunerSettingsSheet(
            a4Hz = a4Hz,
            hapticsEnabled = hapticsEnabled,
            isPlus = isPlus,
            showA4 = state.showA4,
            onA4Change = onA4Change,
            onHapticsChange = onHapticsChange,
            onNavigateToAccount = {
                showSettings = false
                onNavigateToAccount()
            },
            onDismiss = { showSettings = false }
        )
    }

    if (showFeedbackSheet) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title),
            defaultEmail = state.accountEmail,
            isPro = isPlus,
            onSend = { message, email, screenshot ->
                showFeedbackSheet = false
                onSendFeedback(message, email, screenshot)
            },
            onDismiss = { showFeedbackSheet = false }
        )
    }

    UserMessageSnackbarHost(message = state.userMessage, onMessageShown = onUserMessageShown)
}

/** The tuner's More button, whose menu opens the settings or sends feedback */
@Composable
private fun TunerMenu(onOpenSettings: () -> Unit, onSendFeedback: () -> Unit) {
    var showing by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { showing = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.playlist_menu_more))
        }
        DropdownMenu(expanded = showing, onDismissRequest = { showing = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tuner_action_settings)) },
                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                onClick = { showing = false; onOpenSettings() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_action_send_feedback)) },
                leadingIcon = { Icon(Icons.Default.Feedback, contentDescription = null) },
                onClick = { showing = false; onSendFeedback() },
            )
        }
    }
}

/** A scrolling row with a chip for each of the starred tunings, the [selected] one marked; nothing without any */
@Composable
private fun FavoriteTunings(favorites: List<Tuning>, selected: Tuning, onSelect: (Tuning) -> Unit) {
    if (favorites.isEmpty()) return
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(favorites, key = { it.id }) { tuning ->
            FilterChip(
                selected = tuning.id == selected.id,
                onClick = { onSelect(tuning) },
                label = { Text(stringResource(R.string.tuner_tuning_label, stringResource(tuning.instrument.nameRes), tuningName(tuning)), maxLines = 1) },
            )
        }
    }
}

/** The pitch trail with the note bubble at its top, where the newest reading is drawn */
@Composable
private fun TrailWithBubble(reading: TunerReading?, trail: List<Float?>, useFlats: Boolean, notation: ChordNotation, modifier: Modifier = Modifier) {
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
                    notation = notation,
                    diameter = bubbleSize,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                )
            }
        }
    }
}

/** What to do next (tune up, down, in tune…) and the frequency heard; screen readers hear the note and how far off it is */
@Composable
private fun StatusLine(reading: TunerReading?, allTuned: Boolean, useFlats: Boolean, notation: ChordNotation) {
    val status = when {
        reading == null && allTuned -> stringResource(R.string.tuner_all_strings_tuned)
        reading == null -> stringResource(R.string.tuner_status_listening)
        reading.inTune -> stringResource(R.string.tuner_status_in_tune)
        reading.almostInTune -> stringResource(R.string.tuner_status_almost)
        reading.cents < 0 -> stringResource(R.string.tuner_status_tune_up)
        else -> stringResource(R.string.tuner_status_tune_down)
    }
    val locale = LocalLocale.current.platformLocale
    val hz = reading?.let { stringResource(R.string.tuner_hz, String.format(locale, "%.1f", it.hz)) }

    val currentAnnouncement by rememberUpdatedState(reading?.let { announcement(it, useFlats, notation) } ?: status)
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

/** What a screen reader says for [reading]: the note, and how many cents sharp or flat it is */
@Composable
private fun announcement(reading: TunerReading, useFlats: Boolean, notation: ChordNotation): String {
    val note = Note.nameWithOctave(reading.targetMidi, useFlats, notation)
    val cents = reading.cents.roundToInt()
    return when {
        reading.inTune || cents == 0 -> stringResource(R.string.tuner_a11y_in_tune, note)
        cents > 0 -> pluralStringResource(R.plurals.tuner_a11y_sharp, cents, note, cents)
        else -> pluralStringResource(R.plurals.tuner_a11y_flat, -cents, note, -cents)
    }
}

/** Shown instead of the trail without the microphone: asks for the permission, or offers to retry after an error */
@Composable
private fun MicrophoneCard(
    permission: MicrophonePermission,
    microphoneError: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRetryMicrophone: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer), shape = MaterialTheme.shapes.extraLarge) {
        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val hasError = microphoneError && permission == MicrophonePermission.Granted
            // only the text scrolls: large text would push the button out of the card, or out of sight
            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                if (hasError) {
                    Text(stringResource(R.string.tuner_microphone_error), textAlign = TextAlign.Center)
                } else {
                    Text(stringResource(R.string.tuner_permission_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(if (permission == MicrophonePermission.NotRequested) R.string.tuner_permission_body else R.string.tuner_permission_denied_body),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            when {
                hasError -> Button(onClick = onRetryMicrophone) { Text(stringResource(R.string.generic_action_try_again)) }
                permission == MicrophonePermission.PermanentlyDenied -> OutlinedButton(onClick = onOpenAppSettings) { Text(stringResource(R.string.tuner_permission_open_settings)) }
                else -> Button(onClick = onRequestPermission) { Text(stringResource(R.string.tuner_permission_action)) }
            }
        }
    }
}

/** The string resource of this mode's name */
private fun TunerMode.labelRes(): Int = when (this) {
    TunerMode.Auto -> R.string.tuner_mode_auto
    TunerMode.Manual -> R.string.tuner_mode_manual
    TunerMode.Chromatic -> R.string.tuner_mode_chromatic
}

/** A tuner state with a reading and a trail, for the previews */
private fun tunerStateForPreview() = TunerUiState(
    reading = TunerReading(110.3, 45, 4.2, 1, inTune = false),
    trail = List(140) { i -> 30f * kotlin.math.sin(i / 10f) * (1f - i / 140f) + 4f },
    tunedStrings = setOf(0),
    a4Hz = 440.0,
    favorites = listOf(TuningPresets.GUITAR_STANDARD, TuningPresets.forInstrument(TunerInstrument.Guitar12).first()),
)

/** [TunerScreen] with [tunerStateForPreview], for the previews */
@Composable
private fun TunerScreenForPreview(permission: MicrophonePermission, microphoneError: Boolean = false) {
    AppTheme {
        Surface {
            TunerScreen(
                state = tunerStateForPreview().copy(microphoneError = microphoneError),
                permission = permission,
                onNavigateBack = {},
                onNavigateToAccount = {},
                onNavigateToTuningPicker = {},
                onRequestPermission = {},
                onOpenAppSettings = {},
                onRetryMicrophone = {},
                onModeChange = {},
                onStringClick = {},
                onPlayTone = {},
                onA4Change = {},
                onHapticsChange = {},
                onSelectFavorite = {},
                onSendFeedback = { _, _, _ -> },
                onUserMessageShown = {},
            )
        }
    }
}

/** Preview of the tuner listening */
@Preview(widthDp = 380, heightDp = 780)
@Composable
private fun TunerScreenPreview() = TunerScreenForPreview(MicrophonePermission.Granted)

/** Preview of the tuner asking for the microphone permission */
@Preview(widthDp = 380, heightDp = 780)
@Composable
private fun TunerScreenPermissionPreview() = TunerScreenForPreview(MicrophonePermission.NotRequested)

/** Preview of the tuner after a microphone error */
@Preview(widthDp = 380, heightDp = 780)
@Composable
private fun TunerScreenMicrophoneErrorPreview() = TunerScreenForPreview(MicrophonePermission.Granted, microphoneError = true)

/** Preview of the tuner in landscape */
@Preview(widthDp = 800, heightDp = 380)
@Composable
private fun TunerScreenLandscapePreview() = TunerScreenForPreview(MicrophonePermission.Granted)
