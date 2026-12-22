package com.gbros.tabslite.ui.tab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.audio.ChordFollowStatus
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabLink
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.ui.common.AddToPlaylistDialog
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.Screenshot
import kotlin.math.roundToInt

/** What the remote can ask the TV for */
class TabRemoteActions(
    /** Stop casting */
    val onStop: () -> Unit,
    /** Start (if [running]) or pause autoscroll on the TV, or Smart Scroll on the phone, which the TV follows */
    val onPlayPause: (running: Boolean) -> Unit,
    /** Scroll the TV half a page forward or back */
    val onPage: (forward: Boolean) -> Unit,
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
    /** Simplify the TV's chords to this level, where the last level shows them as written */
    val onSimplifyLevel: (level: Int) -> Unit = {},
    /** Pick timed autoscroll on the TV or Smart Scroll ([AutoscrollMode.FollowChords]) on the phone */
    val onModeChange: (AutoscrollMode) -> Unit = {},
)

/** How much of the bottom of the tab the collapsed remote covers, above the navigation bar: its handle, bar and progress line */
internal val REMOTE_BAR_HEIGHT = 16.dp + 64.dp + 3.dp

/** How wide the remote gets, so it stays within reach on a tablet, as the chord sheet does */
private val REMOTE_MAX_WIDTH = 640.dp

/** Where the remote sheet rests */
private enum class RemoteSheetValue {
    /** Just its bar, at the bottom of the tab */
    Collapsed,

    /** All its controls */
    Expanded,
}

/**
 * The remote for the TV showing the tab, as a sheet over the bottom of the tab screen: a bar with what the TV shows,
 * autoscroll's play/pause and a line of how far through the tab it is, which pulls up into all the controls, with
 * paging and autoscroll at the bottom, nearest the thumb. Lay it over the tab, which leaves [REMOTE_BAR_HEIGHT] clear.
 */
