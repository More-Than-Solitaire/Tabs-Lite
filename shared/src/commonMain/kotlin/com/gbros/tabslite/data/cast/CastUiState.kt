package com.gbros.tabslite.data.cast

sealed interface CastUiState {
    data object Idle : CastUiState
    data class Connecting(val tvName: String) : CastUiState
    data class Connected(val tvName: String) : CastUiState

    /** The link dropped and may come back by itself */
    data class Reconnecting(val tvName: String) : CastUiState
    data class Error(val message: String) : CastUiState
}
