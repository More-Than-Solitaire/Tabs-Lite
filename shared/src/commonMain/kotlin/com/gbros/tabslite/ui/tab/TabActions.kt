package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.audio.SeekPrecision
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.Screenshot

/** What the user can do on the tab screen with the tab as a whole, and with its messages */
interface TabActions {
    /** Downloads the tab again */
    fun onReload() {}
    /** The version menu opened, so the song's versions of every kind are needed */
    fun onVersionsOpened() {}
    /** Adds the tab to Favorites, or removes it */
    fun onFavoriteButtonClick() {}
    /** Adds the tab to some playlists and removes it from others */
    fun onPlaylistsChanged(add: List<Playlist>, remove: List<Playlist>) {}
    /** Adds tags to the tab and removes others from it */
    fun onTagsChanged(change: TagRepository.Change) {}
    /** Creates a playlist */
    fun onCreatePlaylist(title: String, description: String) {}
    /** Writes the tab to the file the user picked (a URI) */
    fun onExport(format: TabFileFormat, exportFile: String) {}
    /** Changes the text size by a factor */
    fun onZoom(zoomFactor: Float) {}
    /** The user is done changing the text size, so it can be saved */
    fun onZoomFinished() {}
    /** Puts the text back to its default size */
    fun onZoomReset() {}
    /** The user picked the font of the tab */
    fun onFontStyleChange(style: FontStyle) {}
    /** Fits songs on the page, or shows them as zoomed */
    fun onFitSongOnPageChange(fit: Boolean) {}
    /** Shows the text this big, in sp, for the whole song to fit on the page; null if it doesn't at any size */
    fun onFitTextSize(fontSizeSp: Float?) {}
    /** The user picked how many columns songs are shown in */
    fun onSongColumnsChange(columns: SongColumns) {}
    /** Shows songs with less space between their lines and sections, or with the usual space */
    fun onCompactSpacingChange(compact: Boolean) {}
    /** The user picked how much of the tab to show */
    fun onViewModeChange(mode: TabViewMode) {}
    /** Rates the tab from 1 to 5 */
    fun onRate(stars: Int) {}
    /** Saves the user's note on the tab */
    fun onSaveNote(text: String) {}
    /** Deletes the note that's only on this device */
    fun onDeleteLeftoverNote() {}
    /** Loads the user's note again, after it failed to load */
    fun onRetryNote() {}
    /** Sends feedback from the feedback form; the email is null if the user left it out */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {}
    /** The snackbar finished showing [TabUiState.userMessage] */
    fun onUserMessageShown() {}
    /** The user tapped the snackbar's button */
    fun onUserMessageAction(action: UserMessage.Action) {}
    /** A page turner was pressed while [TabUiState.pageTurnerNeedsPro] */
    fun onPageTurnerNeedsPro() {}
    /** A page turner turned the page or started autoscroll, or the keyboard moved to another song in the playlist, which both need Pro */
    fun onPageTurnerUsed() {}
}

/** What the user can do with the tab's chords */
interface TabChordActions : SimplifyChordsActions {
    /** Transposes up a half step */
    fun onTransposeUpClick() {}
    /** Transposes down a half step */
    fun onTransposeDownClick() {}
    /** Goes back to the key the tab is written in */
    fun onTransposeResetClick() {}
    /** Transposes to this many half steps from how the tab is written */
    fun onKeyChosen(steps: Int) {}
    /** Opens the chord sheet for a chord, and the one it's simplified from if it is */
    fun onChordClick(chord: String, original: String?) {}
    /** Closes the chord sheet */
    fun onChordDetailsDismiss() {}
    /** Shows the chord the tab has in the chord sheet, or the simpler one in its place */
    fun onChordDetailsOriginalChange(showOriginal: Boolean) {}
    /** The user picked the instrument chords are shown for */
    fun onInstrumentSelected(instrument: Instrument) {}
    /** The user picked the tuning chords are shown for */
    fun onTuningSelected(tuning: ChordTuning) {}
    /** Writes chords with flats, or sharps */
    fun onUseFlatsToggled(useFlats: Boolean, from: UseFlatsToggleLocation) {}
    /** The user picked how chords are written */
    fun onChordNotationChange(notation: ChordNotation) {}
    /** Pins the chords in this orientation, or unpins them */
    fun onChordsPinnedToggled(pinChords: Boolean, landscape: Boolean) {}
    /** The user dragged the pinned chords beside the tab to this many columns */
    fun onPinnedChordColumnsChange(columns: Int) {}
    /** The user dragged the pinned chords above the tab to this many rows */
    fun onPinnedChordRowsChange(rows: Int) {}
}

