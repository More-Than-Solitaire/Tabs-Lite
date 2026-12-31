package com.gbros.tabslite.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountAction
import com.gbros.tabslite.data.AccountActions
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.ImmersiveMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.ReviewNotificationRepository
import com.gbros.tabslite.data.ReviewPushStatus
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.history.PlayHistoryRepository
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the advanced settings screen shows */
data class AdvancedSettingsUiState(
    /** The app's theme */
    val appTheme: ThemeSelection = Settings().appTheme,
    /** How autoscroll moves through a tab; always [AutoscrollMode.Timed] while signed out, since chord following needs an account */
    val autoscrollMode: AutoscrollMode = Settings().autoscrollMode,
    /** Whether someone is signed in, which Smart Scroll (chord following, a beta) needs */
    val signedIn: Boolean = false,

    /** From 0 to 1. A Tabs Lite Pro setting, so it's the default without Pro. */
    val autoscrollButtonOpacity: Float = Settings().autoscrollButtonOpacity,

    /** When the system bars are hidden on the tab screen; the default if the mode chosen needs Pro and there's none */
    val immersiveMode: ImmersiveMode = Settings().immersiveMode,

    /** Whether the volume keys change the autoscroll speed while autoscroll runs */
    val volumeKeysSetSpeed: Boolean = Settings().volumeKeysSetSpeed,

    /** The mode chosen, even without Pro, where a page turner press only says it needs Pro (unless this is Off) */
    val pageTurnerMode: PageTurnerMode = Settings().pageTurnerMode,
    /** Whether the signed in account has Tabs Lite Pro now, which the Pro settings need */
    val isPlus: Boolean = false,

    /** Without Pro in this edition, the autoscroll and page turner settings are hidden rather than locked. */
    val proAvailable: Boolean = true,
    /** Whether this edition has accounts */
    val accountsAvailable: Boolean = true,
    /** How chord and note names are written */
    val chordNotation: ChordNotation = Settings().chordNotation,
    /** Whether the signed in account is an admin; the admin mode switch is hidden from everyone else */
    val showAdminMode: Boolean = false,
    /** Whether an admin's account does what only admins can, rather than working like anyone's */
    val adminMode: Boolean = false,
    /** Whether the tabs opened and played are remembered on this device */
    val keepPlayHistory: Boolean = Settings().keepPlayHistory,
    /** Whether there is a play history to clear */
    val hasPlayHistory: Boolean = false,
    /** Whether this device is told when moderators answer; null hides the setting (signed out, or a device without push notifications) */
    val reviewNotifications: ReviewPushStatus? = null,
    /** Whether the review emails setting is shown: only signed in, where tabs can be submitted */
    val showReviewEmails: Boolean = false,
    /** Whether moderators' answers are emailed too; null while that isn't known, when it can't be changed */
    val reviewEmails: Boolean? = null,
    /** Whether the review emails couldn't be changed, which the screen says; cleared with [AdvancedSettingsViewModel.onReviewEmailsFailureShown] */
    val reviewEmailsFailed: Boolean = false,
    /** Whether the user, signed out, turned Smart Scroll on, so the screen asks them to sign in; cleared with [AdvancedSettingsViewModel.onSignInPromptClosed] */
    val asksToSignIn: Boolean = false,
) {
    /** Whether the Pro settings (autoscroll button opacity and page turner) are shown, locked or not */
    val showProSettings: Boolean get() = proAvailable
    /** The immersive modes offered, locked or not; an edition without Pro leaves out those that need it */
    val immersiveModes: List<ImmersiveMode> get() = ImmersiveMode.entries.filter { proAvailable || !it.needsPro }
    /** Whether Smart Scroll is shown, locked until sign-in or not; an edition without accounts hides it */
    val showSmartScroll: Boolean get() = accountsAvailable
}

