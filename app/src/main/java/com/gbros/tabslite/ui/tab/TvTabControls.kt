package com.gbros.tabslite.ui.tab

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.versionMenuDetails
import com.gbros.tabslite.ui.common.versionMenuTitle
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.focusRing
import kotlin.math.roundToInt

/** The height of [TvTabTopBar], which the tab leaves room for above its title */
internal val TV_TOP_BAR_HEIGHT = 64.dp

/**
 * Handles [event] on a focused button that steps on while it's held: [onStep] is called for the press and as it repeats.
 * Returns whether it was the select button's, which the button's own click must not count again.
 */
internal fun stepWhileHeld(event: KeyEvent, onStep: () -> Unit): Boolean {
    if (event.key != Key.DirectionCenter && event.key != Key.Enter && event.key != Key.NumPadEnter) return false
    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount % REPEATS_PER_STEP == 0) onStep()
    return true
}

/** The favorite button's red, on the phone and the TV */
internal val FAVORITE_RED = Color(4294925653)

/**
 * The tab screen's top bar on a TV, over the tab: Back, then pinning chords, Favorites and [TvTabSettingsPanel]'s
 * button. Shown at the top of the tab ([atTop]) and while it has focus; Down from it goes back to [readingFocus].
 */
@Composable
internal fun TvTabTopBar(
    title: String,
    atTop: Boolean,
    readingFocus: FocusRequester,
    backFocus: FocusRequester,
    actionsFocus: FocusRequester,
    /** Whether the tab has chords to pin */
    showPin: Boolean,
    chordsPinned: Boolean,
    onChordsPinnedToggled: (Boolean) -> Unit,
    /** Whether the tab can go in Favorites: not one a phone sent to this TV, which isn't stored */
    canFavorite: Boolean,
    isFavorite: Boolean,
    onFavoriteClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Replaces the Back button */
    navigationIcon: (@Composable () -> Unit)? = null,
) {
    var hasFocus by remember { mutableStateOf(false) }
    val shown by animateFloatAsState(if (atTop || hasFocus) 1f else 0f, label = "tvTopBar")
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxWidth()
            .height(TV_TOP_BAR_HEIGHT)
            .graphicsLayer {
                alpha = shown
                translationY = -size.height * (1 - shown)
            }
            .onFocusChanged { hasFocus = it.hasFocus }
            // there may be nothing below to move focus to, which wouldn't leave the bar at all
            .onPreviewKeyEvent { event ->
                if (event.key != Key.DirectionDown) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) readingFocus.requestFocus()
                true
            }
            .focusGroup(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            Box(Modifier.focusRequester(backFocus).focusGroup()) {
                navigationIcon?.invoke() ?: BackButton(onClick = onNavigateBack)
            }
            Text(
                // the tab's own title is below it at the top
                text = if (atTop) "" else title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Row(Modifier.focusRequester(actionsFocus).focusGroup()) {
                if (showPin) {
                    IconToggleButton(checked = chordsPinned, onCheckedChange = onChordsPinnedToggled) {
                        Icon(
                            imageVector = ImageVector.vectorResource(if (chordsPinned) R.drawable.ic_chords_pinned else R.drawable.ic_chords),
                            contentDescription = stringResource(R.string.tab_pin_chords),
                        )
                    }
                }
                if (canFavorite) {
                    IconToggleButton(checked = isFavorite, onCheckedChange = { onFavoriteClick() }) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = stringResource(R.string.tab_favorite_button_accessibility_text),
                            tint = FAVORITE_RED,
                        )
                    }
                }
                IconButton(onClick = onSettingsClick) {
                    Icon(Icons.Default.Settings, stringResource(R.string.tab_tv_settings))
                }
            }
        }
    }
}

