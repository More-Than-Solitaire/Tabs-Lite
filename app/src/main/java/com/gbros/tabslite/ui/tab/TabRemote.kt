package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabLink
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.ui.common.AddToPlaylistDialog
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.KeepScreenOn
import com.gbros.tabslite.utilities.Screenshot

/** What the remote can ask the TV for, and the fingerings it shows itself */
class TabRemoteActions(
    /** Stop casting */
    val onStop: () -> Unit,
    /** Start (if [running]) or pause autoscroll on the TV */
    val onPlayPause: (running: Boolean) -> Unit,
    /** Scroll the TV a page forward or back */
    val onPage: (forward: Boolean) -> Unit,
    /** Scroll the TV to this far through the tab, 0 to 1 */
    val onSeek: (Float) -> Unit,
    /** Transpose by this many half steps */
    val onTranspose: (halfSteps: Int) -> Unit,
    /** Turn simplifying chords on the TV on or off */
    val onSimplify: (enabled: Boolean) -> Unit,
    /** Write chords with flats or sharps */
    val onUseFlats: (enabled: Boolean) -> Unit,
    /** Make the TV's text bigger or smaller */
    val onZoom: (bigger: Boolean) -> Unit,
    /** Set the TV's autoscroll speed, from the remote's slider (0 to 1) */
    val onSpeed: (Float) -> Unit,
    /** Try again to show the tab on the TV */
    val onRetry: () -> Unit,
    /** Pin or unpin the chords on the phone, in [landscape] or portrait, which are remembered apart */
    val onPinChords: (pinned: Boolean, landscape: Boolean) -> Unit,
    /** The user chose how many chords across the phone's chord rail is */
    val onPinnedChordColumns: (columns: Int) -> Unit = {},
    /** Simplify the TV's chords to this level, where the last level shows them as written */
    val onSimplifyLevel: (level: Int) -> Unit = {},
)

