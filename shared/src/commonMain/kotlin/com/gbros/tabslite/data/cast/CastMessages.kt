package com.gbros.tabslite.data.cast

import com.gbros.tabslite.data.AutoscrollMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Intent, not content: the TV loads the tab itself. [Unknown] is what a command from a newer app
 * decodes to, which the receiver ignores.
 */
@Serializable
sealed interface CastCommand {
    /** Show the tab [tabId], with the phone's view settings */
    @Serializable
    data class OpenTab(
        /** The tab to show */
        val tabId: String,
        /** Half steps from how the tab is written */
        val transpose: Int = 0,
        /** An [com.gbros.tabslite.data.chord.Instrument.firestoreId], so null for piano */
        val instrument: String? = null,
        /** A [com.gbros.tabslite.data.chord.ChordTuning.notes] of that instrument */
        val tuning: String? = null,
        /** Whether to simplify chords */
        val simplify: Boolean = false,
        /** Null from a phone app that doesn't say */
        val useFlats: Boolean? = null,
        /** How far to simplify, as in [Simplify] */
        val simplifyLevel: Int? = null,
        /** The phone's changes to [simplifyLevel], as in [Simplify] */
        val simplifyCustomization: String? = null,
        /** [CastRepository.sessionId]; null from a phone app that doesn't say */
        val session: String? = null,
    ) : CastCommand

    @Serializable
    /** Half steps from how the tab is written (the TV's own [CastTvMessage.State.transpose]) */
    data class Transpose(val steps: Int) : CastCommand

    /**
     * For the open tab only: the TV's own setting stays as it is. A null [level] is the one simplifying starts at;
     * [customization] is text, so a kind of chord this app doesn't know doesn't make the message unreadable.
     */
    @Serializable
    data class Simplify(val enabled: Boolean, val level: Int? = null, val customization: String? = null) : CastCommand

    /** Write chords with flats if [enabled], otherwise with sharps */
    @Serializable
    data class UseFlats(val enabled: Boolean) : CastCommand

    /** Any of the fields that is set changes; the others stay as they are */
    @Serializable
    data class Autoscroll(
        /** Whether autoscroll should run */
        val running: Boolean? = null,
        /** The autoscroll speed slider, 0..1 */
        val speed: Float? = null,
        /** The autoscroll mode */
        val mode: AutoscrollMode? = null,
    ) : CastCommand

    /** Negative scrolls up */
    @Serializable
    data class ScrollBy(val pages: Float = 0f, val lines: Int = 0) : CastCommand

    /**
     * [percent] is 0..1; [position] is a content position (as [State.position]), which a TV that knows it goes to
     * instead, since it lands on the same lines whatever the two screens' sizes
     */
    @Serializable
    data class SeekTo(val percent: Float, val position: Float? = null) : CastCommand

    /** Zoom so the tab's font size is [fontSizeSp], in sp */
    @Serializable
    data class Zoom(val fontSizeSp: Float) : CastCommand

    /** Pin chord fingerings on the TV if [chords] isn't empty, or unpin them */
    @Serializable
    data class PinChords(val chords: List<String>) : CastCommand

    /** Stop casting; the TV app goes back to its home screen */
    @Serializable
    data object Stop : CastCommand

    /** For a tab the TV couldn't load itself (answers [CastTvMessage.NeedsContent]) */
    @Serializable
    data class ContentFallback(
        /** The tab this is the content of */
        val tabId: String,
        /** The tab's content */
        val markup: String,
        /** The song's name */
        val songName: String = "",
        /** The song's artist */
        val artistName: String = "",
        /** As [com.gbros.tabslite.data.tab.Tab.type] */
        val tabType: String = "",
        /** As [com.gbros.tabslite.data.tab.Tab.instrument] */
        val tabInstrument: String = "",
        /** The tab's tuning; null means standard tuning */
        val tuning: String? = null,
        /** The tab's capo fret */
        val capo: Int = 0,
    ) : CastCommand

    /** A command this app doesn't know, from a newer app */
    @Serializable
    data object Unknown : CastCommand
}

/** [Unknown] is a message from a newer app. */
@Serializable
sealed interface CastTvMessage {
    /** The TV can't load [tabId] (private or not synced); the phone answers with [CastCommand.ContentFallback] */
    @Serializable
    data class NeedsContent(val tabId: String) : CastTvMessage

    /** The TV is authoritative. */
    @Serializable
    data class State(
        /** The tab the TV shows, or null if it shows none */
        val tabId: String? = null,
        /** The song name of the tab shown */
        val title: String? = null,
        /** Half steps the tab is transposed from how it's written */
        val transpose: Int = 0,
        /** Whether chords are simplified */
        val simplify: Boolean = false,
        /** Whether autoscroll is running */
        val autoscroll: Boolean = false,
        /** 0..1 */
        val progress: Float = 0f,
        /** The tab's font size, in sp */
        val fontSizeSp: Float = 0f,
        /** The autoscroll speed slider, 0..1; null from a TV app that doesn't say */
        val autoscrollSpeed: Float? = null,
        /** Null from a TV app that doesn't say */
        val useFlats: Boolean? = null,
        /**
         * As the TV shows them (transposed, simplified and spelled its way); null until the tab has loaded,
         * or from a TV app that doesn't say
         */
        val chords: List<String>? = null,
        /** How far chords are simplified (as in [CastCommand.Simplify]) while [simplify]; null otherwise, or from a TV app that doesn't say */
        val simplifyLevel: Int? = null,
        /** Where the top of the TV's view is in the tab's content, as from [com.gbros.tabslite.ui.tab.contentPosition]; null from a TV app that doesn't say */
        val position: Float? = null,
    ) : CastTvMessage

    /** Sent by the receiver page Cast opens when the TV doesn't have the app (`web/public/startcast.html`, which writes this name by hand) */
    @Serializable
    @SerialName("NotInstalled")
    data object NotInstalled : CastTvMessage

    /**
     * Another phone took over the TV, so this one shouldn't connect again, which would take it back. Only sent over the Wi-Fi
     * ([LanCastReceiverTransport]; the Roku app writes this name by hand), and handled by [LanCastTransport].
     */
    @Serializable
    data object Replaced : CastTvMessage

    /** A message this app doesn't know, from a newer app */
    @Serializable
    data object Unknown : CastTvMessage
}
