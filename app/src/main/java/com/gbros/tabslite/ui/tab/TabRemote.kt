package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme

/** What the remote can ask the TV for */
class TabRemoteActions(
    val onStop: () -> Unit,
    val onPlayPause: (running: Boolean) -> Unit,
    val onPage: (forward: Boolean) -> Unit,
    val onSeek: (Float) -> Unit,
    val onTranspose: (halfSteps: Int) -> Unit,
    val onSimplify: (enabled: Boolean) -> Unit,
    val onZoom: (bigger: Boolean) -> Unit,
    val onSpeed: (Float) -> Unit,
    val onRetry: () -> Unit,
)

/**
 * The tab screen while the phone controls a TV that shows the tab: the tab itself is on the TV, so
 * this has what you reach for while playing: autoscroll, paging, the position in the tab, the key,
 * the next song of the playlist and the chord fingerings. It shows what the TV says it shows
 * ([TabRemoteUiState.tv]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabRemote(
    state: TabUiState,
    remote: TabRemoteUiState,
    actions: TabRemoteActions,
    onNavigateBack: () -> Unit,
    onChordClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onPlaylistEntry: (entryId: Int?) -> Unit = {},
) {
    val tv = remote.tv
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.safeDrawingPadding()) {
            TopAppBar(
                title = {
                    Text(
                        // the TV's, in case somebody picked another tab there
                        text = tv?.title ?: state.tab?.songName.orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.generic_action_back))
                    }
                },
                actions = { EditionServices.CastButton() },
            )
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                // a phone on its side has no room for everything in one column
                val sideBySide = maxWidth > maxHeight && maxHeight < 480.dp
                val padding = Modifier.padding(horizontal = 16.dp)
                if (sideBySide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        ScrollingColumn(Modifier.weight(1f).then(padding)) {
                            RemoteStatus(state, remote, actions)
                            PlaybackControls(tv, actions)
                        }
                        ScrollingColumn(Modifier.weight(1f).then(padding)) { ViewControls(state, tv, actions, onPlaylistEntry) }
                    }
                } else {
                    ScrollingColumn(Modifier.fillMaxSize().then(padding)) {
                        RemoteStatus(state, remote, actions)
                        PlaybackControls(tv, actions)
                        ViewControls(state, tv, actions, onPlaylistEntry)
                    }
                }
            }

            if (state.chords.pinned && state.hasChords) {
                PinnedChords(
                    chords = state.chords.pinnedVariations,
                    pianoChords = state.chords.pinnedPianoChords,
                    instrument = state.chords.instrument,
                    notation = state.chords.chordNotation,
                    onChordClick = onChordClick,
                )
            } else {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ScrollingColumn(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** Which TV shows the tab, or what it's waiting for or went wrong, with a button to try again */
@Composable
private fun RemoteStatus(state: TabUiState, remote: TabRemoteUiState, actions: TabRemoteActions) {
    val tv = remote.tv
    // a TV that took longer than expected may still have opened it
    val problem = remote.problem.takeIf { tv?.tabId == null || tv.tabId != state.tab?.tabId }
    val waiting = remote.reconnecting || (tv?.tabId == null && problem == null)
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    remote.reconnecting -> stringResource(R.string.tab_remote_reconnecting, remote.tvName)
                    problem != null -> stringResource(problem.stringRes())
                    waiting -> stringResource(R.string.tab_remote_waiting)
                    else -> stringResource(R.string.tab_remote_casting_to, remote.tvName)
                },
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            if (problem != null && !remote.reconnecting) {
                TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.tab_remote_retry)) }
            }
            TextButton(onClick = actions.onStop) { Text(stringResource(R.string.tab_remote_stop)) }
        }
        if (waiting) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

