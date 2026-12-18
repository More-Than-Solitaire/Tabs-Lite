package com.gbros.tabslite

import com.gbros.tabslite.ui.common.Message

sealed class LoadingState {
    data object NotStarted : LoadingState()
    data object Loading : LoadingState()
    data object Success : LoadingState()
    data class Error(val message: Message, val errorDetails: String = "") : LoadingState()
}