/**
 * The tab screen while the phone controls a TV showing the tab: autoscroll, paging, the position, the key, the
 * playlist and the chord fingerings, as the TV says it shows them ([TabRemoteUiState.tv]).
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
    onSharePrivateTab: () -> Unit = {},
    menu: TabRemoteMenuActions = TabRemoteMenuActions(),
    onUserMessageShown: () -> Unit = {},
) {
    val tv = remote.tv
    val hasChords = tv?.chords?.isNotEmpty() ?: state.hasChords
    KeepScreenOn()
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints {
            val landscape = TabPageLayout.isLandscape(maxWidth.value, maxHeight.value)
            val pinned = state.chords.isPinned(landscape)
            val chordsPinned = pinned && hasChords
            val chordsInRail = chordsPinned && TabPageLayout.chordsInRail(maxWidth.value, maxHeight.value)
            val onPinChords = { pin: Boolean -> actions.onPinChords(pin, landscape) }
            // a phone on its side has no room for everything in one column
            val sideBySide = maxWidth > maxHeight && maxHeight < 480.dp
            val maxRailWidth = maxWidth / 2
            val railColumns = TabPageLayout.maxChordRailColumns(minOf(maxWidth, maxHeight).value)
            Row {
                // the rail leaves room for the system bars on its side itself
                val sides = if (chordsInRail) WindowInsetsSides.Vertical + WindowInsetsSides.Start else WindowInsetsSides.Vertical + WindowInsetsSides.Horizontal
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(sides)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    RemoteTopBar(state, remote, onNavigateBack, onSharePrivateTab, menu)
                    if (sideBySide) {
                        RemoteStatus(state, remote, actions, Modifier.padding(horizontal = 16.dp))
                        CapoAndTuning(state, remote)
                        Row(modifier = Modifier.weight(1f)) {
                            ScrollingColumn(Modifier.weight(1f)) { PlaybackControls(remote, actions) }
                            ScrollingColumn(Modifier.weight(1f)) {
                                ViewControls(state, remote, hasChords, pinned, onPinChords, actions)
                                PlaylistControls(state, onPlaylistEntry)
                                RemoteRating(state, remote, menu)
                            }
                        }
                    } else {
                        ScrollingColumn(Modifier.weight(1f).widthIn(max = CONTROLS_MAX_WIDTH)) {
                            RemoteStatus(state, remote, actions)
                            CapoAndTuning(state, remote)
                            PlaybackControls(remote, actions)
                            ViewControls(state, remote, hasChords, pinned, onPinChords, actions)
                            RemoteRating(state, remote, menu)
                        }
                        PlaylistControls(state, onPlaylistEntry, Modifier.widthIn(max = CONTROLS_MAX_WIDTH).padding(horizontal = 16.dp))
                        if (chordsPinned && !chordsInRail) {
                            PinnedChords(
                                chords = state.chords.pinnedVariations,
                                pianoChords = state.chords.pinnedPianoChords,
                                instrument = state.chords.instrument,
                                notation = state.chords.chordNotation,
                                // it isn't at the top of the screen, so it needs no room for the status bar
                                stuckFraction = 0f,
                                onChordClick = onChordClick,
                            )
                        }
                    }
                }
                if (chordsInRail) {
                    ChordRail(
                        chords = state.chords.pinnedVariations,
                        pianoChords = state.chords.pinnedPianoChords,
                        instrument = state.chords.instrument,
                        notation = state.chords.chordNotation,
                        maxColumns = railColumns,
                        chosenColumns = state.chords.pinnedColumns,
                        maxWidth = maxRailWidth,
                        onColumnsChange = actions.onPinnedChordColumns,
                        bottomClearance = 8.dp,
                        onChordClick = onChordClick,
                    )
                }
            }
            UserMessageSnackbarHost(message = state.userMessage, onMessageShown = onUserMessageShown)
        }
    }
}

/** The tab's capo and tuning, which the TV starts scrolled past; nothing for no capo in standard tuning, or another tab on the TV */
@Composable
private fun CapoAndTuning(state: TabUiState, remote: TabRemoteUiState) {
    val tab = state.tab ?: return
    if (remote.showsAnotherTab(tab.tabId)) return
    val lines = listOfNotNull(
        if (tab.capo > 0) stringResource(R.string.tab_capo, capoText(tab.capo)) else null,
        if (tab.tuning.isNotBlank() && tab.tuning != TabTuning.Standard.notes) stringResource(R.string.tab_tuning, tab.tuning) else null,
    )
    if (lines.isNotEmpty()) Text(text = lines.joinToString(" · "), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
}

/**
 * Rating the tab, which the TV leaves to the phone while it casts: only when the TV shows the phone's tab, since the
 * rating is the phone's tab's, and it can be rated (not private, and the edition has accounts)
 */
@Composable
private fun RemoteRating(state: TabUiState, remote: TabRemoteUiState, menu: TabRemoteMenuActions) {
    val tabId = state.tab?.tabId ?: return
    if (!state.showRating || remote.tv?.tabId != tabId) return
    TabRating(myRating = state.myRating, canRate = state.canRate, onRate = menu.onRate, onSignInToRate = menu.onSignInToRate)
}

/**
 * Whether and how far the TV simplifies chords, with a menu of the levels. A TV app that doesn't say its level gets
 * the plain on/off switch.
 */
@Composable
private fun SimplifyChip(tv: CastTvMessage.State?, enabled: Boolean, actions: TabRemoteActions) {
    val simplified = tv?.simplify == true
    val level = tv?.simplifyLevel
    // an older TV app only says whether it simplifies, so the menu couldn't show which level is on
    if (tv != null && simplified && level == null) {
        FilterChip(selected = true, onClick = { actions.onSimplify(false) }, enabled = enabled, label = { Text(stringResource(R.string.tab_simplify)) })
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = simplified,
            onClick = { expanded = true },
            enabled = enabled,
            label = { Text(stringResource(if (simplified && level != null) simplifyShortLabel(level) else R.string.tab_simplify)) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (option in 0..ChordProfile.ORIGINAL_LEVEL) {
                val chosen = if (option == ChordProfile.ORIGINAL_LEVEL) !simplified else simplified && option == level
                DropdownMenuItem(
                    text = { Text(stringResource(simplifyLevelName(option))) },
                    leadingIcon = { if (chosen) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        expanded = false
                        actions.onSimplifyLevel(option)
                    },
                )
            }
        }
    }
}

/** What the remote's menu does: with the phone's own tab, and sending feedback about casting */
class TabRemoteMenuActions(
    /** Add the tab to Favorites, or remove it */
    val onFavorite: () -> Unit = {},
    /** A playlist was picked in the add to playlist dialog */
    val onPlaylistSelected: (Playlist) -> Unit = {},
    /** Add the tab to the picked playlist */
    val onAddToPlaylist: () -> Unit = {},
    /** Create a playlist from the add to playlist dialog */
    val onCreatePlaylist: (title: String, description: String) -> Unit = { _, _ -> },
    /** Send feedback, with [email] if the user gave one and a [screenshot] of the remote if they kept it */
    val onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
    /** Rate the tab with this many stars */
    val onRate: (stars: Int) -> Unit = {},
    /** Open the account screen, to sign in to rate the tab */
    val onSignInToRate: () -> Unit = {},
)

/** How wide the controls get, so they stay within reach on a tablet */
private val CONTROLS_MAX_WIDTH = 560.dp

/** The remote's top bar: the title, the TV's name once ready, the Cast button and [RemoteMenu]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteTopBar(
    state: TabUiState,
    remote: TabRemoteUiState,
    onNavigateBack: () -> Unit,
    onSharePrivateTab: () -> Unit,
    menu: TabRemoteMenuActions,
) {
    // the TV's, in case somebody picked another tab there
    val tabId = remote.tv?.tabId ?: state.tab?.tabId
    val title = remote.tv?.title ?: state.tab?.songName.orEmpty()
    TopAppBar(
        title = {
            Column {
                Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (remote.ready) {
                    Text(
                        text = stringResource(R.string.tab_remote_casting_to, remote.tvName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.generic_action_back))
            }
        },
        actions = {
            EditionServices.CastButton()
            RemoteMenu(state, menu, title, tabId, onSharePrivateTab)
        },
    )
}

/**
 * A menu of Favorites and Add to playlist (left out while the TV shows another tab than the phone's), Share (the TV's
 * [tabId]) and Send feedback about casting.
 */
@Composable
private fun RemoteMenu(state: TabUiState, menu: TabRemoteMenuActions, title: String, tabId: String?, onSharePrivateTab: () -> Unit) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var showAddToPlaylist by rememberSaveable { mutableStateOf(false) }
    var showFeedback by rememberSaveable { mutableStateOf(false) }
    val ownTab = tabId != null && tabId == state.tab?.tabId
    IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.generic_action_more)) }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        if (ownTab) {
            DropdownMenuItem(
                text = { Text(stringResource(if (state.isFavorite) R.string.action_remove_from_favorites else R.string.action_add_to_favorites)) },
                leadingIcon = { Icon(if (state.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = null) },
                onClick = {
                    expanded = false
                    menu.onFavorite()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.title_add_to_playlist_dialog)) },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = {
                    expanded = false
                    showAddToPlaylist = true
                },
            )
        }
        if (tabId != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.generic_action_share)) },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                onClick = {
                    expanded = false
                    if (ownTab && state.sharesPrivateTab) onSharePrivateTab() else context.shareTabLink(title, TabLink.link(tabId))
                },
            )
        }
        // casting is only in the edition with Sentry, so this is always the form (never an email)
        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_action_send_feedback)) },
            leadingIcon = { Icon(Icons.Default.Feedback, contentDescription = null) },
            onClick = {
                expanded = false
                showFeedback = true
            },
        )
    }
    if (showFeedback) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title_cast),
            defaultEmail = state.accountEmail,
            isPro = state.chords.isPlus,
            onSend = { message, email, screenshot ->
                showFeedback = false
                menu.onSendFeedback(message, email, screenshot)
            },
            onDismiss = { showFeedback = false },
        )
    }
    if (showAddToPlaylist) {
        AddToPlaylistDialog(
            playlists = state.addToPlaylist.playlists,
            selectedPlaylistDropdownText = state.addToPlaylist.selected?.title,
            onSelectionChange = menu.onPlaylistSelected,
            confirmButtonEnabled = state.addToPlaylist.selected != null,
            onConfirm = {
                showAddToPlaylist = false
                menu.onAddToPlaylist()
            },
            onCreatePlaylist = menu.onCreatePlaylist,
            onDismiss = { showAddToPlaylist = false },
        )
    }
}

