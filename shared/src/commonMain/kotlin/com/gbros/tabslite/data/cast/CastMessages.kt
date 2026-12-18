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
    @Serializable
    data class OpenTab(
        val tabId: String,
        val transpose: Int = 0,
        /** An [com.gbros.tabslite.data.chord.Instrument.firestoreId] */
        val instrument: String? = null,
        /** A [com.gbros.tabslite.data.chord.ChordTuning.notes] of that instrument */
        val tuning: String? = null,
        val simplify: Boolean = false,
        /** Null from a phone app that doesn't say */
        val useFlats: Boolean? = null,
        /** How far to simplify, as in [Simplify] */
        val simplifyLevel: Int? = null,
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

    @Serializable
    data class UseFlats(val enabled: Boolean) : CastCommand

    /** Any of the fields that is set changes; the others stay as they are */
    @Serializable
    data class Autoscroll(
        val running: Boolean? = null,
        val speed: Float? = null,
        val mode: AutoscrollMode? = null,
    ) : CastCommand

    /** Negative scrolls up */
    @Serializable
    data class ScrollBy(val pages: Float = 0f, val lines: Int = 0) : CastCommand

    /** [percent] is 0..1 */
    @Serializable
    data class SeekTo(val percent: Float) : CastCommand

    @Serializable
    data class Zoom(val fontSizeSp: Float) : CastCommand

    @Serializable
    data class PinChords(val chords: List<String>) : CastCommand

    @Serializable
    data object Stop : CastCommand

    /** For a tab the TV couldn't load itself (answers [CastTvMessage.NeedsContent]) */
    @Serializable
    data class ContentFallback(
        val tabId: String,
        val markup: String,
        val songName: String = "",
        val artistName: String = "",
        /** As [com.gbros.tabslite.data.tab.Tab.type] */
        val tabType: String = "",
        val tuning: String? = null,
        val capo: Int = 0,
    ) : CastCommand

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
        val tabId: String? = null,
        val title: String? = null,
        val transpose: Int = 0,
        val simplify: Boolean = false,
        val autoscroll: Boolean = false,
        /** 0..1 */
        val progress: Float = 0f,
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
    ) : CastTvMessage

    /** Sent by the receiver page Cast opens when the TV doesn't have the app (`web/public/cast.html`, which writes this name by hand) */
    @Serializable
    @SerialName("NotInstalled")
    data object NotInstalled : CastTvMessage

    @Serializable
    data object Unknown : CastTvMessage
}
