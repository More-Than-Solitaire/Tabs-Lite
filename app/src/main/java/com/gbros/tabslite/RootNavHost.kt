package com.gbros.tabslite

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.gbros.tabslite.ui.account.AccountRoute
import com.gbros.tabslite.ui.account.accountScreen
import com.gbros.tabslite.ui.account.navigateToAccount
import com.gbros.tabslite.ui.create.createSongScreen
import com.gbros.tabslite.ui.create.createTabContentScreen
import com.gbros.tabslite.ui.create.createTabScreen
import com.gbros.tabslite.ui.create.navigateToCreateSong
import com.gbros.tabslite.ui.create.navigateToCreateTabContent
import com.gbros.tabslite.ui.create.navigateToCreateTab
import com.gbros.tabslite.ui.create.navigateToEditOwnTab
import com.gbros.tabslite.ui.create.navigateToPrefilledCreateTabContent
import com.gbros.tabslite.ui.create.navigateToSuggestTabFix
import com.gbros.tabslite.ui.home.HomeRoute
import com.gbros.tabslite.ui.home.homeScreen
import com.gbros.tabslite.ui.home.popUpToHome
import com.gbros.tabslite.ui.playlist.navigateToPlaylistDetail
import com.gbros.tabslite.ui.playlist.playlistDetailScreen
import com.gbros.tabslite.ui.search.listSongsByArtistIdScreen
import com.gbros.tabslite.ui.search.navigateToArtistIdSongList
import com.gbros.tabslite.ui.search.navigateToSearch
import com.gbros.tabslite.ui.search.navigateToSongSelection
import com.gbros.tabslite.ui.search.searchByTitleScreen
import com.gbros.tabslite.ui.search.selectSongByTitleScreen
import com.gbros.tabslite.ui.playlist.sharedPlaylistScreen
import com.gbros.tabslite.ui.search.navigateToSongVersion
import com.gbros.tabslite.ui.search.songVersionScreen
import com.gbros.tabslite.ui.settings.advancedSettingsScreen
import com.gbros.tabslite.ui.settings.navigateToAdvancedSettings
import com.gbros.tabslite.ui.tab.navigateToPlaylistEntry
import com.gbros.tabslite.ui.tab.navigateToTab
import com.gbros.tabslite.ui.tab.swapToTab
import com.gbros.tabslite.ui.tab.tabScreen
import com.gbros.tabslite.utilities.SentryScreens
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import com.gbros.tabslite.ui.tuner.navigateToTuner
import com.gbros.tabslite.ui.tuner.navigateToTuningPicker
import com.gbros.tabslite.ui.tuner.tunerScreen
import com.gbros.tabslite.ui.tuner.tuningPickerScreen

/**
 * This nav graph is a collection of all pages in the app, and has the responsibility of passing nav
 * args between screens to keep each screen definition modular and decoupled
 */
/**
 * @param newIntents Links that opened the app while it was already running. The link that launched
 * it is handled by the [NavHost] itself.
 */
