package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.audio.SeekPrecision
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.ui.common.TabPlace
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.UsageMetrics

/** Where the tab screen can go, built in `RootNavHost.kt`; a tab beside a list ([tabPane]) opens other tabs in its place */
data class TabNavigation(
    /** Closes the tab */
    val onBack: () -> Unit = {},
    /** Another tab in place of this one; the source is for usage metrics */
    val toTab: (tabId: String, source: UsageMetrics.TabSource) -> Unit = { _, _ -> },
    /** Another song in the playlist the tab was opened from */
    val toPlaylistEntry: (entryId: Int) -> Unit = {},
    /** This tab as the playlist entry it was just added as, still at this place */
    val asPlaylistEntry: (entryId: Int, place: TabPlace) -> Unit = { _, _ -> },
    /** The artist's songs */
    val toArtist: (artistId: String, artistName: String) -> Unit = { _, _ -> },
    /** Signing in, to rate the tab, write a note or use Smart Scroll */
    val toSignIn: () -> Unit = {},
    /** The account screen, to get Pro */
    val toAccount: () -> Unit = {},
    /** The editor for a new version */
    val toNewVersion: (songId: String, tabId: String) -> Unit = { _, _ -> },
    /** The editor for a fix */
    val toSuggestFix: (songId: String, tabId: String) -> Unit = { _, _ -> },
    /** The editor for the user's own tab */
    val toEditOwn: (songId: String, tabId: String) -> Unit = { _, _ -> },
    /** The editor for one of the user's drafts */
    val toDraft: (DraftSummary) -> Unit = {},
) {
    /** Another version of the song */
    val toVersion: (tabId: String) -> Unit = { toTab(it, UsageMetrics.TabSource.VERSION) }

    /** The next song in [playlist], if there is one */
    fun toNextSong(playlist: TabPlaylistUiState) {
        playlist.nextEntryId?.let(toPlaylistEntry)
    }

    /** The previous song in [playlist], if there is one */
    fun toPreviousSong(playlist: TabPlaylistUiState) {
        playlist.previousEntryId?.let(toPlaylistEntry)
    }
}

/** What the tab screen does with the tab as a whole, and with the user's messages */
class TabActions(
    /** Downloads the tab again */
    val onReload: () -> Unit = {},
    /** The version menu opened, so the song's versions of every kind are needed */
    val onVersionsOpened: () -> Unit = {},
    /** Adds the tab to Favorites, or removes it */
    val onFavorite: () -> Unit = {},
    /** Adds the tab to some playlists and removes it from others */
    val onPlaylistsChanged: (add: List<Playlist>, remove: List<Playlist>) -> Unit = { _, _ -> },
    /** Adds tags to the tab and removes others from it */
    val onTagsChanged: (TagRepository.Change) -> Unit = {},
    /** Creates a playlist */
    val onCreatePlaylist: (title: String, description: String) -> Unit = { _, _ -> },
    /** Writes the tab to the file the user picked (a URI) */
    val onExport: (format: TabFileFormat, exportFile: String) -> Unit = { _, _ -> },
    /** Changes the text size by a factor */
    val onZoom: (zoomFactor: Float) -> Unit = {},
    /** The user is done changing the text size, so it can be saved */
    val onZoomFinished: () -> Unit = {},
    /** Puts the text back to its default size */
    val onZoomReset: () -> Unit = {},
    /** The user picked the font of the tab */
    val onFontStyleChange: (FontStyle) -> Unit = {},
    /** Fits songs on the page, or shows them as zoomed */
    val onFitSongOnPageChange: (fit: Boolean) -> Unit = {},
    /** Shows the text this big, in sp, for the whole song to fit on the page; null if it doesn't at any size */
    val onFitTextSize: (fontSizeSp: Float?) -> Unit = {},
    /** The user picked how many columns songs are shown in */
    val onSongColumnsChange: (SongColumns) -> Unit = {},
    /** Shows songs with less space between their lines and sections, or with the usual space */
    val onCompactSpacingChange: (compact: Boolean) -> Unit = {},
    /** The user picked how much of the tab to show */
    val onViewModeChange: (TabViewMode) -> Unit = {},
    /** Hides the phone's status and navigation bars while tabs are open, or shows them */
    /** Rates the tab from 1 to 5 */
    val onRate: (stars: Int) -> Unit = {},
    /** Saves the user's note on the tab */
    val onSaveNote: (text: String) -> Unit = {},
    /** Deletes the note that's only on this device */
    val onDeleteLeftoverNote: () -> Unit = {},
    /** Loads the user's note again, after it failed to load */
    val onRetryNote: () -> Unit = {},
    /** Opens the share dialog of a private tab, which shares it with people rather than with its link */
    val onSharePrivateTab: () -> Unit = {},
    /** Opens the sheet to join a private tab opened from an invite link, after the user closed it; null if it wasn't */
    val onJoin: (() -> Unit)? = null,
    /** Sends feedback from the feedback form; the email is null if the user left it out */
    val onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
    /** The snackbar finished showing [TabUiState.userMessage] */
    val onUserMessageShown: () -> Unit = {},
    /** The user tapped the snackbar's button */
    val onUserMessageAction: (UserMessage.Action) -> Unit = {},
    /** A page turner was pressed while [TabUiState.pageTurnerNeedsPro] */
    val onPageTurnerNeedsPro: () -> Unit = {},
)

