package com.gbros.tabslite.view.tabview

import android.content.Context
import androidx.lifecycle.LiveData
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.audio.ChordFollowStatus
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.chord.ChordEvent
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.view.usermessage.UserMessage

/**
 * The view state for [TabScreen] to control the state of each UI element in the view
 */
interface ITabViewState {

    /**
     * The name of the song being displayed
     */
    val songName: LiveData<String>

    val isFavorite: LiveData<Boolean>

    /**
     * Whether to display the playlist navigation bar
     */
    val isPlaylistEntry: LiveData<Boolean>

    val playlistTitle: LiveData<String>

    val playlistNextSongButtonEnabled: LiveData<Boolean>

    val playlistPreviousSongButtonEnabled: LiveData<Boolean>

    val difficulty: LiveData<String>

    val tuning: LiveData<String>

    /**
     * The capo fret, or 0 for no capo
     */
    val capo: LiveData<Int>

    val key: LiveData<String>

    /**
     * The author of the tab not the song
     */
    val author: LiveData<String>

    /**
     * The author of the song, not the tab
     */
    val artist: LiveData<String>

    /**
     * The ID of the song author
     */
    val artistId: LiveData<String?>

    val tabId: LiveData<String>

    val songId: LiveData<String>

    val version: LiveData<Int>

    /**
     * The tab's average rating from all users (0-5)
     */
    val rating: LiveData<Double>

    /**
     * How many users have rated the tab
     */
    val votes: LiveData<Int>

    /**
     * How many stars (1-5) the signed in user rated this tab, or null if they haven't rated it
     */
    val myRating: LiveData<Int?>

    /**
     * Whether the user can rate this tab (anyone signed in can)
     */
    val canRate: LiveData<Boolean>

    val songVersions: LiveData<List<Tab>>

    /**
     * How many steps up or down this tab's content is transposed
     */
    val transpose: LiveData<Int>

    /**
     * The wrapped, transposed tab content to display
     */
    val content: LiveData<List<TabContentBlock>>

    /**
     * The font size that should be used to support the custom wrapping for [content]
     */
    val fontSizeSp: LiveData<Float>

    /**
     * The current status of this tab's load process
     */
    val state: LiveData<LoadingState>

    /**
     * Whether we're currently autoscrolling (the Play button has been pressed)
     */
    val autoscrollPaused: LiveData<Boolean>

    val autoScrollSpeedSliderPosition: LiveData<Float>

    /**
     * The delay between 1px scrolls during autoscroll if not [autoscrollPaused]
     */
    val autoscrollDelay: LiveData<Float>

    /**
     * How autoscroll moves: at a set speed, or following the chords being played. Always
     * [AutoscrollMode.Timed] when [canFollowChords] is false.
     */
    val autoscrollMode: LiveData<AutoscrollMode>

    /**
     * How opaque the autoscroll button is while autoscroll runs, from 0 (hidden, and taps pass
     * through it) to 1
     */
    val autoscrollButtonOpacity: LiveData<Float>

    /**
     * Whether this tab has enough chords to follow along with
     */
    val canFollowChords: LiveData<Boolean>

    /**
     * The chords in this tab in playing order, for following along
     */
    val chordSequence: LiveData<ChordSequence>

    /**
     * The chord being played while following chords, or null when not following
     */
    val currentChord: LiveData<ChordEvent?>

    /**
     * How sure chord following is of the position, or null when not following
     */
    val chordFollowStatus: LiveData<ChordFollowStatus?>

    /**
     * Whether to display the chord fingerings for the current chord
     */
    val chordDetailsActive: LiveData<Boolean>

    /**
     * The title for the chord details section (usually the name of the active chord being displayed)
     */
    val chordDetailsTitle: LiveData<String>

    /**
     * The state of the chord details section (loading until the details have been fetched successfully)
     */
    val chordDetailsState: LiveData<LoadingState>

    /**
     * A list of chord fingerings to be displayed in the chord details section
     */
    val chordDetailsVariations: LiveData<List<ChordVariation>>

    /**
     * The piano voicings (root position and inversions) for the chord in the chord details section.
     * Empty if the chord name couldn't be understood.
     */
    val chordDetailsPianoVoicings: LiveData<List<PianoChordVoicing>>

    val shareUrl: LiveData<String>

    fun getShareTitle(context: Context): LiveData<String>

    val allPlaylists: LiveData<List<Playlist>>

    val addToPlaylistDialogSelectedPlaylistTitle: LiveData<String?>

    val addToPlaylistDialogConfirmButtonEnabled: LiveData<Boolean>

    /**
     * The selected instrument to display chords for
     */
    val chordInstrument: LiveData<Instrument>

    /**
     * Whether to display chords as flats or sharps
     */
    val useFlats: LiveData<Boolean>

    /**
     * Whether the tab has any chords. Tabs without (e.g. bass or drum tabs) don't show the chord
     * tools.
     */
    val hasChords: LiveData<Boolean>

    /**
     * Whether to pin all chords at the top of the screen
     */
    val chordsPinned: LiveData<Boolean>

    /**
     * Map of chord names to their first chord variation for pinned display
     */
    val pinnedChordVariations: LiveData<List<ChordVariation>>

    /**
     * The root position piano voicing of each chord in the tab, for pinned display when piano is selected
     */
    val pinnedPianoChords: LiveData<List<PianoChordVoicing>>

    /**
     * The user's selected font style preference for viewing tabs
     */
    val fontStylePreference: LiveData<FontStyle>

    /**
     * A one-time message to show the user (e.g. the result of a PDF export), or null if there's nothing to show
     */
    val userMessage: LiveData<UserMessage?>

    /**
     * What a Bluetooth page turner / foot pedal press does on this screen
     */
    val pageTurnerMode: LiveData<PageTurnerMode>
}