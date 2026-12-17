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

/**
 * What the advanced settings screen shows
 */
data class AdvancedSettingsUiState(
    val appTheme: ThemeSelection = Settings().appTheme,

    /**
     * Whether autoscroll scrolls at a set speed or follows the chords being played (Smart Scroll)
     */
    val autoscrollMode: AutoscrollMode = Settings().autoscrollMode,

    /**
     * How opaque the autoscroll button is while autoscroll runs, from 0 to 1. A Tabs Lite Pro
     * setting, so it's the default without Pro.
     */
    val autoscrollButtonOpacity: Float = Settings().autoscrollButtonOpacity,

    /**
     * Whether the status and navigation bars are hidden on the tab screen while autoscroll runs. A
     * Tabs Lite Pro setting, so it's false without Pro.
     */
    val autoscrollHideSystemBars: Boolean = false,

    /**
     * What a Bluetooth page turner or foot pedal press does on the tab screen. Page turners are a
     * Tabs Lite Pro feature, so this is [PageTurnerMode.Off] without Pro.
     */
    val pageTurnerMode: PageTurnerMode = Settings().pageTurnerMode,

    /**
     * Whether the signed in account has Tabs Lite Pro, which the Pro settings need
     */
    val isPlus: Boolean = false,

    /**
     * Whether Pro features are shown at all. Without Pro in this edition, the autoscroll and
     * page turner settings are hidden rather than locked.
     */
    val proAvailable: Boolean = true,

    /**
     * How chord and note names are shown
     */
    val chordNotation: ChordNotation = Settings().chordNotation,
) {
    /**
     * Whether the Pro settings (autoscroll button opacity, hiding the system bars and page turner)
     * are shown, locked or not
     */
    val showProSettings: Boolean get() = proAvailable
}

/**
 * Settings most people won't need to change
 */
class AdvancedSettingsViewModel(
    private val settings: SettingsRepository,
    private val account: AccountRepository,
) : ViewModel() {
    val state: StateFlow<AdvancedSettingsUiState> = combine(settings.settings, account.isPlus) { settings, isPlus ->
        AdvancedSettingsUiState(
            appTheme = settings.appTheme,
            autoscrollMode = settings.autoscrollMode,
            // Tabs Lite Pro settings, shown as the defaults without Pro
            autoscrollButtonOpacity = settings.autoscrollButtonOpacity(isPlus),
            autoscrollHideSystemBars = settings.autoscrollHideSystemBars(isPlus),
            // the page turner is a Tabs Lite Pro setting, so it shows as off without Pro
            pageTurnerMode = if (isPlus) settings.pageTurnerMode else PageTurnerMode.Off,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
            chordNotation = settings.chordNotation,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdvancedSettingsUiState(proAvailable = account.proAvailable))

    fun setAppTheme(theme: ThemeSelection) {
        viewModelScope.launch { settings.setAppTheme(theme) }
    }

    /**
     * Set whether autoscroll scrolls at a set speed or follows the chords being played
     */
    fun setAutoscrollMode(mode: AutoscrollMode) {
        viewModelScope.launch { settings.setAutoscrollMode(mode) }
        UsageMetrics.tabAutoscrollModeChanged(mode)
    }

    /**
     * Set how opaque the autoscroll button is while autoscrolling, a Tabs Lite Pro setting
     * (ignored without Pro)
     */
    fun setAutoscrollButtonOpacity(opacity: Float) {
        if (!account.isPlus.value) return
        viewModelScope.launch { settings.setAutoscrollButtonOpacity(opacity) }
    }

    /**
     * Hide the system bars while autoscrolling, a Tabs Lite Pro setting (ignored without Pro)
     */
    fun setAutoscrollHideSystemBars(hide: Boolean) {
        if (!account.isPlus.value) return
        viewModelScope.launch { settings.setAutoscrollHideSystemBars(hide) }
    }

    /**
     * Set what a page turner / foot pedal press does on the tab screen, a Tabs Lite Pro setting
     * (ignored without Pro)
     */
    fun setPageTurnerMode(mode: PageTurnerMode) {
        if (!account.isPlus.value) return
        viewModelScope.launch { settings.setPageTurnerMode(mode) }
    }

    fun setChordNotation(notation: ChordNotation) {
        viewModelScope.launch { settings.setChordNotation(notation) }
    }
}