/** A padded column of controls that scrolls if they don't fit. */
@Composable
private fun ScrollingColumn(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** While the TV doesn't show the tab: what it's waiting for or what went wrong, with a button to stop (and one to try again after some problems) */
@Composable
private fun RemoteStatus(state: TabUiState, remote: TabRemoteUiState, actions: TabRemoteActions, modifier: Modifier = Modifier) {
    val tv = remote.tv
    // a TV that took longer than expected may still have opened it
    val problem = remote.problem.takeIf { tv?.tabId == null || tv.tabId != state.tab?.tabId }
    val waiting = remote.connecting || remote.reconnecting || (tv?.tabId == null && problem == null)
    if (!waiting && problem == null) return
    Card(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    remote.connecting -> stringResource(R.string.tab_remote_connecting, remote.tvName)
                    remote.reconnecting -> stringResource(R.string.tab_remote_reconnecting, remote.tvName)
                    problem != null -> stringResource(problem.stringRes())
                    else -> stringResource(R.string.tab_remote_waiting)
                },
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            if (problem != null && remote.canRetry) {
                TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.tab_remote_retry)) }
            }
            TextButton(onClick = actions.onStop) { Text(stringResource(R.string.tab_remote_stop)) }
        }
        if (waiting) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

/** Where the tab is scrolled to, paging, and autoscroll with its speed */
@Composable
private fun PlaybackControls(remote: TabRemoteUiState, actions: TabRemoteActions) {
    val tv = remote.tv
    RemoteSlider(
        tvValue = tv?.progress ?: 0f,
        description = stringResource(R.string.tab_remote_progress),
        enabled = remote.ready,
        thin = true,
        onChange = actions.onSeek,
        onRelease = actions.onSeek,
    )

    val running = tv?.autoscroll == true
    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(onClick = { actions.onPage(false) }, modifier = Modifier.size(64.dp), enabled = remote.ready) {
            Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.tab_remote_page_up), Modifier.size(36.dp))
        }
        FilledIconButton(onClick = { actions.onPlayPause(!running) }, modifier = Modifier.size(80.dp), enabled = remote.ready) {
            Icon(
                imageVector = if (running) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = stringResource(if (running) R.string.tab_remote_pause else R.string.tab_remote_play),
                modifier = Modifier.size(44.dp),
            )
        }
        FilledTonalIconButton(onClick = { actions.onPage(true) }, modifier = Modifier.size(64.dp), enabled = remote.ready) {
            Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.tab_remote_page_down), Modifier.size(36.dp))
        }
    }

    tv?.autoscrollSpeed?.let { speed ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.tab_remote_speed_label), style = MaterialTheme.typography.labelLarge)
            RemoteSlider(
                tvValue = speed,
                description = stringResource(R.string.tab_remote_speed),
                enabled = remote.ready,
                onRelease = actions.onSpeed,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The key, the text size, and how chords are shown */
@Composable
private fun ViewControls(
    state: TabUiState,
    remote: TabRemoteUiState,
    hasChords: Boolean,
    pinned: Boolean,
    onPinChords: (pinned: Boolean) -> Unit,
    actions: TabRemoteActions,
) {
    val tv = remote.tv
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stepper(
            label = stringResource(R.string.tab_remote_transpose_label),
            value = (tv?.takeIf { it.tabId != null }?.transpose ?: state.transpose).toString(),
            lessIcon = Icons.Default.Remove,
            lessDescription = stringResource(R.string.tab_remote_transpose_down),
            moreIcon = Icons.Default.Add,
            moreDescription = stringResource(R.string.tab_remote_transpose_up),
            enabled = remote.ready,
            onStep = { more -> actions.onTranspose(if (more) 1 else -1) },
            modifier = Modifier.weight(1f),
        )
        Stepper(
            label = stringResource(R.string.tab_remote_text_size),
            lessIcon = Icons.Default.TextDecrease,
            lessDescription = stringResource(R.string.tab_remote_text_smaller),
            moreIcon = Icons.Default.TextIncrease,
            moreDescription = stringResource(R.string.tab_remote_text_bigger),
            enabled = remote.ready,
            onStep = actions.onZoom,
            modifier = Modifier.weight(1f),
        )
    }
    if (hasChords) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            SimplifyChip(tv, enabled = remote.ready, actions = actions)
            val useFlats = tv?.useFlats ?: state.chords.useFlats
            FilterChip(
                selected = useFlats,
                onClick = { actions.onUseFlats(!useFlats) },
                enabled = remote.ready,
                label = { Text(stringResource(R.string.tab_use_flats)) },
            )
            // the fingerings are on the phone, so they don't need the TV
            FilterChip(
                selected = pinned,
                onClick = { onPinChords(!pinned) },
                label = { Text(stringResource(R.string.tab_remote_chords)) },
                leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
            )
        }
    }
}

