package com.gbros.tabslite.ui.common

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * A short, one-time message to show the user (e.g. the result of an action), which the screen shows in a snackbar.
 *
 * ViewModels expose the current message in their UI state and clear it once the UI reports that it has been
 * shown, so it isn't shown again on recomposition or configuration change.
 *
 * @param message What to tell the user; the UI turns it into text
 * @param formatArgs Arguments for any format placeholders in [message]'s text
 * @param isError Whether this message reports a failure, in which case it's styled as an error
 * @param file The file the action saved, which the message offers to open
 * @param id Distinguishes otherwise-identical messages, so the same message posted twice in a row is shown twice
 */
data class UserMessage(
    val message: Message,
    val formatArgs: List<String> = emptyList(),
    val isError: Boolean = false,
    val file: SavedFile? = null,
    val id: Long = nextId(),
) {
    /**
     * A file the user saved
     *
     * @param document Its name on this platform, as its file picker returned it (see
     * [com.gbros.tabslite.utilities.DocumentFiles])
     * @param mimeType The type to open it as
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

    private companion object {
        private val lastId = AtomicLong(0)

        fun nextId(): Long = lastId.incrementAndFetch()
    }
}