@Composable
fun TabRemoteSheet(
    state: TabUiState,
    remote: TabRemoteUiState,
    actions: TabRemoteActions,
    /** Whether it shows all its controls, or only its bar */
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onPlaylistEntry: (entryId: Int?) -> Unit = {},
    onSharePrivateTab: () -> Unit = {},
    menu: TabRemoteMenuActions = TabRemoteMenuActions(),
) {
    val onExpanded by rememberUpdatedState(onExpandedChange)
    val isExpanded by rememberUpdatedState(expanded)
    BackHandler(enabled = expanded) { onExpanded(false) }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val peekPx = with(density) { (REMOTE_BAR_HEIGHT + insets.calculateBottomPadding()).toPx() }
        // the tab's top stays in view, so it's clear the sheet is over it
        val maxSheetHeight = maxHeight - insets.calculateTopPadding() - 48.dp
        val wide = maxWidth > REMOTE_MAX_WIDTH + 32.dp
        // where the window is wide it sits at the end, as the chord sheet does, unless the pinned chords are there
        val landscape = TabPageLayout.isLandscape(maxWidth.value, maxHeight.value)
        val chordsInRail = state.hasChords && state.chords.isPinned(landscape) && TabPageLayout.chordsInRail(maxWidth.value, maxHeight.value)
        val atStart = wide && chordsInRail
        val endPadding = if (wide && !atStart) 16.dp + insets.calculateEndPadding(layoutDirection) else 0.dp
        val startPadding = if (atStart) 16.dp + insets.calculateStartPadding(layoutDirection) else 0.dp

        val sheet = remember { AnchoredDraggableState(if (expanded) RemoteSheetValue.Expanded else RemoteSheetValue.Collapsed) }
        var sheetHeightPx by remember { mutableIntStateOf(0) }
        val collapsedOffset = (sheetHeightPx - peekPx).coerceAtLeast(0f)
        LaunchedEffect(sheet, collapsedOffset) {
            // before it's measured both would be at 0, and it would settle on whichever came first
            if (sheetHeightPx == 0) return@LaunchedEffect
            // where it was asked to be, not whichever new anchor is nearest the old offset, which turning the phone
            // could make the other one
            sheet.updateAnchors(
                DraggableAnchors {
                    RemoteSheetValue.Expanded at 0f
                    RemoteSheetValue.Collapsed at collapsedOffset
                },
                if (isExpanded) RemoteSheetValue.Expanded else RemoteSheetValue.Collapsed,
            )
        }
        LaunchedEffect(sheet, expanded) {
            val target = if (expanded) RemoteSheetValue.Expanded else RemoteSheetValue.Collapsed
            if (sheet.targetValue != target) sheet.animateTo(target)
        }
        LaunchedEffect(sheet) {
            snapshotFlow { sheet.settledValue }.collect { onExpanded(it == RemoteSheetValue.Expanded) }
        }
        val offset = sheet.offset.takeUnless { it.isNaN() } ?: if (expanded) 0f else collapsedOffset
        val openFraction = if (collapsedOffset > 0f) 1f - offset / collapsedOffset else if (expanded) 1f else 0f

        Surface(
            modifier = Modifier
                .align(
                    when {
                        atStart -> Alignment.BottomStart
                        wide -> Alignment.BottomEnd
                        else -> Alignment.BottomCenter
                    },
                )
                .padding(start = startPadding, end = endPadding)
                .width(minOf(maxWidth, REMOTE_MAX_WIDTH))
                .heightIn(max = maxSheetHeight)
                .onSizeChanged { sheetHeightPx = it.height }
                .offset { IntOffset(0, offset.roundToInt()) },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 8.dp,
        ) {
            Column {
                Column(
                    modifier = Modifier
                        .anchoredDraggable(sheet, Orientation.Vertical)
                        .clickable(onClickLabel = stringResource(if (expanded) R.string.tab_remote_collapse else R.string.tab_remote_expand)) {
                            onExpanded(!expanded)
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 8.dp, bottom = 4.dp)
                            .size(width = 32.dp, height = 4.dp)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), CircleShape),
                    )
                    RemoteBar(state, remote, actions, showMenu = expanded, onSharePrivateTab = onSharePrivateTab, menu = menu)
                    // only shows how far the TV is: the tab on the phone is the way to move it
                    val progressDescription = stringResource(R.string.tab_remote_progress)
                    LinearProgressIndicator(
                        progress = { remote.tv?.progress ?: 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .semantics { contentDescription = progressDescription },
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                }
                // below the screen while collapsed, where TalkBack shouldn't find them
                val controls = Modifier
                    .graphicsLayer { alpha = openFraction }
                    .then(if (openFraction == 0f) Modifier.clearAndSetSemantics {} else Modifier)
                Column(
                    modifier = controls
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    RemoteStatus(state, remote, actions)
                    CapoAndTuning(state, remote)
                    ViewControls(state, remote, actions)
                    PlaylistControls(state, onPlaylistEntry)
                }
                // what's used most stays in reach when the rest has to scroll (a phone on its side)
                Column(
                    modifier = controls.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PlaybackControls(state, remote, actions)
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)))
            }
        }
    }
}

