package com.gbros.tabslite.ui.common

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * A short, one-time message to show the user (e.g. the result of an action). Displayed by [UserMessageSnackbarHost].
 *
 * ViewModels expose the current message in their UI state and clear it once the UI reports that it has been
 * shown, so it isn't shown again on recomposition or configuration change.
 *
 * @param message What to tell the user; the UI turns it into text
 * @param formatArgs Arguments for any format placeholders in [message]'s text
 * @param isError Whether this message reports a failure, in which case it's styled as an error
 * @param id Distinguishes otherwise-identical messages, so the same message posted twice in a row is shown twice
 */
data class UserMessage(
    val message: Message,
    val formatArgs: List<String> = emptyList(),
    val isError: Boolean = false,
    val id: Long = nextId(),
) {
    private companion object {
        private val lastId = AtomicLong(0)

        fun nextId(): Long = lastId.incrementAndFetch()
    }
}
