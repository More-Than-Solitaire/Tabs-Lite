package com.gbros.tabslite.view.usermessage

import androidx.annotation.StringRes

/**
 * A short, one-time message to show the user (e.g. the result of an action). Displayed by [UserMessageSnackbarHost].
 *
 * ViewModels expose the current message as `LiveData<UserMessage?>` and clear it once the UI reports that it has been
 * shown, so it isn't shown again on recomposition or configuration change.
 *
 * @param messageStringRef The string resource for the message text
 * @param formatArgs Arguments for any format placeholders in [messageStringRef]
 * @param isError Whether this message reports a failure, in which case it's styled as an error
 * @param id Distinguishes otherwise-identical messages, so the same message posted twice in a row is shown twice
 */
data class UserMessage(
    @StringRes val messageStringRef: Int,
    val formatArgs: List<Any> = emptyList(),
    val isError: Boolean = false,
    val id: Long = System.nanoTime(),
)