/** Where the tab is scrolled to, paging, and autoscroll with its speed */
@Composable
private fun PlaybackControls(tv: CastTvMessage.State?, actions: TabRemoteActions) {
    RemoteSlider(
        tvValue = tv?.progress ?: 0f,
        description = stringResource(R.string.tab_remote_progress),
        onChange = actions.onSeek,
        onRelease = actions.onSeek,
    )

    val running = tv?.autoscroll == true
    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { actions.onPage(false) }, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.tab_remote_page_up), Modifier.size(36.dp))
        }
        FilledIconButton(onClick = { actions.onPlayPause(!running) }, modifier = Modifier.size(80.dp)) {
            Icon(
                imageVector = if (running) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = stringResource(if (running) R.string.tab_remote_pause else R.string.tab_remote_play),
                modifier = Modifier.size(44.dp),
            )
        }
        IconButton(onClick = { actions.onPage(true) }, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.tab_remote_page_down), Modifier.size(36.dp))
        }
    }

    tv?.autoscrollSpeed?.let { speed ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Speed, contentDescription = null)
            RemoteSlider(
                tvValue = speed,
                description = stringResource(R.string.tab_remote_speed),
                onRelease = actions.onSpeed,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The key, the text size, simpler chords, the chord being played, and the next song */
@Composable
private fun ViewControls(state: TabUiState, tv: CastTvMessage.State?, actions: TabRemoteActions, onPlaylistEntry: (entryId: Int?) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { actions.onTranspose(-1) }) {
            Icon(Icons.Default.Remove, stringResource(R.string.tab_remote_transpose_down))
        }
        Text(
            text = stringResource(R.string.tab_transpose, tv?.transpose ?: state.transpose),
            style = MaterialTheme.typography.titleMedium,
        )
        IconButton(onClick = { actions.onTranspose(1) }) {
            Icon(Icons.Default.Add, stringResource(R.string.tab_remote_transpose_up))
        }
        Spacer(Modifier.size(16.dp))
        IconButton(onClick = { actions.onZoom(false) }) {
            Icon(Icons.Default.TextDecrease, stringResource(R.string.tab_remote_text_smaller))
        }
        IconButton(onClick = { actions.onZoom(true) }) {
            Icon(Icons.Default.TextIncrease, stringResource(R.string.tab_remote_text_bigger))
        }
    }
    if (state.hasChords) {
        FilterChip(
            selected = tv?.simplify == true,
            onClick = { actions.onSimplify(tv?.simplify != true) },
            label = { Text(stringResource(R.string.tab_simplify)) },
        )
    }
    tv?.currentChord?.let { chord ->
        Text(stringResource(R.string.tab_remote_current_chord), style = MaterialTheme.typography.labelMedium)
        Text(chord, style = MaterialTheme.typography.displaySmall)
    }
    state.playlist?.let { playlist ->
        TabPlaylistNavigation(
            title = playlist.title,
            nextSongButtonEnabled = playlist.nextEntryId != null,
            previousSongButtonEnabled = playlist.previousEntryId != null,
            onNextSongClick = { onPlaylistEntry(playlist.nextEntryId) },
            onPreviousSongClick = { onPlaylistEntry(playlist.previousEntryId) },
        )
    }
}

/**
 * A slider for something the TV says ([tvValue]). It stays under the finger while dragged, and where
 * it was left until the TV says something new, rather than jumping to what the TV last said.
 */
@Composable
private fun RemoteSlider(
    tvValue: Float,
    description: String,
    onRelease: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit = {},
) {
    var dragging by remember { mutableStateOf(false) }
    var dragged by remember { mutableStateOf(tvValue) }
    var left by remember(tvValue) { mutableStateOf<Float?>(null) }
    Slider(
        value = if (dragging) dragged else left ?: tvValue,
        onValueChange = {
            dragging = true
            dragged = it
            onChange(it)
        },
        onValueChangeFinished = {
            dragging = false
            left = dragged
            onRelease(dragged)
        },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = description },
    )
}

@Composable
@PhoneAndTabletPreviews
private fun TabRemotePreview() {
    AppTheme {
        TabRemote(
            state = TabUiState(playlist = TabPlaylistUiState(title = "Campfire", nextEntryId = 2)),
            remote = TabRemoteUiState(
                tvName = "Living room TV",
                tv = CastTvMessage.State(tabId = "1", title = "Wonderwall", transpose = 2, autoscroll = true, autoscrollSpeed = 0.4f, progress = 0.4f, currentChord = "Em7"),
            ),
            actions = TabRemoteActions({}, {}, {}, {}, {}, {}, {}, {}, {}),
            onNavigateBack = {},
            onChordClick = {},
        )
    }
}
