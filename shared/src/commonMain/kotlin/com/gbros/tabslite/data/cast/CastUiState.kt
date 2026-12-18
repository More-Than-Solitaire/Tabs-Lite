package com.gbros.tabslite.data.cast

/** Whether this phone is casting to a TV */
sealed interface CastUiState {
    data object Idle : CastUiState
    /** The session is starting, while the TV app opens on the TV */
    data class Connecting(val tvName: String) : CastUiState
    data class Connected(val tvName: String) : CastUiState

    /** The link dropped and may come back by itself */
    data class Reconnecting(val tvName: String) : CastUiState
    data class Error(val message: String) : CastUiState
}
