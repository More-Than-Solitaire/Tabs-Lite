package com.gbros.tabslite.ui.tab

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import com.gbros.tabslite.ui.common.TAG_SEPARATOR
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.ReviewOutcome
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabLink
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.LocalIsTv

/** What the header logs under */
private const val LOG_TAG = "TabHeader"

/** The song (1) and artist (2) placeholders in R.string.tab_title_song_by_artist */
private val TITLE_PLACEHOLDER = Regex("%([12])\\\$s")

/** "Song by Artist" for [tab] in the user's language, with the artist's name a link to [onArtistClicked]; dots until it's loaded */
@Composable
internal fun rememberTabTitle(tab: Tab?, onArtistClicked: (artistId: String, artistName: String) -> Unit): AnnotatedString {
    val songName = tab?.songName ?: "..."
    val artistName = tab?.artistName ?: "..."
    val artistId = tab?.artistId
    val titleTemplate = stringResource(R.string.tab_title_song_by_artist)
    val currentOnArtistClicked by rememberUpdatedState(onArtistClicked)
    return remember(songName, artistName, artistId, titleTemplate) {
        buildAnnotatedString {
            var start = 0
            for (placeholder in TITLE_PLACEHOLDER.findAll(titleTemplate)) {
                append(titleTemplate.substring(start, placeholder.range.first))
                start = placeholder.range.last + 1
                if (placeholder.groupValues[1] == "1") {
                    append(songName)
                    continue
                }
                withLink(
                    link = LinkAnnotation.Clickable(
                        tag = "artistId",
                        linkInteractionListener = LinkInteractionListener {
                            AppLog.d(LOG_TAG, "artist $artistId ($artistName) clicked")
                            if (!artistId.isNullOrEmpty()) {
                                currentOnArtistClicked(artistId, artistName)
                            }
                        }
                    )
                ) {
                    append(artistName)
                }
            }
            append(titleTemplate.substring(start))
        }
    }
}

