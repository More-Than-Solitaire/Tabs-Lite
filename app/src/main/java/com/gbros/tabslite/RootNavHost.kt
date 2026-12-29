package com.gbros.tabslite

import com.gbros.tabslite.ui.search.savedSearchScreen
import com.gbros.tabslite.ui.search.navigateToSavedSearch
import com.gbros.tabslite.ui.review.reviewResponsesScreen
import com.gbros.tabslite.ui.review.navigateToReviewResponses
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.isSiteHomeLink
import com.gbros.tabslite.ui.cast.CastBar
import com.gbros.tabslite.ui.cast.CastBarViewModel
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import com.gbros.tabslite.ui.common.SCREEN_FADE_MS
import com.gbros.tabslite.ui.common.ignoreTouchesBetweenScreens
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.ui.tab.TabRoute
import com.gbros.tabslite.utilities.LocalIsTv
import androidx.navigation.compose.DefaultNavTransitions
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.gbros.tabslite.ui.account.AccountRoute
import com.gbros.tabslite.ui.account.accountScreen
import com.gbros.tabslite.ui.account.navigateToAccount
import com.gbros.tabslite.ui.account.navigateToSignIn
import com.gbros.tabslite.ui.account.navigateToSponsor
import com.gbros.tabslite.ui.account.sponsorScreen
import com.gbros.tabslite.ui.common.SponsorNoticeDialog
import com.gbros.tabslite.ui.common.SponsorNoticeViewModel
import com.gbros.tabslite.ui.account.tvApprovalScreen
import com.gbros.tabslite.ui.create.createTabContentScreen
import com.gbros.tabslite.ui.create.navigateToCreateTab
import com.gbros.tabslite.ui.create.navigateToDraft
import com.gbros.tabslite.ui.drafts.draftsScreen
import com.gbros.tabslite.ui.drafts.navigateToDrafts
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.ui.create.navigateToTabGuide
import com.gbros.tabslite.ui.create.navigateToVersionOfFix
import com.gbros.tabslite.ui.create.tabGuideScreen
import com.gbros.tabslite.ui.create.navigateToCreatedTab
import com.gbros.tabslite.ui.create.navigateToEditOwnTab
import com.gbros.tabslite.ui.create.navigateToPrefilledCreateTabContent
import com.gbros.tabslite.ui.create.navigateToSuggestTabFix
import com.gbros.tabslite.ui.home.HomeRoute
import com.gbros.tabslite.ui.home.homeScreen
import com.gbros.tabslite.ui.home.popUpToHome
import com.gbros.tabslite.ui.playlist.navigateToPlaylist
import com.gbros.tabslite.ui.playlist.playlistScreen
import com.gbros.tabslite.ui.search.artistSongsScreen
import com.gbros.tabslite.ui.search.QuickSearchRoute
import com.gbros.tabslite.ui.search.navigateToArtistSongs
import com.gbros.tabslite.ui.search.navigateToQuickSearch
import com.gbros.tabslite.ui.search.quickSearchScreen
import com.gbros.tabslite.ui.search.navigateToSearch
import com.gbros.tabslite.ui.search.searchScreen
import com.gbros.tabslite.ui.playlist.sharedPlaylistScreen
import com.gbros.tabslite.ui.search.navigateToSongVersion
import com.gbros.tabslite.ui.search.songVersionScreen
import com.gbros.tabslite.ui.settings.advancedSettingsScreen
import com.gbros.tabslite.ui.settings.navigateToAdvancedSettings
import com.gbros.tabslite.ui.tab.navigateToPlaylistEntry
import com.gbros.tabslite.ui.tab.enterUnderTab
import com.gbros.tabslite.ui.tab.slideOffScreen
import com.gbros.tabslite.ui.tab.navigateToTab
import com.gbros.tabslite.ui.tab.swapToPlaylistEntry
import com.gbros.tabslite.ui.tab.swapToTab
import com.gbros.tabslite.ui.tab.tabScreen
import com.gbros.tabslite.ui.tab.tabPane
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.OnKeyboardShortcut
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.gbros.tabslite.utilities.AppShortcut
import com.gbros.tabslite.utilities.appShortcut
import com.gbros.tabslite.utilities.KeyboardShortcutHelp
import com.gbros.tabslite.ui.common.KeyboardShortcutsDialog
import com.gbros.tabslite.utilities.goBackInApp
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import com.gbros.tabslite.utilities.handleShortcut
import com.gbros.tabslite.utilities.isSearchShortcut
import com.gbros.tabslite.utilities.modifiers
import androidx.compose.ui.input.key.key
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import com.gbros.tabslite.ui.tuner.navigateToTuner
import com.gbros.tabslite.ui.tuner.navigateToTuningPicker
import com.gbros.tabslite.ui.tuner.tunerScreen
import com.gbros.tabslite.ui.tuner.tuningPickerScreen