/** The bar the remote collapses to: what the TV shows and autoscroll's play/pause, and when [showMenu] the Cast button and menu */
@Composable
private fun RemoteBar(
    state: TabUiState,
    remote: TabRemoteUiState,
    actions: TabRemoteActions,
    showMenu: Boolean,
    onSharePrivateTab: () -> Unit,
    menu: TabRemoteMenuActions,
) {
    val tv = remote.tv
    // the TV's, in case somebody picked another tab there
    val tabId = tv?.tabId ?: state.tab?.tabId
    val title = tv?.title ?: state.tab?.songName.orEmpty()
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Cast, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = when {
                    remote.waitingForApp -> stringResource(R.string.cast_open_app_on, remote.tvName)
                    remote.connecting -> stringResource(R.string.tab_remote_connecting, remote.tvName)
                    remote.reconnecting -> stringResource(R.string.tab_remote_reconnecting, remote.tvName)
                    remote.ready -> stringResource(R.string.tab_remote_casting_to, remote.tvName)
                    else -> stringResource(R.string.tab_remote_waiting)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showMenu) {
            EditionServices.CastButton()
            RemoteMenu(state, menu, title, tabId, onSharePrivateTab)
        } else {
            val running = state.castAutoscrollRunning
            IconButton(onClick = { actions.onPlayPause(!running) }, enabled = remote.ready) {
                Icon(
                    imageVector = if (running) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = stringResource(if (running) R.string.tab_remote_pause else R.string.tab_remote_play),
                )
            }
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
)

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
                    remote.waitingForApp -> stringResource(R.string.cast_open_app_on, remote.tvName)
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

/** Smart Scroll and autoscroll's speed, then paging and play/pause, at the bottom where the thumb is */
@Composable
private fun PlaybackControls(state: TabUiState, remote: TabRemoteUiState, actions: TabRemoteActions) {
    val tv = remote.tv
    val smartScroll = state.castFollowsChords
    if (state.autoscroll.canFollowChords && remote.scrollsWith(state.tab?.tabId)) {
        SmartScrollChip(state, smartScroll, actions)
    }
    tv?.autoscrollSpeed?.takeUnless { smartScroll }?.let { speed ->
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

    val running = state.castAutoscrollRunning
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
}

/**
 * Turns Smart Scroll on or off: the phone listens and follows the chords, and the TV follows the phone. While it
 * runs it says whether it's found the player's place.
 */
@Composable
private fun SmartScrollChip(state: TabUiState, on: Boolean, actions: TabRemoteActions) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilterChip(
            selected = on,
            onClick = { actions.onModeChange(if (on) AutoscrollMode.Timed else AutoscrollMode.FollowChords) },
            label = { Text(stringResource(R.string.tab_remote_smart_scroll)) },
            leadingIcon = { Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
        )
        if (on && !state.autoscroll.paused) {
            Text(
                text = stringResource(
                    when (state.autoscroll.followStatus) {
                        ChordFollowStatus.Following -> R.string.chord_follow_status_following
                        ChordFollowStatus.Lost -> R.string.chord_follow_status_lost
                        else -> R.string.chord_follow_status_listening
                    },
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The TV's key and text size, and how it shows chords */
@Composable
private fun ViewControls(state: TabUiState, remote: TabRemoteUiState, actions: TabRemoteActions) {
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
    if (tv?.chords?.isNotEmpty() ?: state.hasChords) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            SimplifyChip(tv, enabled = remote.ready, actions = actions)
            val useFlats = tv?.useFlats ?: state.chords.useFlats
            FilterChip(
                selected = useFlats,
                onClick = { actions.onUseFlats(!useFlats) },
                enabled = remote.ready,
                label = { Text(stringResource(R.string.tab_use_flats)) },
            )
        }
    }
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

/** A slider for something the TV says ([tvValue]), which stays under the finger while dragged and where it was left until the TV says something new */
@Composable
private fun RemoteSlider(
    tvValue: Float,
    description: String,
    enabled: Boolean,
    onRelease: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragged by remember { mutableStateOf(tvValue) }
    var left by remember(tvValue) { mutableStateOf<Float?>(null) }
    Slider(
        value = if (dragging) dragged else left ?: tvValue,
        onValueChange = {
            dragging = true
            dragged = it
        },
        onValueChangeFinished = {
            dragging = false
            left = dragged
            onRelease(dragged)
        },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = description },
        enabled = enabled,
    )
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

/** Preview of the remote with the TV showing the tab, pulled up over it. */
@Composable
@PhoneAndTabletPreviews
private fun TabRemoteSheetPreview() {
    AppTheme {
        TabRemoteSheet(
            state = TabUiState(playlist = TabPlaylistUiState(title = "Campfire", nextEntryId = 2)),
            remote = TabRemoteUiState(
                tvName = "Living room TV",
                tv = CastTvMessage.State(tabId = "1", title = "Wonderwall", transpose = 2, autoscroll = true, autoscrollSpeed = 0.4f, progress = 0.4f),
            ),
            actions = PREVIEW_ACTIONS,
            expanded = true,
            onExpandedChange = {},
        )
    }
}

/** Preview of the remote collapsed to its bar, connecting to the TV. */
@Composable
@PhoneAndTabletPreviews
private fun TabRemoteSheetCollapsedPreview() {
    AppTheme {
        TabRemoteSheet(
            state = TabUiState(),
            remote = TabRemoteUiState(tvName = "Living room TV", connecting = true),
            actions = PREVIEW_ACTIONS,
            expanded = false,
            onExpandedChange = {},
        )
    }
}

/** Actions that do nothing, for previews */
private val PREVIEW_ACTIONS = TabRemoteActions({}, {}, {}, {}, {}, {}, {}, {}, {})
