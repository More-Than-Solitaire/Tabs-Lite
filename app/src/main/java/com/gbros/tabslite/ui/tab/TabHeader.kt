package com.gbros.tabslite.ui.tab

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.ui.common.TagLabel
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

    if (tab != null && !isTv) TagsAndAddNote(state, onTagsClick = { sheets.tags = true }, onAddNoteClick = { sheets.note = true })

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

/** The user's tags on the tab with a chip to add one, and across from them a chip to write a note if they can and have none */
@Composable
private fun TagsAndAddNote(state: TabUiState, onTagsClick: () -> Unit, onAddNoteClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.weight(1f)) { TabTags(state.tagChecklist.onAll, onClick = onTagsClick) }
        if (state.canEditNote && state.noteState == NoteState.Loaded && state.myNote == null) {
            val addNote = stringResource(R.string.tab_add_note)
            AddChip(
                text = stringResource(R.string.tab_add_note_chip),
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClick = onAddNoteClick)
                    .padding(vertical = CHIPS_PADDING)
                    .clearAndSetSemantics { contentDescription = addNote },
            )
        }
    }
}

/** The room above and below the chips; little, since it pushes the music down, and Compose widens where they take touches */
private val CHIPS_PADDING = 2.dp

/** The user's [tags] on the tab and a chip to add one, all of which open to change them */
@Composable
private fun TabTags(tags: List<SongTag>, onClick: () -> Unit) {
    val description = if (tags.isEmpty()) stringResource(R.string.action_add_tag) else stringResource(R.string.song_tags_description, tags.joinToString { it.name })
    val editLabel = if (tags.isEmpty()) null else stringResource(R.string.action_edit_tags)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = editLabel, role = Role.Button, onClick = onClick)
            .padding(vertical = CHIPS_PADDING)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        for (tag in tags) TagLabel(tag.name, tag.color)
        AddChip(stringResource(R.string.action_add_tag_chip))
    }
}

/** A chip the size of a tag, with a plus before its [text] */
@Composable
private fun AddChip(text: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
                .padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
        }
    }
}

/** What to show about the tab's key, or null if it has no chords; a TV picks the key in its settings panel instead of the header ([canChoose] false) */
internal fun keyPicker(state: TabUiState, chordActions: TabChordActions, canChoose: Boolean = true): KeyPickerState? = state.keys?.let {
    KeyPickerState(
        keys = it,
        choices = when {
            !canChoose -> emptyList()
            state.hasNoEasierKey -> it.all
            else -> state.keyChoices
        },
        noEasierKey = state.hasNoEasierKey,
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
            if (tab != null) sheets.editChoice = true else AppLog.w(LOG_TAG, "onEditTabClick called before the tab loaded")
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
                if (card.outcome == ReviewOutcome.FixDeclined) navigation.toSuggestFix(tab.songId, tab.tabId)
                else navigation.toEditOwn(tab.songId, tab.tabId)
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