/** What the tab screen does with the tab's chords */
class TabChordActions(
    /** Transposes up a half step */
    val onTransposeUp: () -> Unit = {},
    /** Transposes down a half step */
    val onTransposeDown: () -> Unit = {},
    /** Goes back to the key the tab is written in */
    val onTransposeReset: () -> Unit = {},
    /** Transposes to this many half steps from how the tab is written */
    val onKeyChosen: (transpose: Int) -> Unit = {},
    /** Opens the chord sheet for a chord, and the one it's simplified from if it is */
    val onChordClick: (chord: String, original: String?) -> Unit = { _, _ -> },
    /** Closes the chord sheet */
    val onDetailsDismiss: () -> Unit = {},
    /** Shows the chord the tab has in the chord sheet, or the simpler one in its place */
    val onDetailsOriginalChange: (showOriginal: Boolean) -> Unit = {},
    /** The user picked the instrument chords are shown for */
    val onInstrumentSelected: (Instrument) -> Unit = {},
    /** The user picked the tuning chords are shown for */
    val onTuningSelected: (ChordTuning) -> Unit = {},
    /** Writes chords with flats, or sharps */
    val onUseFlatsToggled: (useFlats: Boolean, from: UseFlatsToggleLocation) -> Unit = { _, _ -> },
    /** The user picked how chords are written */
    val onNotationChange: (ChordNotation) -> Unit = {},
    /** Pins the chords in this orientation, or unpins them */
    val onPinnedToggled: (pinChords: Boolean, landscape: Boolean) -> Unit = { _, _ -> },
    /** The user dragged the pinned chords beside the tab to this many columns */
    val onPinnedColumnsChange: (columns: Int) -> Unit = {},
    /** The user dragged the pinned chords above the tab to this many rows */
    val onPinnedRowsChange: (rows: Int) -> Unit = {},
    /** What the simplify chords sheet does */
    val simplify: SimplifyChordsActions = SimplifyChordsActions(),
)

/** What the tab screen does with autoscroll, timed or following the chords being played */
class TabAutoscrollActions(
    /** Starts or pauses autoscroll */
    val onButtonClick: () -> Unit = {},
    /** Sets the speed, from 0 to 1, without saving it yet */
    val onSpeedChange: (Float) -> Unit = {},
    /** Saves the speed */
    val onSpeedChangeFinished: () -> Unit = {},
    /** A volume key changed the speed a step */
    val onVolumeKeyStep: (faster: Boolean) -> Unit = {},
    /** The volume key that changed the speed was let go */
    val onVolumeKeyReleased: () -> Unit = {},
    /** A keyboard shortcut changed the speed a step */
    val onKeyboardSpeedStep: (faster: Boolean) -> Unit = {},
    /** The user picked how the tab scrolls */
    val onModeChange: (AutoscrollMode) -> Unit = {},
    /** Starts autoscroll, which was running where the screen's [TabPlaceKeeper] starts */
    val onContinue: () -> Unit = {},
    /** Tells chord following which chord the player is at, after they scrolled by hand */
    val onFollowPositionSet: (eventIndex: Int) -> Unit = {},
    /** Tells chord following which chord the player tapped, or tapped near */
    val onFollowPositionTapped: (eventIndex: Int, precision: SeekPrecision) -> Unit = { _, _ -> },
    /** Tells chord following the last chord on screen, or null if none is */
    val onFollowVisibleRangeChanged: (lastVisibleEventIndex: Int?) -> Unit = {},
    /** What the panel to calibrate chord following does */
    val calibration: ChordCalibrationActions = ChordCalibrationActions(),
)

/** What the user can do with a tab or fix they submitted (or, as an admin, anyone's) */
class OwnTabActions(
    /** Submits a private tab for review */
    val onSubmitForReview: () -> Unit = {},
    /** Makes a submitted tab private again */
    val onCancelReview: () -> Unit = {},
    /** Publishes the tab without review, for admins */
    val onPublish: () -> Unit = {},
    /** Deletes the tab */
    val onDelete: () -> Unit = {},
    /** The card with the moderators' answer ([TabUiState.reviewCard]) is on the screen */
    val onReviewCardShown: () -> Unit = {},
    /** The user closed the card saying that their tab or fix was approved */
    val onDismissReviewCard: () -> Unit = {},
    /** The user threw away their declined fix */
    val onDiscardDeclinedFix: () -> Unit = {},
)
