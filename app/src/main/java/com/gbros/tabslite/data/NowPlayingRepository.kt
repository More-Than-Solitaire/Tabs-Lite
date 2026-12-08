package com.gbros.tabslite.data

import com.gbros.tabslite.data.media.NowPlaying
import com.gbros.tabslite.data.media.NowPlayingSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/**
 * The song another app is playing, which the search bar suggests searching for if the user has
 * turned that on ([Settings.suggestNowPlaying]) and given the app notification access. A Tabs Lite
 * Pro feature.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingRepository(
    private val settings: SettingsRepository,
    private val account: AccountRepository,
    private val source: NowPlayingSource,
) {
    private val _hasAccess = MutableStateFlow(source.hasAccess())

    /**
     * Whether the app may see what's playing. The user grants it in the system settings, so it's
     * only checked again by [refreshAccess].
     */
    val hasAccess: StateFlow<Boolean> = _hasAccess.asStateFlow()

    /**
     * Check [hasAccess] again, e.g. on coming back from the system settings
     */
    fun refreshAccess() {
        _hasAccess.value = source.hasAccess()
    }

    /**
     * The track to suggest searching for, or null if there's none, the user hasn't turned this on,
     * or doesn't have Tabs Lite Pro
     */
    val suggestedTrack: Flow<NowPlaying?> = combine(settings.observe { it.suggestNowPlaying }, hasAccess, account.isPlus) { enabled, access, isPlus ->
        enabled && access && isPlus
    }
        .distinctUntilChanged()
        .flatMapLatest { suggest -> if (suggest) source.track else flowOf(null) }

    /**
     * Turn suggesting the song that's playing on or off. Ignored without Tabs Lite Pro.
     */
    suspend fun setSuggestNowPlaying(enabled: Boolean) {
        if (!account.isPlus.value) return
        refreshAccess()
        settings.setSuggestNowPlaying(enabled)
    }

    /**
     * Whether the search bar shows a banner offering this feature: to Tabs Lite Pro users who
     * haven't got it working yet (it's off, or has no notification access), until they close it
     */
    val offerBanner: Flow<Boolean> = combine(settings.settings, hasAccess, account.isPlus) { settings, access, isPlus ->
        isPlus && !settings.nowPlayingBannerDismissed && !(settings.suggestNowPlaying && access)
    }.distinctUntilChanged()

    /**
     * Never show the banner again
     */
    suspend fun dismissBanner() = settings.setNowPlayingBannerDismissed(true)
}