/** What the user can do in the simplify chords sheet */
interface SimplifyChordsActions {
    /** The sheet was opened from the Simplify button or the chord settings menu */
    fun onSimplifyOpened() {}
    /** The slider was let go on a different level */
    fun onSimplifyLevelChange(level: Int) {}
    /** The Customize switch was flipped */
    fun onSimplifyCustomizeToggled(customize: Boolean) {}
    /** A kind of chord other than major was tapped, to keep it or not */
    fun onSimplifyQualityToggled(quality: ChordQuality, keep: Boolean) {}
    /** The keep bass notes checkbox was toggled */
    fun onSimplifyKeepBassToggled(keep: Boolean) {}
    /** The keep repeated chords checkbox was toggled */
    fun onSimplifyKeepRepeatsToggled(keep: Boolean) {}
}

/** What the user can do with autoscroll, timed or following the chords being played */
interface TabAutoscrollActions : ChordCalibrationActions {
    /** Starts or pauses autoscroll */
    fun onAutoscrollButtonClick() {}
    /** Sets the speed, from 0 to 1, without saving it yet */
    fun onAutoscrollSliderValueChange(newValue: Float) {}
    /** Saves the speed */
    fun onAutoscrollSliderValueChangeFinished() {}
    /** A volume key changed the speed a step */
    fun onVolumeKeyStep(faster: Boolean) {}
    /** The volume key that changed the speed was let go */
    fun onVolumeKeyReleased() {}
    /** A keyboard shortcut changed the speed a step */
    fun onKeyboardSpeedStep(faster: Boolean) {}
    /** The user picked how the tab scrolls */
    fun onAutoscrollModeChange(mode: AutoscrollMode) {}
    /** Starts autoscroll again on a tab opened at a place where it was running */
    fun onContinueAutoscroll() {}
    /** Tells chord following which chord the player is at, after they scrolled by hand */
    fun onFollowPositionSet(eventIndex: Int) {}
    /** Tells chord following which chord the player tapped, or tapped near */
    fun onFollowPositionTapped(eventIndex: Int, precision: SeekPrecision) {}
    /** Tells chord following the last chord on screen, or null if none is */
    fun onFollowVisibleRangeChanged(lastVisibleEventIndex: Int?) {}
}

/** What the calibration panel's buttons do */
interface ChordCalibrationActions {
    /** The player moved on to the next chord */
    fun onCalibrationNext() {}
    /** The player has played enough and wants the calibration worked out */
    fun onCalibrationDone() {}
    /** The player stopped calibrating without changing anything */
    fun onCalibrationCancel() {}
}

/** What the user can do with a tab or fix they submitted (or, as an admin, anyone's) */
interface OwnTabActions {
    /** Submits a private tab for review */
    fun onSubmitForReview() {}
    /** Makes a submitted tab private again */
    fun onCancelReview() {}
    /** Publishes the tab without review, for admins */
    fun onPublish() {}
    /** Deletes the tab */
    fun onDeleteTab() {}
    /** The card with the moderators' answer ([TabUiState.reviewCard]) is on the screen */
    fun onReviewCardShown() {}
    /** The user closed the card saying that their tab or fix was approved */
    fun onDismissReviewCard() {}
    /** The user threw away their declined fix */
    fun onDiscardDeclinedFix() {}
}

/** What the cast remote can ask the TV for */
interface TabRemoteActions {
    /** Stops casting */
    fun onCastStop() {}
    /** Starts (if [running]) or pauses autoscroll on the TV, or Smart Scroll on the phone, which the TV follows */
    fun onCastAutoscroll(running: Boolean) {}
    /** Scrolls the TV half a page forward or back */
    fun onCastScrollPage(forward: Boolean) {}
    /** Transposes the TV by this many half steps */
    fun onCastTranspose(halfSteps: Int) {}
    /** Turns simplifying chords on the TV on or off */
    fun onCastSimplify(enabled: Boolean) {}
    /** Makes the TV's text bigger or smaller */
    fun onCastZoom(bigger: Boolean) {}
    /** Sets the TV's autoscroll speed, from the remote's slider (0 to 1) */
    fun onCastAutoscrollSpeed(speed: Float) {}
    /** Tries again to show the tab on the TV */
    fun onCastRetry() {}
    /** Simplifies the TV's chords to this level, where the last level shows them as written */
    fun onCastSimplifyLevel(level: Int) {}
    /** Picks timed autoscroll on the TV or Smart Scroll ([AutoscrollMode.FollowChords]) on the phone */
    fun onCastAutoscrollModeChange(mode: AutoscrollMode) {}
}
