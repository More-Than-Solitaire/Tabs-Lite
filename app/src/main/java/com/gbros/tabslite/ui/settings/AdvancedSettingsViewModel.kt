package com.gbros.tabslite.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * What the advanced settings screen shows
 */
data class AdvancedSettingsUiState(
    /**
     * How opaque the autoscroll button is while autoscroll runs, from 0 to 1
     */
    val autoscrollButtonOpacity: Float = Settings().autoscrollButtonOpacity,

    /**
     * Whether the status and navigation bars are hidden on the tab screen while autoscroll runs
     */
    val autoscrollHideSystemBars: Boolean = Settings().autoscrollHideSystemBars,
)

/**
 * Settings most people won't need to change
 */
class AdvancedSettingsViewModel(private val settings: SettingsRepository) : ViewModel() {
    val state: StateFlow<AdvancedSettingsUiState> = settings.settings
        .map {
            AdvancedSettingsUiState(
                autoscrollButtonOpacity = it.autoscrollButtonOpacity,
                autoscrollHideSystemBars = it.autoscrollHideSystemBars,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdvancedSettingsUiState())

    fun setAutoscrollButtonOpacity(opacity: Float) {
        viewModelScope.launch { settings.setAutoscrollButtonOpacity(opacity) }
    }

    fun setAutoscrollHideSystemBars(hide: Boolean) {
        viewModelScope.launch { settings.setAutoscrollHideSystemBars(hide) }
    }
}
