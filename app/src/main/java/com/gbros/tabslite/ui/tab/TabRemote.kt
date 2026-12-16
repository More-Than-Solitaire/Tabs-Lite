package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
)

/**
 * The tab screen while the phone controls a TV that shows the tab: the tab itself is on the TV, so
 * this has what you reach for while playing: autoscroll, paging, the position in the tab, the key,
 * and the chord fingerings. It shows what the TV says it shows ([TabRemoteUiState.tv]).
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
) {
    val tv = remote.tv
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.safeDrawingPadding()) {
            TopAppBar(
                title = {
                    Text(
                        text = state.tab?.songName.orEmpty(),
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
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (tv?.tabId == null) {
                            stringResource(R.string.tab_remote_waiting)
                        } else {
                            stringResource(R.string.tab_remote_casting_to, remote.tvName)
                        },
                        modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(onClick = actions.onStop) { Text(stringResource(R.string.tab_remote_stop)) }
                }
            }

            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val progressDescription = stringResource(R.string.tab_remote_progress)
                Slider(
                    value = tv?.progress ?: 0f,
                    onValueChange = actions.onSeek,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = progressDescription },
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
@PhoneAndTabletPreviews
private fun TabRemotePreview() {
    AppTheme {
        TabRemote(
            state = TabUiState(),
            remote = TabRemoteUiState(
                tvName = "Living room TV",
                tv = CastTvMessage.State(tabId = "1", title = "Wonderwall", transpose = 2, autoscroll = true, progress = 0.4f, currentChord = "Em7"),
            ),
            actions = TabRemoteActions({}, {}, {}, {}, {}, {}, {}),
            onNavigateBack = {},
            onChordClick = {},
        )
    }
}