@Composable
fun TabsLiteNavGraph(newIntents: Flow<Intent> = emptyFlow()) {
    val navController = rememberNavController()
    DisposableEffect(navController) {
        val listener = SentryScreens.track(navController)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    LaunchedEffect(newIntents) {
        newIntents.collect { intent -> navController.handleDeepLink(intent) }
    }

    // a sign-in link opened on a device that didn't request it: the account screen asks for the
    // email address to finish signing in
    val pendingEmailLink by LocalContext.current.appContainer.account.pendingEmailLink.collectAsState()
    LaunchedEffect(pendingEmailLink) {
        if (pendingEmailLink != null && navController.currentDestination?.hasRoute<AccountRoute>() != true) {
            navController.navigateToAccount()
        }
    }

    NavHost(navController = navController, startDestination = HomeRoute) {
        homeScreen(
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTab = navController::navigateToTab,
            onNavigateToPlaylist = navController::navigateToPlaylistDetail,
            onNavigateToPlaylistEntry = navController::navigateToPlaylistEntry,
            onNavigateToCreateTab = navController::navigateToCreateTab,
            onNavigateToAccount = navController::navigateToAccount,
            onNavigateToTuner = navController::navigateToTuner,
            onNavigateToAdvancedSettings = navController::navigateToAdvancedSettings
        )

        accountScreen(
            onNavigateBack = navController::popBackStack
        )

        advancedSettingsScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToAccount = navController::navigateToAccount
        )

        sharedPlaylistScreen(
            onNavigateToTab = { navController.navigateToTab(it, TabSource.SHARED_PLAYLIST) },
            onSavedCopy = { playlistId ->
                // replace the shared playlist with the saved copy, so Back doesn't return to it
                navController.popBackStack()
                navController.navigateToPlaylistDetail(playlistId)
            },
            onNavigateToAccount = navController::navigateToAccount,
            onNavigateBack = navController::popBackStack
        )

        tunerScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToAccount = navController::navigateToAccount,
            onNavigateToTuningPicker = navController::navigateToTuningPicker
        )

        tuningPickerScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToAccount = navController::navigateToAccount
        )

        tabScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToArtistIdSongList = navController::navigateToArtistIdSongList,
            onNavigateToTabVersionById = navController::swapToTab,
            onNavigateToPlaylistEntry = { navController.navigateToPlaylistEntry(it, TabSource.PLAYLIST_NAVIGATION) },
            onNavigateToNewVersion = navController::navigateToPrefilledCreateTabContent,
            onNavigateToSuggestFix = navController::navigateToSuggestTabFix,
            onNavigateToEditOwnTab = navController::navigateToEditOwnTab,
            onNavigateToAccount = navController::navigateToAccount
        )

        playlistDetailScreen(
            onNavigateToTabByPlaylistEntryId = { navController.navigateToPlaylistEntry(it, TabSource.PLAYLIST) },
            onNavigateToPlus = navController::navigateToAccount,
            onNavigateBack = navController::popBackStack
        )

        searchByTitleScreen(
            onNavigateToSongId = navController::navigateToSongVersion,
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTabByTabId = { navController.navigateToTab(it, TabSource.SEARCH) },
            onNavigateToPlaylistEntryByEntryId = { navController.navigateToPlaylistEntry(it, TabSource.SEARCH) },
            onNavigateBack = navController::popUpToHome
        )

        listSongsByArtistIdScreen(
            onNavigateToSongId = navController::navigateToSongVersion,
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTabByTabId = { navController.navigateToTab(it, TabSource.SEARCH) },
            onNavigateToPlaylistEntryByEntryId = { navController.navigateToPlaylistEntry(it, TabSource.SEARCH) },
            onNavigateBack = navController::popUpToHome
        )

        selectSongByTitleScreen(
            onNavigateToSongId = navController::navigateToCreateTabContent,
            onNavigateToSearch = navController::navigateToSongSelection,
            onNavigateBack = navController::popUpToHome,
            onNavigateToCreateNewSong = navController::navigateToCreateSong
        )

        createSongScreen(
            onNavigateBack = navController::popBackStack,
            navigateToCreateTabContent = navController::navigateToCreateTabContent,
            onNavigateToAccount = navController::navigateToAccount
        )

        songVersionScreen(
            onNavigateToTabByTabId = { navController.navigateToTab(it, TabSource.SEARCH) },
            onNavigateToTabByPlaylistEntryId = { navController.navigateToPlaylistEntry(it, TabSource.SEARCH) },
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateBack = navController::popBackStack
        )

        createTabScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToSongSelection = navController::navigateToSongSelection,
            onNavigateToAccount = navController::navigateToAccount
        )

        createTabContentScreen(
            onNavigateToTabByTabId = { navController.navigateToTab(it, TabSource.CREATED) },
            onNavigateBack = navController::popBackStack,
            onNavigateToAccount = navController::navigateToAccount
        )

    }
}
