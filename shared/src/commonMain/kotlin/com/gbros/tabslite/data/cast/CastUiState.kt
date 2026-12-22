package com.gbros.tabslite.data.cast

/** Whether this phone is casting to a TV */
sealed interface CastUiState {
    /** Not casting */
    data object Idle : CastUiState
    /** The session with [tvName] is starting, while the TV app opens; if [waitingForApp], the user has to open it on the TV */
    data class Connecting(val tvName: String, val waitingForApp: Boolean = false) : CastUiState
    /** Casting to [tvName] */
    data class Connected(val tvName: String) : CastUiState

    /** The link dropped and may come back by itself */
    data class Reconnecting(val tvName: String) : CastUiState
    /** A session over [kind] failed to start or resume; [message] describes the error for logs, [reason] for the user */
    data class Error(
        val message: String,
        val reason: CastFailure = CastFailure.OTHER,
        val kind: CastDeviceKind = CastDeviceKind.GOOGLE_CAST,
    ) : CastUiState
}
