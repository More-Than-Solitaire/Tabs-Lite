package com.gbros.tabslite.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
     * Whether the status and navigation bars are hidden on the tab screen while autoscroll runs.
     * Always false without Tabs Lite Pro.
     */
    val autoscrollHideSystemBars: Boolean = false,

    /**
     * Whether the signed in account has Tabs Lite Pro, which the Pro settings need
     */
    val isPlus: Boolean = false,
)

/**
 * Settings most people won't need to change
 */
class AdvancedSettingsViewModel(private val settings: SettingsRepository, private val account: AccountRepository) : ViewModel() {
    val state: StateFlow<AdvancedSettingsUiState> = combine(settings.settings, account.isPlus) { settings, isPlus ->
        AdvancedSettingsUiState(
            autoscrollButtonOpacity = settings.autoscrollButtonOpacity,
            autoscrollHideSystemBars = settings.autoscrollHideSystemBars && isPlus,
            isPlus = isPlus,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdvancedSettingsUiState())

    fun setAutoscrollButtonOpacity(opacity: Float) {
        viewModelScope.launch { settings.setAutoscrollButtonOpacity(opacity) }
    }

    /**
     * Hide the system bars while autoscrolling, a Tabs Lite Pro setting (ignored without Pro)
     */
    fun setAutoscrollHideSystemBars(hide: Boolean) {
        if (!account.isPlus.value) return
        viewModelScope.launch { settings.setAutoscrollHideSystemBars(hide) }
    }
}
