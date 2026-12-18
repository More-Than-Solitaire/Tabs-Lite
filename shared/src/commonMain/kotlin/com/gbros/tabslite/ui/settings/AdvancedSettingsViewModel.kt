package com.gbros.tabslite.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AdvancedSettingsUiState(
    val appTheme: ThemeSelection = Settings().appTheme,
    val autoscrollMode: AutoscrollMode = Settings().autoscrollMode,

    /** From 0 to 1. A Tabs Lite Pro setting, so it's the default without Pro. */
    val autoscrollButtonOpacity: Float = Settings().autoscrollButtonOpacity,

    /** A Tabs Lite Pro setting, so it's false without Pro */
    val autoscrollHideSystemBars: Boolean = false,

    /** Page turners are a Tabs Lite Pro feature, so this is [PageTurnerMode.Off] without Pro. */
    val pageTurnerMode: PageTurnerMode = Settings().pageTurnerMode,
    val isPlus: Boolean = false,

    /** Without Pro in this edition, the autoscroll and page turner settings are hidden rather than locked. */
    val proAvailable: Boolean = true,
    val chordNotation: ChordNotation = Settings().chordNotation,
) {
    val showProSettings: Boolean get() = proAvailable
}

class AdvancedSettingsViewModel(
    private val settings: SettingsRepository,
    private val account: AccountRepository,
) : ViewModel() {
    val state: StateFlow<AdvancedSettingsUiState> = combine(settings.settings, account.isPlus) { settings, isPlus ->
        AdvancedSettingsUiState(
            appTheme = settings.appTheme,
            autoscrollMode = settings.autoscrollMode,
            autoscrollButtonOpacity = settings.autoscrollButtonOpacity(isPlus),
            autoscrollHideSystemBars = settings.autoscrollHideSystemBars(isPlus),
            pageTurnerMode = if (isPlus) settings.pageTurnerMode else PageTurnerMode.Off,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
            chordNotation = settings.chordNotation,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdvancedSettingsUiState(proAvailable = account.proAvailable))

    fun setAppTheme(theme: ThemeSelection) {
        viewModelScope.launch { settings.setAppTheme(theme) }
    }

    fun setAutoscrollMode(mode: AutoscrollMode) {
        viewModelScope.launch { settings.setAutoscrollMode(mode) }
        UsageMetrics.tabAutoscrollModeChanged(mode)
    }

    /** Ignored without Pro */
    fun setAutoscrollButtonOpacity(opacity: Float) {
        if (!account.isPlus.value) return
        viewModelScope.launch { settings.setAutoscrollButtonOpacity(opacity) }
    }

    /** Ignored without Pro */
    fun setAutoscrollHideSystemBars(hide: Boolean) {
        if (!account.isPlus.value) return
        viewModelScope.launch { settings.setAutoscrollHideSystemBars(hide) }
    }

    /** Ignored without Pro */
    fun setPageTurnerMode(mode: PageTurnerMode) {
        if (!account.isPlus.value) return
        viewModelScope.launch { settings.setPageTurnerMode(mode) }
    }

    fun setChordNotation(notation: ChordNotation) {
        viewModelScope.launch { settings.setChordNotation(notation) }
    }
}
