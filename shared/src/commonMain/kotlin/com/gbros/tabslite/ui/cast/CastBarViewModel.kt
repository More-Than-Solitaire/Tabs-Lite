package com.gbros.tabslite.ui.cast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.CastUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * The bar that says what the TV shows, on every screen but the remote
 *
 * @param visible Whether this phone is casting and no remote is in front
 * @param title The song on the TV, or null while it has none yet or the link is down
 * @param connecting The session is still starting, while the TV app opens
 * @param tabId The tab a tap opens the remote of, or null if there's none yet
 * @param entryId The playlist entry to open it from, so the remote has the next song
 */
data class CastBarUiState(
    val visible: Boolean = false,
    val tvName: String = "",
    val title: String? = null,
    val connecting: Boolean = false,
    val reconnecting: Boolean = false,
    val tabId: String? = null,
    val entryId: Int? = null,
)

/** Shows that this phone is casting wherever the user is in the app, with the way back to the remote */
class CastBarViewModel(private val cast: CastRepository) : ViewModel() {
    val state: StateFlow<CastBarUiState> = combine(cast.uiState, cast.tvState, cast.tabScreens) { ui, tv, tabScreens ->
        val tvName = when (ui) {
            is CastUiState.Connecting -> ui.tvName
            is CastUiState.Connected -> ui.tvName
            is CastUiState.Reconnecting -> ui.tvName
            else -> null
        }
        if (tvName == null || tabScreens.isNotEmpty()) return@combine CastBarUiState()
        // the TV's, in case somebody picked another tab there
        val tabId = tv?.tabId ?: cast.requestedTabId
        CastBarUiState(
            visible = true,
            tvName = tvName,
            title = tv?.title,
            connecting = ui is CastUiState.Connecting,
            reconnecting = ui is CastUiState.Reconnecting,
            tabId = tabId,
            entryId = cast.requestedEntryId.takeIf { tabId == cast.requestedTabId },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CastBarUiState())
}
