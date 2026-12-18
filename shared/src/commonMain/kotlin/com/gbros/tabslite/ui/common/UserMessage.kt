package com.gbros.tabslite.ui.common

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * ViewModels clear it once the UI reports it shown, so it isn't shown again on recomposition or
 * configuration change. [id] makes the same message posted twice in a row show twice.
 */
data class UserMessage(
    val message: Message,
    val formatArgs: List<String> = emptyList(),
    val isError: Boolean = false,
    val file: SavedFile? = null,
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

    private companion object {
        private val lastId = AtomicLong(0)

        fun nextId(): Long = lastId.incrementAndFetch()
    }
}