/** A label, with the value under it if there's one to show, between buttons for less and more of it */
@Composable
private fun Stepper(
    label: String,
    lessIcon: ImageVector,
    lessDescription: String,
    moreIcon: ImageVector,
    moreDescription: String,
    enabled: Boolean,
    onStep: (more: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
) {
    Card(modifier = modifier) {
        Row(modifier = Modifier.height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onStep(false) }, enabled = enabled) { Icon(lessIcon, lessDescription) }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = if (value == null) 2 else 1, overflow = TextOverflow.Ellipsis)
                if (value != null) Text(value, style = MaterialTheme.typography.titleMedium)
            }
            IconButton(onClick = { onStep(true) }, enabled = enabled) { Icon(moreIcon, moreDescription) }
        }
    }
}

/** The playlist the tab was opened from, with its previous and next songs */
@Composable
private fun PlaylistControls(state: TabUiState, onPlaylistEntry: (entryId: Int?) -> Unit, modifier: Modifier = Modifier) {
    val playlist = state.playlist ?: return
    TabPlaylistNavigation(
        modifier = modifier,
        title = playlist.title,
        nextSongButtonEnabled = playlist.nextEntryId != null,
        previousSongButtonEnabled = playlist.previousEntryId != null,
        onNextSongClick = { onPlaylistEntry(playlist.nextEntryId) },
        onPreviousSongClick = { onPlaylistEntry(playlist.previousEntryId) },
    )
}

