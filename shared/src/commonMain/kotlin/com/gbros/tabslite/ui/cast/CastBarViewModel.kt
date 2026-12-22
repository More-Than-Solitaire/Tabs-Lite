package com.gbros.tabslite.ui.cast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.CastUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** The bar that shows what the TV shows while this phone casts */
data class CastBarUiState(
    /** Whether this phone is connecting, connected or reconnecting to a TV and no tab screen is shown */
    val visible: Boolean = false,
    /** The TV's name, or empty when the bar isn't [visible] */
    val tvName: String = "",
    /** Null while the TV has no song yet or the link is down */
    val title: String? = null,
    /** Whether the cast session is still connecting */
    val connecting: Boolean = false,
    /** While [connecting]: the user has to open the app on the TV, as it can't be opened from here */
    val waitingForApp: Boolean = false,
    /** Whether the cast session is reconnecting */
    val reconnecting: Boolean = false,
    /** The tab a tap opens: the TV's, else the one this phone last asked for, or null if neither */
    val tabId: String? = null,
    /** The playlist entry to open the remote from, so the remote has the next song */
    val entryId: Int? = null,
)

/** The cast bar, with the way back to the tab on the TV, while no tab screen is shown */
class CastBarViewModel(private val cast: CastRepository) : ViewModel() {
    /** What the bar shows; hidden while not casting or while a tab screen is shown */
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
            waitingForApp = (ui as? CastUiState.Connecting)?.waitingForApp == true,
            reconnecting = ui is CastUiState.Reconnecting,
            tabId = tabId,
            entryId = cast.requestedEntryId.takeIf { tabId == cast.requestedTabId },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CastBarUiState())
}