/** What's above the tab's content, emitted into the list item it's called from: the top bar, the title, what's known about the tab and the user's note */
@Composable
internal fun TabHeader(
    state: TabUiState,
    title: AnnotatedString,
    chordsPinned: Boolean,
    landscape: Boolean,
    sheets: TabSheets,
    navigation: TabNavigation,
    actions: TabActions,
    chordActions: TabChordActions,
    ownTabActions: OwnTabActions,
    onReportProblem: () -> Unit,
    /** Replaces the Back button */
    navigationIcon: (@Composable () -> Unit)?,
) {
    val isTv = LocalIsTv.current
    val tab = state.tab
    // on a TV the top bar is drawn over the tab, and the rest of its controls are in the settings panel
    if (isTv) {
        Spacer(Modifier.height(TV_TOP_BAR_HEIGHT))
    } else {
        Box(modifier = Modifier.focusGroup()) {
            HeaderTopBar(state, title.toString(), chordsPinned, landscape, sheets, navigation, actions, chordActions, onReportProblem, navigationIcon)
        }
    }

    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    )
    // on a TV these are in the settings panel, so the remote's presses go to the tab
    val playlist = state.playlist
    if (playlist != null && !isTv) PlaylistNavigation(playlist, navigation)

    if (tab != null && !isTv) TabReviewStatus(state, tab, navigation, ownTabActions)

    TabDescription(
        text = tab?.versionDescription.orEmpty(),
        key = tab?.tabId.orEmpty(),
        modifier = Modifier.padding(bottom = 8.dp),
    )

    TabSummary(
        difficulty = tab?.difficulty.orEmpty(),
        tuning = tab?.tuning.orEmpty(),
        capo = tab?.capo ?: 0,
        key = tab?.tonalityName.orEmpty(),
        keyPicker = keyPicker(state, chordActions, canChoose = !isTv),
        version = tab?.version ?: 0,
        tabId = tab?.tabId.orEmpty(),
        versionGroups = state.versionGroups,
        versionMarks = state.versionMarks,
        onNavigateToTabById = navigation.toVersion,
        drafts = state.drafts,
        onNavigateToDraft = navigation.toDraft,
        onVersionsOpened = actions.onVersionsOpened,
        showVersions = !isTv,
    ) {
        if (state.showsChords) {
            TabTransposeControls(
                currentTransposition = state.transpose,
                onTransposeResetClick = chordActions.onTransposeReset,
                onTransposeUpClick = chordActions.onTransposeUp,
                onTransposeDownClick = chordActions.onTransposeDown,
            )
            SimplifyChordsButton(state = state.chords.simplify, onClick = { sheets.openSimplify(chordActions.simplify) })
        }
    }

    val tagNames = state.tagChecklist.names
    if (tagNames.isNotEmpty() && !isTv) TabTags(tagNames, onClick = { sheets.tags = true })

    // notes need a keyboard, so the TV leaves them to the phone
    if (!isTv && state.canEditNote) {
        val note = state.myNote
        if (state.noteState == NoteState.Failed) {
            // not "no note": one may be there, which a new note would replace
            NoteLoadFailed(onRetry = actions.onRetryNote, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        } else if (note != null) {
            TabNote(
                note = note,
                onClick = { sheets.note = true },
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

/** The names of the user's tags on the tab, on a quiet line that opens them */
@Composable
private fun TabTags(names: List<String>, onClick: () -> Unit) {
    val description = stringResource(R.string.song_tags_description, names.joinToString())
    val editLabel = stringResource(R.string.action_edit_tags)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = editLabel, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(end = 8.dp)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Text(names.joinToString(TAG_SEPARATOR), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What to show about the tab's key, or null if it has no chords; a TV picks the key in its settings panel instead of the header ([canChoose] false) */
internal fun keyPicker(state: TabUiState, chordActions: TabChordActions, canChoose: Boolean = true): KeyPickerState? = state.keys?.let {
    KeyPickerState(
        keys = it,
        choices = if (canChoose) state.keyChoices else emptyList(),
        showCapo = state.chords.tuning != null,
        notation = state.chords.chordNotation,
        onKeyChosen = chordActions.onKeyChosen,
    )
}

/** The previous and next buttons of the playlist the tab was opened from */
@Composable
internal fun PlaylistNavigation(playlist: TabPlaylistUiState, navigation: TabNavigation, modifier: Modifier = Modifier) {
    TabPlaylistNavigation(
        modifier = modifier,
        title = playlist.title,
        nextSongButtonEnabled = playlist.nextEntryId != null,
        previousSongButtonEnabled = playlist.previousEntryId != null,
        onNextSongClick = navigation.toNextSong,
        onPreviousSongClick = navigation.toPreviousSong,
    )
}

/** The [TabTopAppBar] for [state], opening its dialogs from [sheets] */
@Composable
private fun HeaderTopBar(
    state: TabUiState,
    title: String,
    chordsPinned: Boolean,
    landscape: Boolean,
    sheets: TabSheets,
    navigation: TabNavigation,
    actions: TabActions,
    chordActions: TabChordActions,
    onReportProblem: () -> Unit,
    navigationIcon: (@Composable () -> Unit)?,
) {
    val tab = state.tab
    TabTopAppBar(
        title = title,
        playlistChecklist = state.playlistChecklist,
        shareUrl = TabLink.link(tab?.tabId.orEmpty()),
        onShareClick = if (state.sharesPrivateTab) actions.onSharePrivateTab else null,
        canShare = tab != null,
        canExport = state.canExport,
        isFavorite = state.isFavorite,
        chordsPinned = chordsPinned,
        onNavigateBack = navigation.onBack,
        castButton = if (state.cast.available) { { EditionServices.CastButton() } } else null,
        canFavorite = !state.isCopyFromPhone,
        navigationIcon = navigationIcon,
        onReloadClick = actions.onReload,
        onFavoriteButtonClick = actions.onFavorite,
        onCreatePlaylist = actions.onCreatePlaylist,
        onPlaylistsChanged = actions.onPlaylistsChanged,
        onTagsClick = { sheets.tags = true },
        onExport = actions.onExport,
        onChordsPinnedToggled = { chordActions.onPinnedToggled(it, landscape) },
        onEditTabClick = {
            if (tab != null) sheets.openEditChoice(importUri = null) else AppLog.w(LOG_TAG, "onEditTabClick called before the tab loaded")
        },
        onImportFile = { file ->
            if (tab != null) sheets.openEditChoice(importUri = file.toString()) else AppLog.w(LOG_TAG, "onImportFile called before the tab loaded")
        },
        hasNote = state.myNote != null,
        canEditNote = state.canEditNote,
        noteState = state.noteState,
        onNoteClick = {
            when {
                !state.canEditNote -> navigation.toSignIn()
                state.noteState == NoteState.Failed -> actions.onRetryNote()
                state.noteState == NoteState.Loaded -> sheets.note = true
            }
        },
        hasChords = state.showsChords,
        viewMode = state.viewMode,
        onViewModeClick = { sheets.viewMode = true },
        useFlats = state.chords.useFlats,
        onUseFlatsToggled = { chordActions.onUseFlatsToggled(it, UseFlatsToggleLocation.Menu) },
        onTextAndLayoutClick = { sheets.textAndLayout = true },
        immersiveMode = state.immersiveMode,
        showImmersiveMode = state.chords.proAvailable,
        isPlus = state.chords.isPlus,
        // without Pro it opens the account screen, as it does in the settings
        onImmersiveModeToggled = { if (state.chords.isPlus) actions.onImmersiveModeChange(it) else navigation.toAccount() },
        onReportProblemClick = onReportProblem,
        showImport = state.showImport,
        showNote = state.showNote,
    )
}

/** Where the user's own [tab], or their fix to it, is in review, with what they can do about it; for other tabs, nothing */
@Composable
private fun TabReviewStatus(state: TabUiState, tab: Tab, navigation: TabNavigation, ownTabActions: OwnTabActions) {
    state.reviewCard?.let { card ->
        ReviewResponseCard(
            card = card,
            isBusy = state.isChangingStatus,
            onShown = ownTabActions.onReviewCardShown,
            onResubmit = {
                if (card.outcome == ReviewOutcome.FixDeclined) navigation.toSuggestFix(tab.songId, tab.tabId, null)
                else navigation.toEditOwn(tab.songId, tab.tabId, null)
            },
            onKeepPrivate = ownTabActions.onCancelReview,
            onDiscardFix = ownTabActions.onDiscardDeclinedFix,
            onDismiss = ownTabActions.onDismissReviewCard,
            modifier = Modifier.padding(vertical = 8.dp),
            showsOwnFix = state.ownFix == OwnFixStatus.Declined,
        )
    }
    if (state.ownFix == OwnFixStatus.Pending) {
        InfoCard(stringResource(if (state.isReviewSlow) R.string.message_own_fix_slow_review else R.string.message_own_fix_pending))
    } else if (state.isReviewSlow) {
        InfoCard(stringResource(R.string.message_own_tab_slow_review))
    }
    TabStatusRow(
        status = tab.status,
        isOwnTab = state.isOwnTab,
        sharedWithCount = if (tab.isPrivate) (tab.readers.size - 1).coerceAtLeast(0) else 0,
        isChangingStatus = state.isChangingStatus,
        onSubmitForReview = ownTabActions.onSubmitForReview,
        onCancelReview = ownTabActions.onCancelReview,
        onPublish = ownTabActions.onPublish.takeIf { state.isAdmin },
        isSeenAsAdmin = state.isSeenAsAdmin,
        onDelete = ownTabActions.onDelete,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}