/** The advanced settings screen: theme, autoscroll, the Pro settings and chord notation */
class AdvancedSettingsViewModel(
    /** Where the settings are read and saved */
    private val settings: SettingsRepository,
    /** The signed in account, for its Pro status, and whether this edition has Pro */
    private val account: AccountRepository,
    /** The history that can be cleared here */
    private val playHistory: PlayHistoryRepository,
    /** Turns Smart Scroll on once the user has signed in for it */
    private val accountActions: AccountActions,
    /** Whether and how the user is told about moderators' answers */
    private val reviewNotifications: ReviewNotificationRepository,
) : ViewModel() {
    /** [AdvancedSettingsUiState.asksToSignIn] */
    private val asksToSignIn = MutableStateFlow(false)

    /** [AdvancedSettingsUiState.reviewEmailsFailed] */
    private val reviewEmailsFailed = MutableStateFlow(false)

    /** What the advanced settings screen shows */
    val state: StateFlow<AdvancedSettingsUiState> = combine(
        settings.settings,
        combine(account.isPlus, account.signedInUid, account.hasAdminRole, ::Triple),
        playHistory.hasHistory,
        asksToSignIn,
        combine(reviewNotifications.status, reviewNotifications.reviewEmails, reviewEmailsFailed, ::Triple),
    ) { settings, (isPlus, uid, hasAdminRole), hasPlayHistory, asksToSignIn, (pushStatus, reviewEmails, reviewEmailsFailed) ->
        AdvancedSettingsUiState(
            appTheme = settings.appTheme,
            autoscrollMode = if (uid != null) settings.autoscrollMode else AutoscrollMode.Timed,
            signedIn = uid != null,
            autoscrollButtonOpacity = settings.autoscrollButtonOpacity(isPlus),
            immersiveMode = settings.immersiveMode(isPlus),
            volumeKeysSetSpeed = settings.volumeKeysSetSpeed,
            pageTurnerMode = settings.pageTurnerMode,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
            accountsAvailable = account.accountsAvailable,
            chordNotation = settings.chordNotation,
            showAdminMode = hasAdminRole,
            adminMode = hasAdminRole && settings.adminMode,
            keepPlayHistory = settings.keepPlayHistory,
            hasPlayHistory = hasPlayHistory,
            reviewNotifications = pushStatus.takeIf { uid != null && it != ReviewPushStatus.Unavailable },
            showReviewEmails = uid != null && reviewNotifications.showsReviews,
            reviewEmails = reviewEmails,
            reviewEmailsFailed = reviewEmailsFailed,
            asksToSignIn = asksToSignIn,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdvancedSettingsUiState(proAvailable = account.proAvailable, accountsAvailable = account.accountsAvailable))

    init {
        // someone can sign in from this screen, with the Smart Scroll popup
        viewModelScope.launch { account.signedInUid.collect { if (it != null) reviewNotifications.refreshReviewEmails() } }
    }

    /** Turns notifications about moderators' answers on, once the app may show them (or to start when the system's settings allow them), or off */
    fun setReviewNotifications(on: Boolean) = if (on) reviewNotifications.turnOn() else reviewNotifications.turnOff()

    /** The user turned the notifications on, but then didn't allow the app to show any */
    fun onNotificationsDenied() = reviewNotifications.onPermissionDenied()

    /** Turns the emails about moderators' answers on or off */
    fun setReviewEmails(on: Boolean) {
        viewModelScope.launch { if (!reviewNotifications.setReviewEmails(on)) reviewEmailsFailed.value = true }
    }

    /** The user was told that the review emails couldn't be changed */
    fun onReviewEmailsFailureShown() {
        reviewEmailsFailed.value = false
    }

    /** Saves the app's theme */
    fun setAppTheme(theme: ThemeSelection) {
        viewModelScope.launch { settings.setAppTheme(theme) }
    }

    /** Saves how autoscroll moves through a tab; while signed out, turning Smart Scroll on asks to sign in, and it's on once they have */
    fun setAutoscrollMode(mode: AutoscrollMode) {
        if (account.signedInUid.value == null) {
            if (mode != AutoscrollMode.FollowChords) return
            accountActions.ask(AccountAction.UseSmartScroll)
            asksToSignIn.value = true
            return
        }
        viewModelScope.launch { settings.setAutoscrollMode(mode) }
        UsageMetrics.tabAutoscrollModeChanged(mode)
    }

    /** The popup asking to sign in was closed, or the user signed in */
    fun onSignInPromptClosed() {
        asksToSignIn.value = false
    }

    /** Ignored without Pro */
    fun setAutoscrollButtonOpacity(opacity: Float) {
        if (!account.isPlus.value) return
        viewModelScope.launch { settings.setAutoscrollButtonOpacity(opacity) }
        account.onProFeatureUsed(ProFeature.ButtonOpacity)
    }

    /** Saves when the system bars are hidden on the tab screen; ignored without Pro for a mode that [ImmersiveMode.needsPro] */
    fun setImmersiveMode(mode: ImmersiveMode) {
        if (mode.needsPro && !account.isPlus.value) return
        viewModelScope.launch { settings.setImmersiveMode(mode) }
        if (mode.needsPro) account.onProFeatureUsed(ProFeature.Immersive)
    }

    /** Saves whether the volume keys change the autoscroll speed while autoscroll runs */
    fun setVolumeKeysSetSpeed(on: Boolean) {
        viewModelScope.launch { settings.setVolumeKeysSetSpeed(on) }
    }

    /** Saves what a page turner press does; without Pro, ignored for modes that are [PageTurnerMode.needsPro] */
    fun setPageTurnerMode(mode: PageTurnerMode) {
        val isPlus = account.isPlus.value
        if (!isPlus && mode.needsPro) return
        viewModelScope.launch { settings.setPageTurnerMode(mode) }
        if (isPlus) account.onProFeatureUsed(ProFeature.PageTurner)
    }

    /** Turns admin mode on or off; ignored unless the account is an admin */
    fun setAdminMode(on: Boolean) {
        if (!account.hasAdminRole.value) return
        viewModelScope.launch { settings.setAdminMode(on) }
    }

    /** Starts or stops remembering which tabs are opened and played; what's remembered already stays */
    fun setKeepPlayHistory(on: Boolean) {
        viewModelScope.launch { settings.setKeepPlayHistory(on) }
    }

    /** Forgets every tab that was opened and played */
    fun clearPlayHistory() {
        viewModelScope.launch { playHistory.clear() }
    }

    /** Saves how chord and note names are written */
    fun setChordNotation(notation: ChordNotation) {
        viewModelScope.launch { settings.setChordNotation(notation) }
    }
}
