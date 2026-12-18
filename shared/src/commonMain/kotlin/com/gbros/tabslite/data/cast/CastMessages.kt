package com.gbros.tabslite.data.cast

import com.gbros.tabslite.data.AutoscrollMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What the phone tells the TV app to do. Intent, not content: the TV loads the tab itself.
 * [Unknown] is what a command from a newer app decodes to, which the receiver ignores.
 */
@Serializable
sealed interface CastCommand {
    /** Show the tab [tabId], with the phone's view settings */
    @Serializable
    data class OpenTab(
        val tabId: String,
        val transpose: Int = 0,
        /** An [com.gbros.tabslite.data.chord.Instrument.firestoreId] */
        val instrument: String? = null,
        /** A [com.gbros.tabslite.data.chord.ChordTuning.notes] of that instrument */
        val tuning: String? = null,
        val simplify: Boolean = false,
        /** Whether to write chords with flats; null from a phone app that doesn't say */
        val useFlats: Boolean? = null,
        /** How far to simplify, as in [Simplify] */
        val simplifyLevel: Int? = null,
        val simplifyCustomization: String? = null,
        /**
         * The phone's random ID for this cast session ([CastRepository.sessionId]), which both
         * devices tag their error reports and feedback with so they can be found together; null
         * from a phone app that doesn't say
         */
        val session: String? = null,
    ) : CastCommand

    @Serializable
    /** Show the tab [steps] half steps from how it is written (the TV's own [CastTvMessage.State.transpose]) */
    data class Transpose(val steps: Int) : CastCommand

    /**
     * Simplify chords or not, for the tab that's open: the TV's own setting stays as it is
     *
     * @param level The phone's simplify slider; null for the level simplifying starts at
     * @param customization The phone's changes to that level, as [com.gbros.tabslite.data.Settings]
     * stores them. Text, so a kind of chord this app doesn't know doesn't make the message unreadable.
     */
    @Serializable
    data class Simplify(val enabled: Boolean, val level: Int? = null, val customization: String? = null) : CastCommand

    /** Write chords with flats, or with sharps */
    @Serializable
    data class UseFlats(val enabled: Boolean) : CastCommand

    /** Any of the fields that is set changes; the others stay as they are */
    @Serializable
    data class Autoscroll(
        val running: Boolean? = null,
        val speed: Float? = null,
        val mode: AutoscrollMode? = null,
    ) : CastCommand

    /** Scroll by [pages] screens and/or [lines] lines (negative scrolls up) */
    @Serializable
    data class ScrollBy(val pages: Float = 0f, val lines: Int = 0) : CastCommand

    /** Jump to [percent] (0..1) through the tab */
    @Serializable
    data class SeekTo(val percent: Float) : CastCommand

    @Serializable
    data class Zoom(val fontSizeSp: Float) : CastCommand

    /** Keep the chord fingerings of [chords] pinned on the TV */
    @Serializable
    data class PinChords(val chords: List<String>) : CastCommand

    /** Stop casting; the TV app goes back to what it was showing */
    @Serializable
    data object Stop : CastCommand

    /**
     * The tab's markup and what the TV shows above it, for a tab the TV couldn't load itself (answers
     * [CastTvMessage.NeedsContent])
     */
    @Serializable
    data class ContentFallback(
        val tabId: String,
        val markup: String,
        val songName: String = "",
        val artistName: String = "",
        /** The tab's type, as [com.gbros.tabslite.data.tab.Tab.type] */
        val tabType: String = "",
        val tuning: String? = null,
        val capo: Int = 0,
    ) : CastCommand

    @Serializable
    data object Unknown : CastCommand
}

/**
 * What the TV app tells the phone. [Unknown] is a message from a newer app.
 */
@Serializable
sealed interface CastTvMessage {
    /** The TV can't load [tabId] (private or not synced); the phone answers with [CastCommand.ContentFallback] */
    @Serializable
    data class NeedsContent(val tabId: String) : CastTvMessage

    /** What the TV shows now. The TV is authoritative. */
    @Serializable
    data class State(
        val tabId: String? = null,
        val title: String? = null,
        val transpose: Int = 0,
        val simplify: Boolean = false,
        val autoscroll: Boolean = false,
        /** How far through the tab the TV is scrolled, 0..1 */
        val progress: Float = 0f,
        val fontSizeSp: Float = 0f,
        /** The autoscroll speed slider, 0..1; null from a TV app that doesn't say */
        val autoscrollSpeed: Float? = null,
        /** Whether chords are written with flats; null from a TV app that doesn't say */
        val useFlats: Boolean? = null,
        /**
         * The chords in the tab as the TV shows them (transposed, simplified and spelled its way), for the
         * phone to show their fingerings; null until the tab has loaded, or from a TV app that doesn't say
         */
        val chords: List<String>? = null,
    ) : CastTvMessage

    /**
     * The TV doesn't have the Tabs Lite app, so Cast opened the receiver page instead (`web/public/cast.html`,
     * which writes this name by hand)
     */
    @Serializable
    @SerialName("NotInstalled")
    data object NotInstalled : CastTvMessage

    @Serializable
    data object Unknown : CastTvMessage
}
