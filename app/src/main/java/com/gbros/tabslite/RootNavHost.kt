package com.gbros.tabslite

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.gbros.tabslite.view.account.ACCOUNT_ROUTE
import com.gbros.tabslite.view.account.accountScreen
import com.gbros.tabslite.view.account.navigateToAccount
import com.gbros.tabslite.view.createtab.createSongScreen
import com.gbros.tabslite.view.createtab.createTabContentPrefilledScreen
import com.gbros.tabslite.view.createtab.createTabContentScreen
import com.gbros.tabslite.view.createtab.createTabScreen
import com.gbros.tabslite.view.createtab.navigateToCreateSong
import com.gbros.tabslite.view.createtab.navigateToCreateTabContent
import com.gbros.tabslite.view.createtab.navigateToCreateTab
import com.gbros.tabslite.view.createtab.navigateToPrefilledCreateTabContent
import com.gbros.tabslite.view.homescreen.HOME_ROUTE
import com.gbros.tabslite.view.homescreen.homeScreen
import com.gbros.tabslite.view.homescreen.popUpToHome
import com.gbros.tabslite.view.playlists.navigateToPlaylistDetail
import com.gbros.tabslite.view.playlists.playlistDetailScreen
import com.gbros.tabslite.view.searchresultsonglist.listSongsByArtistIdScreen
import com.gbros.tabslite.view.searchresultsonglist.navigateToArtistIdSongList
import com.gbros.tabslite.view.searchresultsonglist.navigateToSearch
import com.gbros.tabslite.view.searchresultsonglist.navigateToSongSelection
import com.gbros.tabslite.view.searchresultsonglist.searchByTitleScreen
import com.gbros.tabslite.view.searchresultsonglist.selectSongByTitleScreen
import com.gbros.tabslite.view.sharedplaylist.sharedPlaylistScreen
import com.gbros.tabslite.ui.search.navigateToSongVersion
import com.gbros.tabslite.ui.search.songVersionScreen
import com.gbros.tabslite.view.tabview.navigateToPlaylistEntry
import com.gbros.tabslite.view.tabview.navigateToTab
import com.gbros.tabslite.view.tabview.playlistEntryScreen
import com.gbros.tabslite.view.tabview.swapToTab
import com.gbros.tabslite.view.tabview.tabScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import com.gbros.tabslite.view.tuner.navigateToTuner
import com.gbros.tabslite.view.tuner.tunerScreen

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

    LaunchedEffect(newIntents) {
        newIntents.collect { intent -> navController.handleDeepLink(intent) }
    }

    // a sign-in link opened on a device that didn't request it: the account screen asks for the
    // email address to finish signing in
    val pendingEmailLink by LocalContext.current.appContainer.account.pendingEmailLink.collectAsState()
    LaunchedEffect(pendingEmailLink) {
        if (pendingEmailLink != null && navController.currentDestination?.route != ACCOUNT_ROUTE) {
            navController.navigateToAccount()
        }
    }

    NavHost(navController = navController, startDestination = HOME_ROUTE) {
        homeScreen(
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTab = navController::navigateToTab,
            onNavigateToPlaylist = navController::navigateToPlaylistDetail,
            onNavigateToPlaylistEntry = navController::navigateToPlaylistEntry,
            onNavigateToCreateTab = navController::navigateToCreateTab,
            onNavigateToAccount = navController::navigateToAccount,
            onNavigateToTuner = navController::navigateToTuner
        )

        accountScreen(
            onNavigateBack = navController::popBackStack
        )

        sharedPlaylistScreen(
            onNavigateToTab = navController::navigateToTab,
            onSavedCopy = { playlistId ->
                // replace the shared playlist with the saved copy, so Back doesn't return to it
                navController.popBackStack()
                navController.navigateToPlaylistDetail(playlistId)
            },
            onNavigateBack = navController::popBackStack
        )

        tunerScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToAccount = navController::navigateToAccount
        )

        tabScreen (
            onNavigateBack = navController::popBackStack,
            onNavigateToArtistIdSongList = navController::navigateToArtistIdSongList,
            onNavigateToTabVersionById = navController::swapToTab,
            onNavigateToEditTab = navController::navigateToPrefilledCreateTabContent,
            onNavigateToAccount = navController::navigateToAccount
        )

        playlistEntryScreen (
            onNavigateToPlaylistEntry = navController::navigateToPlaylistEntry,
            onNavigateBack = navController::popBackStack,
            onNavigateToArtistIdSongList = navController::navigateToArtistIdSongList,
            onNavigateToTabVersionById = navController::swapToTab,
            onNavigateToEditTab = navController::navigateToPrefilledCreateTabContent,
            onNavigateToAccount = navController::navigateToAccount
        )

        playlistDetailScreen(
            onNavigateToTabByPlaylistEntryId = navController::navigateToPlaylistEntry,
            onNavigateToPlus = navController::navigateToAccount,
            onNavigateBack = navController::popBackStack
        )

        searchByTitleScreen(
            onNavigateToSongId = navController::navigateToSongVersion,
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTabByTabId = navController::navigateToTab,
            onNavigateToPlaylistEntryByEntryId = navController::navigateToPlaylistEntry,
            onNavigateBack = navController::popUpToHome
        )

        listSongsByArtistIdScreen(
            onNavigateToSongId = navController::navigateToSongVersion,
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTabByTabId = navController::navigateToTab,
            onNavigateToPlaylistEntryByEntryId = navController::navigateToPlaylistEntry,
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
            navigateToCreateTabContent = navController::navigateToCreateTabContent
        )

        songVersionScreen(
            onNavigateToTabByTabId = navController::navigateToTab,
            onNavigateToTabByPlaylistEntryId = navController::navigateToPlaylistEntry,
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateBack = navController::popBackStack
        )

        createTabScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToSongSelection = navController::navigateToSongSelection
        )

        createTabContentScreen(
            onNavigateToTabByTabId = navController::navigateToTab,
            onNavigateBack = navController::popBackStack
        )

        createTabContentPrefilledScreen(
            onNavigateToTabByTabId = navController::navigateToTab,
            onNavigateBack = navController::popBackStack
        )
    }
}
