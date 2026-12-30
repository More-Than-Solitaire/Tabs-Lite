package com.gbros.tabslite.ui.common

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * ViewModels clear it once the UI reports it shown, so it isn't shown again on recomposition or
 * configuration change. [id] makes the same message posted twice in a row show twice.
 */
data class UserMessage(
    /** What to tell the user; the UI turns it into text */
    val message: Message,
    /** Arguments for the format placeholders in [message]'s text */
    val formatArgs: List<String> = emptyList(),
    /** Whether it reports a failure, which the UI styles as an error */
    val isError: Boolean = false,
    /** The file the action saved, which the message offers to open; null if none */
    val file: SavedFile? = null,
    /** What the message's button does, if it has one other than opening [file] */
    val action: Action? = null,
    /** What a second button does, shown before the one for [action]; null if there's only one */
    val secondaryAction: Action? = null,
    /** Whether it's shown for longer than usual, like a message with a button: a tip worth taking in */
    val long: Boolean = false,
    /** Distinguishes otherwise-identical messages */
    val id: Long = nextId(),
) {
    /**
     * [document] is its name as this platform's file picker returned it
     * ([com.gbros.tabslite.utilities.DocumentFiles]).
     */
    data class SavedFile(val document: String, val mimeType: String) {
        companion object {
            /**
             * What every export except a PDF is opened as. They're all text, and few devices have
             * an app for their own types (ChordPro, JSON).
             */
            const val TEXT = "text/plain"
        }
    }

    /** A button a message can have; the ViewModel that posted it is told when it's tapped */
    enum class Action {
        /** Starts calibrating chord following */
        CalibrateChordFollowing,
        /** Puts back the zoom, autoscroll speed and transposition that reloading the tab reset */
        UndoReloadReset,
        /** Puts back what was just deleted */
        UndoDelete,
        /** Gives the volume keys back to the volume, rather than the autoscroll speed */
        TurnOffVolumeKeys,
        /** Opens the account screen, to get Pro; the screen does it, not the ViewModel */
        GetPro,
        /** Opens the sign-in screen; the screen does it, not the ViewModel */
        SignIn,
        /** Has page turner presses do nothing */
        TurnOffPageTurner,
    }

    private companion object {
        /** The last [id] given out */
        private val lastId = AtomicLong(0)

        /** A new [id], one more than the last */
        fun nextId(): Long = lastId.incrementAndFetch()
    }
}