/** What the TV's settings panel changes; each is one of the tab screen's own events */
internal class TvTabSettingsActions(
    /** Transposes up a half step */
    val onTransposeUp: () -> Unit = {},
    /** Transposes down a half step */
    val onTransposeDown: () -> Unit = {},
    /** The keys to choose from and what picking one does, or null if none are easier */
    val keyPicker: KeyPickerState? = null,
    /** Makes the text bigger ([bigger]) or smaller by a step */
    val onZoom: (bigger: Boolean) -> Unit = {},
    /** Makes autoscroll [faster] or slower by a step */
    val onSpeedStep: (faster: Boolean) -> Unit = {},
    /** Opens the simplify chords sheet */
    val onSimplify: () -> Unit = {},
    /** Writes chords with flats, or sharps */
    val onUseFlats: (Boolean) -> Unit = {},
    /** Shows the tab with less space between its lines and sections, or not */
    val onCompactSpacing: (Boolean) -> Unit = {},
    /** Shows the tab in a monospace font, or not */
    val onMonospace: (Boolean) -> Unit = {},
    /** Opens the previous song in the playlist */
    val onPreviousSong: () -> Unit = {},
    /** Opens the next song in the playlist */
    val onNextSong: () -> Unit = {},
    /** Opens another version of the song, by its tab ID */
    val onVersion: (tabId: String) -> Unit = {},
    /** Opens the add to playlist dialog */
    val onPlaylists: () -> Unit = {},
    /** Downloads the tab again */
    val onReload: () -> Unit = {},
    /** Reports a problem with the tab */
    val onReportProblem: () -> Unit = {},
    /** Rates the tab with this many stars */
    val onRate: (stars: Int) -> Unit = {},
    /** Opens the account screen, to sign in to rate the tab */
    val onSignInToRate: () -> Unit = {},
    /** Opens the list of the artist's songs */
    val onArtist: () -> Unit = {},
)

/**
 * The tab screen's controls and menu on a TV, in a panel at the end of the screen so the tab itself shows only music;
 * [showRating] adds rating.
 */
@Composable
internal fun TvTabSettingsPanel(
    state: TabUiState,
    actions: TvTabSettingsActions,
    onDismiss: () -> Unit,
    /** Whether to offer rating the tab: it can be rated, and no phone is casting to the TV (its remote rates it) */
    showRating: Boolean = state.showRating,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                // the screen's focus ring doesn't reach a dialog, which is a window of its own
                modifier = Modifier.fillMaxHeight().widthIn(max = 420.dp).focusRing(MaterialTheme.colorScheme.primary),
            ) {
                TvTabSettings(state, actions, showRating)
            }
        }
    }
}