/**
 * Every screen of the app, each passed its navigation to the others, since screens don't reference each other.
 * [newIntents] are links that open the app while it's running; the [NavHost] handles the one that launched it.
 */
@Composable
fun TabsLiteNavGraph(newIntents: Flow<Intent> = emptyFlow()) {
    val navController = rememberNavController()
    DisposableEffect(navController) {
        val stopTracking = EditionServices.trackScreens(navController)
        onDispose { stopTracking() }
    }

    LaunchedEffect(newIntents) {
        newIntents.collect { intent ->
            // opened over what's open, so Back returns to it. handleDeepLink would clear the back
            // stack, or with FLAG_ACTIVITY_NEW_TASK restart the whole task.
            val uri = intent.data ?: return@collect
            if (isSiteHomeLink(uri.toString())) navController.popUpToHome()
            else if (navController.graph.hasDeepLink(uri)) navController.navigate(uri)
        }
    }

    // on a TV, the phone remote (Cast) opens tabs; the tab screen handles the rest of its commands
    val isTv = LocalIsTv.current
    val castReceiver = LocalContext.current.appContainer.castReceiver
    LaunchedEffect(isTv, castReceiver) {
        if (!isTv) return@LaunchedEffect
        // a phone that opened the app may have asked for its tab before this collects
        castReceiver.commands.onSubscription { castReceiver.pendingOpen.value?.let { emit(it) } }.collect { command ->
            when (command) {
                is CastCommand.OpenTab -> {
                    // a tab already open for it only needs the settings, which its screen applies
                    val open = navController.currentBackStackEntry?.takeIf { it.destination.hasRoute<TabRoute>() }
                    if (open?.toRoute<TabRoute>()?.tabId != command.tabId) {
                        if (open != null) navController.swapToTab(command.tabId, TabSource.REMOTE)
                        else navController.navigateToTab(command.tabId, TabSource.REMOTE)
                    }
                }
                CastCommand.Stop -> navController.popUpToHome()
                else -> Unit
            }
        }
    }
    // Without accounts (foss) these routes aren't registered (tabs are created and edited on tabslite.com).
    // The screens hide the buttons that would open them; navigation from one that doesn't only logs a warning.
    val app = LocalContext.current.appContainer
    val accounts = app.edition.accountsAvailable
    val navigateToAccount: () -> Unit = if (accounts) navController::navigateToAccount else ({ logNoAccounts("the account screen") })
    val navigateToSignIn: () -> Unit = if (accounts) navController::navigateToSignIn else ({ logNoAccounts("signing in") })
    val navigateToCreateTab: (importUri: String?, songQuery: String?) -> Unit =
        if (accounts) { importUri, songQuery -> navController.navigateToCreateTab(importUri, songQuery) } else ({ _, _ -> logNoAccounts("create tab") })
    val navigateToNewVersion: (String, String, String?) -> Unit =
        if (accounts) navController::navigateToPrefilledCreateTabContent else ({ _, _, _ -> logNoAccounts("new tab version") })
    val navigateToSuggestFix: (String, String, String?) -> Unit =
        if (accounts) navController::navigateToSuggestTabFix else ({ _, _, _ -> logNoAccounts("suggest a fix") })
    val navigateToEditOwnTab: (String, String, String?) -> Unit =
        if (accounts) navController::navigateToEditOwnTab else ({ _, _, _ -> logNoAccounts("edit own tab") })
    val navigateToDraft: (DraftSummary) -> Unit = if (accounts) navController::navigateToDraft else ({ logNoAccounts("a draft") })

    if (accounts) {
        // a sign-in link opened on a device that didn't request it: the account screen asks for the email.
        // Once per link, not again when the activity is recreated after the user left it.
        val emailLinkNeedsAccountScreen by app.account.emailLinkNeedsAccountScreen.collectAsState()
        LaunchedEffect(emailLinkNeedsAccountScreen) {
            if (!emailLinkNeedsAccountScreen) return@LaunchedEffect
            if (navController.currentDestination?.hasRoute<AccountRoute>() != true) {
                navController.navigateToAccount()
            }
            app.account.accountScreenOpenedForEmailLink()
        }
    }

    // on a wide window, the lists of songs show the tab picked beside them
    val tabPane = remember(navController, accounts) {
        tabPane(
            onNavigateToArtistIdSongList = navController::navigateToArtistSongs,
            onNavigateToNewVersion = navigateToNewVersion,
            onNavigateToSuggestFix = navigateToSuggestFix,
            onNavigateToEditOwnTab = navigateToEditOwnTab,
            onNavigateToDraft = navigateToDraft,
            onNavigateToAccount = navigateToAccount,
            onNavigateToSignIn = navigateToSignIn,
        )
    }

    // Ctrl+F on a screen without a search bar (whose own handler comes first) opens one over it, which loses
    // nothing written there
    OnKeyboardShortcut { event ->
        handleShortcut(event, Unit.takeIf { isSearchShortcut(event.key, event.modifiers) }) {
            if (event.nativeKeyEvent.repeatCount == 0) navController.navigateToQuickSearch()
            true
        }
    }
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    OnKeyboardShortcut { event ->
        handleShortcut(event, appShortcut(event.key, event.modifiers)) { shortcut ->
            if (event.nativeKeyEvent.repeatCount == 0) when (shortcut) {
                AppShortcut.Back -> backDispatcher?.goBackInApp()
                AppShortcut.ShowShortcuts -> KeyboardShortcutHelp.showList()
            }
            true
        }
    }

    // over whichever screen is open
    KeyboardShortcutHelp.shownList?.let { KeyboardShortcutsDialog(it, onDismiss = KeyboardShortcutHelp::closeList) }
    val sponsorNoticeViewModel = viewModel { SponsorNoticeViewModel(app.sponsorships) }
    val sponsorNotice by sponsorNoticeViewModel.state.collectAsStateWithLifecycle()
    sponsorNotice.notice?.let { SponsorNoticeDialog(it, onThank = sponsorNoticeViewModel::onThank, onDismiss = sponsorNoticeViewModel::onDismiss) }

    val castBarViewModel = viewModel { CastBarViewModel(app.cast) }
    val castBar by castBarViewModel.state.collectAsStateWithLifecycle()
    // not over the keyboard
    val showCastBar = castBar.visible && WindowInsets.ime.getBottom(LocalDensity.current) == 0
    Column(modifier = Modifier.fillMaxSize()) {
    ScreenNavHost(
        navController = navController,
        // the bar is above the system's navigation bar then, so the screens needn't be
        modifier = Modifier.weight(1f).then(
            if (showCastBar) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier
        ).ignoreTouchesBetweenScreens(navController),
    ) {
        homeScreen(
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTab = navController::navigateToTab,
            onNavigateToSavedSearch = navController::navigateToSavedSearch,
            onNavigateToPlaylist = navController::navigateToPlaylist,
            onNavigateToPlaylistEntry = navController::navigateToPlaylistEntry,
            onNavigateToCreateTab = { importUri -> navigateToCreateTab(importUri, null) },
            onNavigateToAccount = navigateToAccount,
            onNavigateToTuner = navController::navigateToTuner,
            onNavigateToAdvancedSettings = navController::navigateToAdvancedSettings,
            onNavigateToReviewResponses = navController::navigateToReviewResponses,
            onNavigateToDrafts = navController::navigateToDrafts,
            tabPane = tabPane,
        )

        advancedSettingsScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToAccount = navigateToAccount,
            onNavigateToSignIn = navigateToSignIn,
        )

        sharedPlaylistScreen(
            onNavigateToTab = { navController.navigateToTab(it, TabSource.SHARED_PLAYLIST) },
            onSavedCopy = { playlistId ->
                // replace the shared playlist with the saved copy, so Back doesn't return to it
                navController.popBackStack()
                navController.navigateToPlaylist(playlistId)
            },
            onNavigateToSignIn = navigateToSignIn,
            onNavigateBack = navController::popBackStack,
            tabPane = tabPane,
        )

        tunerScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToAccount = navigateToAccount,
            onNavigateToTuningPicker = navController::navigateToTuningPicker
        )

        tuningPickerScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToAccount = navigateToAccount
        )

        tabScreen(
            onNavigateBack = navController::popBackStack,
            onNavigateToArtistIdSongList = navController::navigateToArtistSongs,
            onNavigateToTabVersionById = navController::swapToTab,
            onNavigateToPlaylistEntry = { navController.navigateToPlaylistEntry(it, TabSource.PLAYLIST_NAVIGATION) },
            onOpenAsPlaylistEntry = navController::swapToPlaylistEntry,
            onNavigateToNewVersion = navigateToNewVersion,
            onNavigateToSuggestFix = navigateToSuggestFix,
            onNavigateToEditOwnTab = navigateToEditOwnTab,
            onNavigateToDraft = navigateToDraft,
            onNavigateToAccount = navigateToAccount,
            onNavigateToSignIn = navigateToSignIn,
        )

        playlistScreen(
            onNavigateToTabByPlaylistEntryId = { navController.navigateToPlaylistEntry(it, TabSource.PLAYLIST) },
            onNavigateToAccount = navigateToAccount,
            onNavigateBack = navController::popBackStack,
            tabPane = tabPane,
        )

        searchScreen(
            onNavigateToSongId = navController::navigateToSongVersion,
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTabByTabId = { navController.navigateToTab(it, TabSource.SEARCH) },
            onNavigateToPlaylistEntryByEntryId = { navController.navigateToPlaylistEntry(it, TabSource.SEARCH) },
            onNavigateBack = navController::leaveSearch,
            onNavigateToCreateTab = { songQuery -> navigateToCreateTab(null, songQuery) },
            tabPane = tabPane,
        )
        savedSearchScreen(
            onNavigateToSongId = navController::navigateToSongVersion,
            onNavigateToTabByTabId = { navController.navigateToTab(it, TabSource.SEARCH) },
            onNavigateToPlaylistEntryByEntryId = { navController.navigateToPlaylistEntry(it, TabSource.SEARCH) },
            onNavigateBack = navController::leaveSearch,
            onNavigateToCreateTab = { songQuery -> navigateToCreateTab(null, songQuery) },
            tabPane = tabPane,
        )

        quickSearchScreen(
            onNavigateToSearch = navController::navigateToSearch,
            // Back from a tab picked here goes to the screen under the search bar
            onNavigateToTabByTabId = {
                navController.popBackStack()
                navController.navigateToTab(it, TabSource.SEARCH)
            },
            onNavigateToPlaylistEntryByEntryId = {
                navController.popBackStack()
                navController.navigateToPlaylistEntry(it, TabSource.SEARCH)
            },
            // not if it's already closing, which would close the screen under it too
            onNavigateBack = { if (navController.currentDestination?.hasRoute<QuickSearchRoute>() == true) navController.popBackStack() },
        )

        artistSongsScreen(
            onNavigateToSongId = navController::navigateToSongVersion,
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateToTabByTabId = { navController.navigateToTab(it, TabSource.SEARCH) },
            onNavigateToPlaylistEntryByEntryId = { navController.navigateToPlaylistEntry(it, TabSource.SEARCH) },
            onNavigateBack = navController::leaveSearch,
            tabPane = tabPane,
        )

        songVersionScreen(
            onNavigateToTabByTabId = { navController.navigateToTab(it, TabSource.SEARCH) },
            onNavigateToTabByPlaylistEntryId = { navController.navigateToPlaylistEntry(it, TabSource.SEARCH) },
            onNavigateToSearch = navController::navigateToSearch,
            onNavigateBack = navController::popBackStack,
            tabPane = tabPane,
        )

        // the account screen, and creating, importing and editing tabs (submitting them needs an account)
        if (accounts) {
            reviewResponsesScreen(
                onNavigateToTab = { navController.navigateToTab(it, TabSource.REVIEW_RESPONSE) },
                onNavigateBack = navController::popBackStack,
            )
            accountScreen(
                onNavigateBack = navController::popBackStack,
                // not if the user went back just as it signed in, which would close the screen under it too
                onSignedIn = { if (navController.currentDestination?.hasRoute<AccountRoute>() == true) navController.popBackStack() },
                onNavigateToSponsor = navController::navigateToSponsor,
            )
            sponsorScreen(onNavigateBack = navController::popBackStack)
            tvApprovalScreen(
                onNavigateBack = navController::popBackStack,
                onNavigateToSignIn = navigateToSignIn,
            )
            createTabContentScreen(
                onNavigateToTabByTabId = navController::navigateToCreatedTab,
                onNavigateBack = navController::popBackStack,
                onNavigateToSignIn = navigateToSignIn,
                onNavigateToGuide = navController::navigateToTabGuide,
                onNavigateToVersionOfFix = navController::navigateToVersionOfFix,
                onNavigateToDrafts = navController::navigateToDrafts,
            )
            draftsScreen(onNavigateToDraft = navController::navigateToDraft, onNavigateBack = navController::popBackStack)
            tabGuideScreen(onNavigateBack = navController::popBackStack)
        }
    }
    if (showCastBar) {
        CastBar(
            state = castBar,
            onOpen = {
                val entryId = castBar.entryId
                val tabId = castBar.tabId
                if (entryId != null) navController.navigateToPlaylistEntry(entryId, TabSource.CAST_BAR)
                else if (tabId != null) navController.navigateToTab(tabId, TabSource.CAST_BAR)
            },
        )
    }
    }
}

