package com.gbros.tabslite

import com.gbros.tabslite.ui.common.Message

/** The state of something a screen loads or submits, e.g. `state is LoadingState.Loading` */
sealed class LoadingState {
    /** Nothing has been asked for yet */
    data object NotStarted : LoadingState()

    /** Under way */
    data object Loading : LoadingState()

    /** Finished without an error */
    data object Success : LoadingState()

    /** Failed, with the message to show */
    data class Error(
        /** What to tell the user */
        val message: Message,
        /** Formatted into [message]'s text, where it has a placeholder */
        val errorDetails: String = "",
    ) : LoadingState()
}