/** The rows of [TvTabSettingsPanel] */
@Composable
private fun TvTabSettings(state: TabUiState, actions: TvTabSettingsActions, showRating: Boolean) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (state.hasChords) {
            Stepper(
                label = stringResource(R.string.tab_remote_transpose_label),
                value = if (state.transpose > 0) "+${state.transpose}" else state.transpose.toString(),
                lessDescription = stringResource(R.string.tab_transpose_down),
                moreDescription = stringResource(R.string.tab_transpose_up),
                onLess = actions.onTransposeDown,
                onMore = actions.onTransposeUp,
                modifier = Modifier.focusRequester(first),
            )
            actions.keyPicker?.let { EasierKeys(it) }
        }
        Stepper(
            label = stringResource(R.string.tab_remote_text_size),
            value = state.fontSizeSp.roundToInt().toString(),
            lessDescription = stringResource(R.string.tab_remote_text_smaller),
            moreDescription = stringResource(R.string.tab_remote_text_bigger),
            onLess = { actions.onZoom(false) },
            onMore = { actions.onZoom(true) },
            modifier = if (state.hasChords) Modifier else Modifier.focusRequester(first),
        )
        Stepper(
            label = stringResource(R.string.tab_remote_speed_label),
            value = "%.1f".format(state.autoscroll.sliderPosition * 10),
            lessDescription = stringResource(R.string.tab_remote_speed_slower),
            moreDescription = stringResource(R.string.tab_remote_speed_faster),
            onLess = { actions.onSpeedStep(false) },
            onMore = { actions.onSpeedStep(true) },
            repeats = true,
        )
        if (state.hasChords) {
            val simplify = state.chords.simplify
            DropdownMenuItem(
                text = { Text(stringResource(if (simplify.active) simplify.shortLabelResId() else R.string.tab_simplify)) },
                onClick = actions.onSimplify,
            )
            UseFlatsMenuItem(useFlats = state.chords.useFlats, onClick = { actions.onUseFlats(!state.chords.useFlats) })
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.tab_compact_spacing)) },
            trailingIcon = { Switch(checked = state.compactSpacing, onCheckedChange = null) },
            onClick = { actions.onCompactSpacing(!state.compactSpacing) },
            modifier = Modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(state.compactSpacing)
            },
        )
        val monospace = state.fontStyle == FontStyle.Mono
        DropdownMenuItem(
            text = { Text(stringResource(R.string.tab_use_monospace)) },
            trailingIcon = { Switch(checked = monospace, onCheckedChange = null) },
            onClick = { actions.onMonospace(!monospace) },
            modifier = Modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(monospace)
            },
        )

        val playlist = state.playlist
        if (playlist != null) {
            Section(playlist.title)
            if (playlist.previousEntryId != null) {
                Item(Icons.Default.SkipPrevious, stringResource(R.string.shortcut_previous_song), actions.onPreviousSong)
            }
            if (playlist.nextEntryId != null) {
                Item(Icons.Default.SkipNext, stringResource(R.string.shortcut_next_song), actions.onNextSong)
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        if (showRating) {
            TabRating(
                myRating = state.myRating,
                canRate = state.canRate,
                onRate = actions.onRate,
                onSignInToRate = actions.onSignInToRate,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        val tab = state.tab
        if (tab != null && tab.artistId.isNotEmpty()) {
            Item(Icons.Default.Person, stringResource(R.string.tab_tv_artist_tabs, tab.artistName), actions.onArtist)
        }
        if (!state.isCopyFromPhone) {
            Item(Icons.Default.Add, stringResource(R.string.title_add_to_playlist_dialog), actions.onPlaylists)
        }
        Item(Icons.Default.Refresh, stringResource(R.string.generic_action_reload), actions.onReload)
        Item(Icons.Default.Feedback, stringResource(R.string.tab_action_report_problem), actions.onReportProblem)

        // last, since a popular song has dozens
        if (state.versionGroups.any { group -> group.versions.any { it.tabId != state.tab?.tabId } }) {
            Section(stringResource(R.string.tab_tv_versions))
            VersionGroups(state.versionGroups) { version ->
                val current = version.tabId == state.tab?.tabId
                VersionItem(version, state.versionMarks[version.tabId], current, onClick = { if (!current) actions.onVersion(version.tabId) })
            }
        }
    }
}

/** A row that shows or hides the keys to choose from below it, so they aren't in the way of the remote until asked for */
@Composable
private fun EasierKeys(state: KeyPickerState) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    DropdownMenuItem(
        text = { Text(stringResource(R.string.tab_easier_keys)) },
        trailingIcon = { Icon(if (expanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown, contentDescription = null) },
        onClick = { expanded = !expanded },
    )
    if (expanded) KeyMenuItems(state) { state.onKeyChosen(it.transpose) }
}

/** A setting changed a step at a time: [label], then − [value] +, which Left and Right move between */
@Composable
private fun Stepper(
    label: String,
    value: String,
    lessDescription: String,
    moreDescription: String,
    onLess: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whether holding a button keeps stepping, for a setting with many small steps */
    repeats: Boolean = false,
) {
    fun Modifier.held(onStep: () -> Unit) = if (repeats) onPreviewKeyEvent { stepWhileHeld(it, onStep) } else this
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 12.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = onLess, modifier = modifier.held(onLess)) { Icon(Icons.Default.Remove, lessDescription) }
        Text(value, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.width(48.dp))
        IconButton(onClick = onMore, modifier = Modifier.held(onMore)) { Icon(Icons.Default.Add, moreDescription) }
    }
}

/** A heading in the panel */
@Composable
private fun Section(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** A row that does something when selected */
@Composable
private fun Item(icon: ImageVector, text: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
    )
}

/** A row that opens a version of the song, with its rating, and a check mark if it's the [current] one */
@Composable
private fun VersionItem(version: Tab, marks: VersionMarks?, current: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(versionMenuTitle(version))
                    VersionMarkIcons(marks)
                }
                val details = versionMenuDetails(version)
                if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        leadingIcon = { Icon(if (current) Icons.Default.Check else Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
        trailingIcon = if (version.votes > 0) {
            { Text("%.1f ★".format(version.rating)) }
        } else null,
        onClick = onClick,
        modifier = Modifier.semantics { selected = current },
    )
}

/** Preview of the panel's rows for a transposed tab in a playlist. */
@Composable @Preview(widthDp = 420, heightDp = 900)
private fun TvTabSettingsPreview() {
    AppTheme {
        Surface {
            TvTabSettings(
                state = TabUiState(
                    transpose = 2,
                    fontSizeSp = 24f,
                    playlist = TabPlaylistUiState(title = "Sunday set", nextEntryId = 3, previousEntryId = null),
                    versionGroups = listOf(VersionGroup(NewTabKind.Chords, listOf(Tab(tabId = "1", version = 1), Tab(tabId = "2", version = 2, rating = 4.6, votes = 120)))),
                    tab = Tab(tabId = "1", version = 1),
                ),
                actions = TvTabSettingsActions(),
                showRating = true,
            )
        }
    }
}