/** The app's [NavHost], starting at home: screens fade into each other, except that a tab slides off the screen Back returns to */
@Composable
internal fun ScreenNavHost(navController: NavHostController, modifier: Modifier = Modifier, builder: NavGraphBuilder.() -> Unit) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
        enterTransition = { fadeIn(tween(SCREEN_FADE_MS)) },
        exitTransition = { fadeOut(tween(SCREEN_FADE_MS)) },
        popEnterTransition = { enterUnderTab() ?: fadeIn(tween(SCREEN_FADE_MS)) },
        popExitTransition = { slideOffScreen() ?: fadeOut(tween(SCREEN_FADE_MS)) },
        // the system's Back, button or gesture, uses only these, which would otherwise shrink the tab
        predictivePopEnterTransition = { edge -> enterUnderTab() ?: DefaultNavTransitions.predictivePopEnterTransition(this, edge) },
        predictivePopExitTransition = { edge -> slideOffScreen() ?: DefaultNavTransitions.predictivePopExitTransition(this, edge) },
        builder = builder,
    )
}

/** Logs a navigation to [destination], which this edition (without accounts) doesn't register */
private fun logNoAccounts(destination: String) {
    AppLog.w("TabsLiteNavGraph", "Navigation to $destination, which this edition (without accounts) doesn't have")
}

/** Leaves the results of a search: back to the screen it was opened over with the shortcut, or else home */
internal fun NavController.leaveSearch() {
    if (!popBackStack<QuickSearchRoute>(inclusive = true)) popUpToHome()
}