/**
 * A slider for something the TV says ([tvValue]), which stays under the finger while dragged and where it was left
 * until the TV says something new; [thin] draws it as a line with a round handle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteSlider(
    tvValue: Float,
    description: String,
    enabled: Boolean,
    onRelease: (Float) -> Unit,
    modifier: Modifier = Modifier,
    thin: Boolean = false,
    onChange: (Float) -> Unit = {},
) {
    var dragging by remember { mutableStateOf(false) }
    var dragged by remember { mutableStateOf(tvValue) }
    var left by remember(tvValue) { mutableStateOf<Float?>(null) }
    val value = if (dragging) dragged else left ?: tvValue
    val onValueChange: (Float) -> Unit = {
        dragging = true
        dragged = it
        onChange(it)
    }
    val onValueChangeFinished = {
        dragging = false
        left = dragged
        onRelease(dragged)
    }
    val sliderModifier = modifier.fillMaxWidth().semantics { contentDescription = description }
    if (thin) {
        val interactionSource = remember { MutableInteractionSource() }
        val sliderState = remember { SliderState(value = value) }
        sliderState.value = value
        Slider(
            state = sliderState,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = sliderModifier,
            enabled = enabled,
            interactionSource = interactionSource,
            thumb = { SliderDefaults.Thumb(interactionSource = interactionSource, enabled = enabled, thumbSize = DpSize(20.dp, 20.dp)) },
            track = {
                SliderDefaults.Track(
                    sliderState = it,
                    modifier = Modifier.height(4.dp),
                    enabled = enabled,
                    drawStopIndicator = null,
                    thumbTrackGapSize = 0.dp,
                )
            },
        )
    } else {
        Slider(value = value, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished, modifier = sliderModifier, enabled = enabled)
    }
}

/** Preview of the remote with the TV showing the tab. */
@Composable
@PhoneAndTabletPreviews
private fun TabRemotePreview() {
    AppTheme {
        TabRemote(
            state = TabUiState(playlist = TabPlaylistUiState(title = "Campfire", nextEntryId = 2)),
            remote = TabRemoteUiState(
                tvName = "Living room TV",
                tv = CastTvMessage.State(tabId = "1", title = "Wonderwall", transpose = 2, autoscroll = true, autoscrollSpeed = 0.4f, progress = 0.4f),
            ),
            actions = TabRemoteActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
            onNavigateBack = {},
            onChordClick = {},
        )
    }
}

/** Preview of the remote connecting to the TV. */
@Composable
@PhoneAndTabletPreviews
private fun TabRemoteConnectingPreview() {
    AppTheme {
        TabRemote(
            state = TabUiState(),
            remote = TabRemoteUiState(tvName = "Living room TV", connecting = true),
            actions = TabRemoteActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
            onNavigateBack = {},
            onChordClick = {},
        )
    }
}
