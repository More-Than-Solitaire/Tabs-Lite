package com.gbros.tabslite.ui.tab

import kotlin.math.roundToInt
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.gbros.tabslite.data.SongColumns
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.layout.fillMaxHeight
import kotlinx.coroutines.flow.merge
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.background
import com.gbros.tabslite.ui.common.TabPlace
import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.navigation.NavBackStackEntry
import com.gbros.tabslite.data.ImmersiveMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.LifecycleOwner
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import com.gbros.tabslite.audio.SeekPrecision
import com.gbros.tabslite.utilities.noFocusRing
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.savedStateHandleIfKept
import com.gbros.tabslite.ui.common.TabPane
import com.gbros.tabslite.ui.common.TabTarget
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.TabLink
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.HideSystemBars
import com.gbros.tabslite.utilities.KeepScreenOn
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.hasMicrophone
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import com.gbros.tabslite.utilities.SafeUriHandler
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.ui.common.JoinWithInvite
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.utilities.tryOpenUri
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.platform.ActivityUiHost
import com.gbros.tabslite.utilities.findActivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.sqrt
import androidx.compose.runtime.State
import androidx.compose.ui.text.TextMeasurer
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabViewMode

/** How long the tab screen takes to slide away when the user goes back, in ms */
private const val SLIDE_MS = 250
/** The font size, in sp, when the theme's body font size is neither in sp nor em */
private const val FALLBACK_FONT_SIZE_SP = 14f
/** Approximate rendered line height as a multiple of the font size, for scrolling by lines */
private const val LINE_HEIGHT_FACTOR = 1.5f

/** How much of the tab a TV keeps laid out beyond what it shows: a screen ahead, and half one behind */
@OptIn(ExperimentalFoundationApi::class)
private val TV_CACHE_WINDOW = LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f)
/** How many columns of pinned chords a TV shows until the user picks */
private const val TV_CHORD_COLUMNS = 2

/** Where a tab screen opens from that carries on the one before it, so it keeps the cast remote pulled up or down as that one had it */
private val KEEPS_REMOTE_EXPANDED = setOf(UsageMetrics.TabSource.PLAYLIST_NAVIGATION, UsageMetrics.TabSource.ADDED_TO_PLAYLIST)

/** A tab opened by its ID */
@Serializable
data class TabRoute(
    /** The tab's ID */
    val tabId: String,
    /** The secret of an invite to a private tab, from its invite link */
    val invite: String? = null,
    /** Where it was opened from (a [UsageMetrics.TabSource] value), for usage metrics; null for a link */
    val source: String? = null,
)

/** A tab opened from a playlist (or Favorites), which saves its transposition with the entry and can move to the next and previous ones */
@Serializable
data class PlaylistEntryRoute(
    /** The playlist entry's ID */
    val entryId: Int,
    /** Where it was opened from (a [UsageMetrics.TabSource] value), for usage metrics */
    val source: String? = null,
    /** Where in the tab to start ([TabPlace.item]) */
    val placeItem: Int = 0,
    /** [TabPlace.offsetPx] of [placeItem] */
    val placeOffsetPx: Int = 0,
    /** Whether to start autoscrolling ([TabPlace.autoscrolling]) */
    val autoscrolling: Boolean = false,
) {
    /** Where in the tab to start */
    val place: TabPlace get() = TabPlace(placeItem, placeOffsetPx, autoscrolling)
}

/** Opens the tab with [tabId], from [source]. */
fun NavController.navigateToTab(tabId: String, source: UsageMetrics.TabSource = UsageMetrics.TabSource.LINK) {
    navigate(TabRoute(tabId, source = source.value))
}

/** Opens the tab with [tabId] in place of the current screen if that's a tab opened by ID, so Back skips it */
fun NavController.swapToTab(tabId: String, source: UsageMetrics.TabSource = UsageMetrics.TabSource.VERSION) {
    navigateReplacingCurrent<TabRoute>(TabRoute(tabId, source = source.value))
}

/** Opens a playlist entry in place of the current screen if that's one, so moving through a playlist doesn't fill the back stack */
fun NavController.navigateToPlaylistEntry(entryId: Int, source: UsageMetrics.TabSource? = null) {
    navigateReplacingCurrent<PlaylistEntryRoute>(PlaylistEntryRoute(entryId, source?.value))
}

/** Shows the tab on this screen as the playlist entry [entryId] it was just added as, still at [place], in place of the screen, so Back skips it */
fun NavController.swapToPlaylistEntry(entryId: Int, place: TabPlace) {
    navigateReplacingCurrent<TabRoute>(
        PlaylistEntryRoute(entryId, UsageMetrics.TabSource.ADDED_TO_PLAYLIST.value, place.item, place.offsetPx, place.autoscrolling)
    )
}

/** Navigates to [route], first taking the current screen (only that one) off the back stack if it's a [T] */
private inline fun <reified T : Any> NavController.navigateReplacingCurrent(route: Any) {
    val current = currentBackStackEntry?.takeIf { it.destination.hasRoute<T>() }
    navigate(route) {
        // the newest entry for this destination, which is the current one
        if (current != null) popUpTo(current.destination.id) { inclusive = true }
    }
}

/** Whether the screen being left is a tab */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.leavesTab(): Boolean =
    initialState.destination.let { it.hasRoute<TabRoute>() || it.hasRoute<PlaylistEntryRoute>() }

/** How the screen Back returns to comes in from a tab: there from the start, as the tab slides off it. Null from other screens. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.enterUnderTab(): EnterTransition? =
    if (leavesTab()) EnterTransition.None else null

/** How the tab screen goes when the user goes back, a back gesture dragging it: off to the side, showing the screen under it, rather than see-through over it. Null for other screens. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.slideOffScreen(): ExitTransition? =
    if (leavesTab()) slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(SLIDE_MS)) else null

/** Registers the tab screen, for both tabs opened by ID ([TabRoute]) and playlist entries ([PlaylistEntryRoute]) */
fun NavGraphBuilder.tabScreen(
    onNavigateBack: () -> Unit,
    onNavigateToArtistIdSongList: (artistId: String, artistName: String) -> Unit,
    onNavigateToTabVersionById: (id: String, source: UsageMetrics.TabSource) -> Unit,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
    onOpenAsPlaylistEntry: (entryId: Int, place: TabPlace) -> Unit,
    onNavigateToNewVersion: (songId: String, tabId: String) -> Unit,
    onNavigateToSuggestFix: (songId: String, tabId: String) -> Unit,
    onNavigateToEditOwnTab: (songId: String, tabId: String) -> Unit,
    onNavigateToDraft: (DraftSummary) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSignIn: () -> Unit,
) {
    composable<TabRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = TabLink.INVITE_LINK_PATTERN }),
    ) { backStackEntry ->
        val route = backStackEntry.toRoute<TabRoute>()
        // without accounts nobody can join a private tab, so an invite link opens like any other link
        val accountsAvailable = LocalContext.current.appContainer.edition.accountsAvailable
        TabDestination(
            tabId = TabLink.normalizeTabId(route.tabId),
            entryId = null,
            invite = SharingRules.inviteToJoin(route.invite, accountsAvailable),
            source = UsageMetrics.TabSource.fromValue(route.source),
            lifecycleOwner = backStackEntry,
            onNavigateBack = onNavigateBack,
            onNavigateToArtistIdSongList = onNavigateToArtistIdSongList,
            onNavigateToTabVersionById = onNavigateToTabVersionById,
            onNavigateToPlaylistEntry = onNavigateToPlaylistEntry,
            onOpenAsPlaylistEntry = onOpenAsPlaylistEntry,
            onNavigateToNewVersion = onNavigateToNewVersion,
            onNavigateToSuggestFix = onNavigateToSuggestFix,
            onNavigateToEditOwnTab = onNavigateToEditOwnTab,
            onNavigateToDraft = onNavigateToDraft,
            onNavigateToAccount = onNavigateToAccount,
            onNavigateToSignIn = onNavigateToSignIn,
        )
    }

    composable<PlaylistEntryRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<PlaylistEntryRoute>()
        TabDestination(
            tabId = null,
            entryId = route.entryId,
            source = UsageMetrics.TabSource.fromValue(route.source),
            place = route.place,
            lifecycleOwner = backStackEntry,
            onNavigateBack = onNavigateBack,
            onNavigateToArtistIdSongList = onNavigateToArtistIdSongList,
            onNavigateToTabVersionById = onNavigateToTabVersionById,
            onNavigateToPlaylistEntry = onNavigateToPlaylistEntry,
            onOpenAsPlaylistEntry = onOpenAsPlaylistEntry,
            onNavigateToNewVersion = onNavigateToNewVersion,
            onNavigateToSuggestFix = onNavigateToSuggestFix,
            onNavigateToEditOwnTab = onNavigateToEditOwnTab,
            onNavigateToDraft = onNavigateToDraft,
            onNavigateToAccount = onNavigateToAccount,
            onNavigateToSignIn = onNavigateToSignIn,
        )
    }
}

/**
 * The tab screen as the pane beside a list of songs on a wide window ([TabListDetail]); moving through a playlist
 * or picking another version changes the tab in the pane, so the list stays.
 */
fun tabPane(
    onNavigateToArtistIdSongList: (artistId: String, artistName: String) -> Unit,
    onNavigateToNewVersion: (songId: String, tabId: String) -> Unit,
    onNavigateToSuggestFix: (songId: String, tabId: String) -> Unit,
    onNavigateToEditOwnTab: (songId: String, tabId: String) -> Unit,
    onNavigateToDraft: (DraftSummary) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSignIn: () -> Unit,
) = TabPane { target, controls ->
    TabDestination(
        tabId = (target as? TabTarget.Tab)?.tabId,
        entryId = (target as? TabTarget.PlaylistEntry)?.entryId,
        source = when (target) {
            is TabTarget.Tab -> target.source
            is TabTarget.PlaylistEntry -> target.source
        },
        place = (target as? TabTarget.PlaylistEntry)?.place ?: TabPlace(),
        lifecycleOwner = LocalLifecycleOwner.current,
        onNavigateBack = controls.onClose,
        onNavigateToArtistIdSongList = onNavigateToArtistIdSongList,
        onNavigateToTabVersionById = { id, source -> controls.onOpen(TabTarget.Tab(id, source)) },
        onNavigateToPlaylistEntry = {
            controls.onOpen(TabTarget.PlaylistEntry(it, UsageMetrics.TabSource.PLAYLIST_NAVIGATION))
        },
        onOpenAsPlaylistEntry = { entryId, place ->
            controls.onOpen(TabTarget.PlaylistEntry(entryId, UsageMetrics.TabSource.ADDED_TO_PLAYLIST, place))
        },
        onNavigateToNewVersion = onNavigateToNewVersion,
        onNavigateToSuggestFix = onNavigateToSuggestFix,
        onNavigateToEditOwnTab = onNavigateToEditOwnTab,
        onNavigateToDraft = onNavigateToDraft,
        onNavigateToAccount = onNavigateToAccount,
        onNavigateToSignIn = onNavigateToSignIn,
        navigationIcon = controls.onToggleList?.let { onToggleList ->
            { ToggleListButton(listShown = controls.listShown, onClick = onToggleList) }
        },
    )
}

/** Hides the list beside the tab, or shows it again */
@Composable
private fun ToggleListButton(listShown: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = if (listShown) Icons.Default.Fullscreen else Icons.Default.FullscreenExit,
            contentDescription = stringResource(
                if (listShown) R.string.list_detail_hide_list else R.string.list_detail_show_list
            ),
        )
    }
}

/** Connects a [TabViewModel] to the [TabScreen] for a tab opened by its ID ([tabId]) or from a playlist entry ([entryId]) */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabDestination(
    tabId: String?,
    entryId: Int?,
    invite: String? = null,
    source: UsageMetrics.TabSource? = null,
    place: TabPlace = TabPlace(),
    lifecycleOwner: LifecycleOwner,
    onNavigateBack: () -> Unit,
    onNavigateToArtistIdSongList: (artistId: String, artistName: String) -> Unit,
    onNavigateToTabVersionById: (id: String, source: UsageMetrics.TabSource) -> Unit,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
    onOpenAsPlaylistEntry: (entryId: Int, place: TabPlace) -> Unit,
    onNavigateToNewVersion: (songId: String, tabId: String) -> Unit,
    onNavigateToSuggestFix: (songId: String, tabId: String) -> Unit,
    onNavigateToEditOwnTab: (songId: String, tabId: String) -> Unit,
    onNavigateToDraft: (DraftSummary) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSignIn: () -> Unit,
    navigationIcon: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val app = context.appContainer
    val hasMicrophone = context.hasMicrophone()
    val isTv = LocalIsTv.current

    val defaultFontSizeInSp = defaultTabFontSizeSp()
    val viewModel = viewModel {
        TabViewModel(
            tabId = tabId,
            entryId = entryId,
            defaultFontSize = defaultFontSizeInSp,
            tabs = app.tabs,
            playlists = app.playlists,
            songTags = app.tags,
            account = app.account,
            settings = app.settings,
            reviews = app.reviews,
            playHistory = app.playHistory,
            audioInput = if (hasMicrophone) app.newAudioInput() else null,
            feedback = app.feedback,
            documents = app.documents,
            pdfWriter = app.tabPdfWriter,
            openedWithInvite = invite != null,
            openedFrom = source,
            cast = app.cast,
            savedState = savedStateHandleIfKept(),
            // Play's review sheet is for phones and tablets
            canAskForReview = app.storeReview.available && !isTv,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    // cleared only once the sheet is done, since clearing it first would cancel this effect while the sheet opens
    LaunchedEffect(state.askForReview) {
        if (state.askForReview) {
            context.findActivity()?.let { app.storeReview.request(ActivityUiHost(it)) }
            viewModel.onReviewAsked()
        }
    }
    // a TV is slow to lay out a screen of the tab, which made paging from the phone stutter, so it keeps the next one
    // ready while it's idle
    val tabScrollState = if (LocalIsTv.current) rememberLazyListState(cacheWindow = TV_CACHE_WINDOW) else rememberLazyListState()
    val placeKeeper = rememberTabPlaceKeeper(tabScrollState, place)
    // a tab just added to a playlist goes on as that playlist's entry, with its next and previous songs; a TV's tab
    // stays as it is, since the phone that opened it follows it by its ID
    LaunchedEffect(state.openPlaylistEntry) {
        val added = state.openPlaylistEntry ?: return@LaunchedEffect
        viewModel.onPlaylistEntryOpened()
        if (!isTv && lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED) {
            onOpenAsPlaylistEntry(added, placeKeeper.place.copy(autoscrolling = !state.autoscroll.paused))
        }
    }
    // on a TV, a phone can control it (Cast)
    val tvRemote = if (LocalIsTv.current) rememberTvRemote(app.castReceiver, tabId, viewModel, state) else null

    // a tab link that opened the app is fully shown once its content loads
    val tabShown = state.loadingState is LoadingState.Success
    LaunchedEffect(tabShown) {
        if (tabShown) EditionServices.reportFullyDisplayed()
    }

    // stop autoscrolling when the user leaves the app or this screen
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onScreenHidden() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onScreenShown() }

    ChordFollowMicrophone(
        wantsMicrophone = state.wantsMicrophone,
        onMicrophonePermissionResult = viewModel::onMicrophonePermissionResult,
        // only called once the permission is granted
        startListening = { @SuppressLint("MissingPermission") viewModel.startListening() },
        stopListening = viewModel::stopListening,
    )

    fun navigateToEntry(id: Int?) {
        // Ignore taps from a screen that's already navigating away (e.g. a quick double tap on next),
        // which would otherwise pop the just-added entry
        if (id != null && lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED) {
            onNavigateToPlaylistEntry(id)
        }
    }

    // the share dialog of a private tab
    var showShareDialog by rememberSaveable { mutableStateOf(false) }
    // the sheet to join a private tab opened from an invite link, which the user can close and reopen
    var showJoinSheet by rememberSaveable { mutableStateOf(invite != null) }

    val remote = state.cast.remote
    // pulled up when casting starts, and when the tab is opened from the cast bar, which is how the remote is reached;
    // the next song in a playlist keeps it as it was, so moving through a set doesn't fold it away each time
    var remoteExpanded by rememberSaveable {
        mutableStateOf(
            source == UsageMetrics.TabSource.CAST_BAR ||
                (source in KEEPS_REMOTE_EXPANDED && app.cast.remoteExpanded)
        )
    }
    // while Smart Scroll follows chords on the phone, the TV follows the phone, so the remote's paging moves the phone
    val remotePages = remember { MutableSharedFlow<Boolean>(extraBufferCapacity = 1) }
    val phoneLeads by rememberUpdatedState(state.wantsMicrophone && remote?.scrollsWith(state.tab?.tabId) == true)
    val castConnecting = remote?.connecting == true
    LaunchedEffect(castConnecting) { if (castConnecting) remoteExpanded = true }
    LaunchedEffect(remoteExpanded, remote != null) { if (remote != null) app.cast.remoteExpanded = remoteExpanded }
    val playlist by rememberUpdatedState(state.playlist)
    val navigation = remember(
        lifecycleOwner, onNavigateBack, onNavigateToTabVersionById, onNavigateToArtistIdSongList, onNavigateToPlaylistEntry,
        onNavigateToSignIn, onNavigateToAccount, onNavigateToNewVersion, onNavigateToSuggestFix, onNavigateToEditOwnTab,
        onNavigateToDraft,
    ) {
        TabNavigation(
            onBack = onNavigateBack,
            toVersion = { onNavigateToTabVersionById(it, UsageMetrics.TabSource.VERSION) },
            toArtist = onNavigateToArtistIdSongList,
            toNextSong = { navigateToEntry(playlist?.nextEntryId) },
            toPreviousSong = { navigateToEntry(playlist?.previousEntryId) },
            toSignIn = onNavigateToSignIn,
            toAccount = onNavigateToAccount,
            toNewVersion = onNavigateToNewVersion,
            toSuggestFix = onNavigateToSuggestFix,
            toEditOwn = onNavigateToEditOwnTab,
            toDraft = onNavigateToDraft,
        )
    }
    val actions = remember(viewModel, invite) {
        viewModel.tabActions(
            onSharePrivateTab = { showShareDialog = true },
            onJoin = if (invite != null) { { showJoinSheet = true } } else null,
        )
    }
    CompositionLocalProvider(LocalTabTakesBarRoom provides (state.immersiveMode == ImmersiveMode.Always)) {
        // opaque, as it slides away over the screen Back returns to
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            CompositionLocalProvider(LocalUriHandler provides rememberTabUriHandler(onNavigateToTabVersionById)) {
                TabScreen(
                    state = state,
                    navigation = navigation,
                    actions = actions,
                    chordActions = remember(viewModel, onNavigateToAccount) { viewModel.chordActions(onNavigateToAccount) },
                    autoscrollActions = remember(viewModel) { viewModel.autoscrollActions() },
                    ownTabActions = remember(viewModel) { viewModel.ownTabActions() },
                    scrollState = tabScrollState,
                    placeKeeper = placeKeeper,
                    navigationIcon = navigationIcon,
                    tvRemote = tvRemote,
                    startAtContent = tvRemote != null && source == UsageMetrics.TabSource.REMOTE,
                    castSync = remote?.let {
                        CastScrollSync(tv = it.tv, together = it.scrollsWith(state.tab?.tabId), onScrolledTo = viewModel::onCastScrolledTo, pages = remotePages)
                    },
                    bottomClearance = if (remote != null) REMOTE_BAR_HEIGHT else 0.dp,
                )
            }
            if (remote != null) {
                TabRemoteSheet(
                    state = state,
                    remote = remote,
                    actions = remember(viewModel) {
                        viewModel.remoteActions(onPage = { forward -> if (phoneLeads) remotePages.tryEmit(forward) else viewModel.onCastScrollPage(forward) })
                    },
                    expanded = remoteExpanded,
                    onExpandedChange = { remoteExpanded = it },
                    onPlaylistEntry = ::navigateToEntry,
                    onSharePrivateTab = { showShareDialog = true },
                    menu = remember(viewModel) { viewModel.remoteMenuActions() },
                )
            }
        }
    }
    if (invite != null && tabId != null) {
        JoinWithInvite(
            target = SharingRules.Target.Tab,
            id = tabId,
            secret = invite,
            onJoined = viewModel::onAccessChanged,
            onNavigateToSignIn = onNavigateToSignIn,
            visible = showJoinSheet,
            onDismiss = { showJoinSheet = false },
        )
    }

    val sharedTab = state.tab
    if (showShareDialog && sharedTab != null) {
        TabShareDialogHost(
            tabId = sharedTab.tabId,
            title = sharedTab.songName,
            onDismiss = { showShareDialog = false },
            onLeft = viewModel::onAccessChanged,
            onNavigateToAccount = onNavigateToAccount,
        )
    }
}

/** The system's text size for a tab the user hasn't set one for, in sp, made bigger on a tablet */
@Composable
private fun defaultTabFontSizeSp(): Float {
    val fontSize = MaterialTheme.typography.bodyLarge.fontSize
    val systemFontSizeInSp = if (fontSize.isSp) {
        fontSize.value
    } else if (fontSize.isEm) {
        fontSize.value / LocalDensity.current.density
    } else {
        FALLBACK_FONT_SIZE_SP
    }
    return TabPageLayout.defaultFontSize(
        systemDefaultSp = systemFontSizeInSp,
        smallestScreenWidthDp = LocalConfiguration.current.smallestScreenWidthDp.toFloat(),
    )
}

/** Opens the links in a tab: one to another tab with [onOpenTab], which replaces this one so Back doesn't come back to it, and the rest as usual */
@Composable
private fun rememberTabUriHandler(onOpenTab: (id: String, source: UsageMetrics.TabSource) -> Unit): UriHandler {
    val uriHandler = LocalUriHandler.current
    val openTab by rememberUpdatedState(onOpenTab)
    return remember(uriHandler) {
        val links = SafeUriHandler(uriHandler)
        object : UriHandler {
            override fun openUri(uri: String) {
                val tabId = TabLink.tabIdFromLink(uri)
                if (tabId != null) openTab(TabLink.normalizeTabId(tabId), UsageMetrics.TabSource.LINK) else links.openUri(uri)
            }
        }
    }
}

/** What the tab screen does with the tab, by this ViewModel */
private fun TabViewModel.tabActions(onSharePrivateTab: () -> Unit, onJoin: (() -> Unit)?) = TabActions(
    onReload = ::onReload,
    onVersionsOpened = ::onVersionsOpened,
    onFavorite = ::onFavoriteButtonClick,
    onPlaylistsChanged = ::onPlaylistsChanged,
    onTagsChanged = ::onTagsChanged,
    onCreatePlaylist = ::onCreatePlaylist,
    onExport = ::onExport,
    onZoom = ::onZoom,
    onZoomFinished = ::onZoomFinished,
    onZoomReset = ::onZoomReset,
    onFontStyleChange = ::onFontStyleChange,
    onFitSongOnPageChange = ::onFitSongOnPageChange,
    onFitTextSize = ::onFitTextSize,
    onSongColumnsChange = ::onSongColumnsChange,
    onCompactSpacingChange = ::onCompactSpacingChange,
    onViewModeChange = ::onViewModeChange,
    onRate = ::onRate,
    onSaveNote = ::onSaveNote,
    onRetryNote = ::onRetryNote,
    onSharePrivateTab = onSharePrivateTab,
    onJoin = onJoin,
    onSendFeedback = ::sendFeedback,
    onUserMessageShown = ::onUserMessageShown,
    onUserMessageAction = ::onUserMessageAction,
    onPageTurnerNeedsPro = ::onPageTurnerNeedsPro,
)

/** What the tab screen does with the tab's chords, by this ViewModel; [onNavigateToAccount] is for getting Pro */
private fun TabViewModel.chordActions(onNavigateToAccount: () -> Unit) = TabChordActions(
    onTransposeUp = ::onTransposeUpClick,
    onTransposeDown = ::onTransposeDownClick,
    onTransposeReset = ::onTransposeResetClick,
    onKeyChosen = ::onKeyChosen,
    onChordClick = ::onChordClick,
    onDetailsDismiss = ::onChordDetailsDismiss,
    onDetailsOriginalChange = ::onChordDetailsOriginalChange,
    onInstrumentSelected = ::onInstrumentSelected,
    onTuningSelected = ::onTuningSelected,
    onUseFlatsToggled = ::onUseFlatsToggled,
    onNotationChange = ::onChordNotationChange,
    onPinnedToggled = ::onChordsPinnedToggled,
    onPinnedColumnsChange = ::onPinnedChordColumnsChange,
    onPinnedRowsChange = ::onPinnedChordRowsChange,
    simplify = SimplifyChordsActions(
        onOpened = ::onSimplifyOpened,
        onLevelChange = ::onSimplifyLevelChange,
        onCustomizeToggled = ::onSimplifyCustomizeToggled,
        onQualityToggled = ::onSimplifyQualityToggled,
        onKeepBassToggled = ::onSimplifyKeepBassToggled,
        onKeepRepeatsToggled = ::onSimplifyKeepRepeatsToggled,
        onNavigateToAccount = onNavigateToAccount,
    ),
)

/** What the tab screen does with autoscroll, by this ViewModel */
private fun TabViewModel.autoscrollActions() = TabAutoscrollActions(
    onButtonClick = ::onAutoscrollButtonClick,
    onSpeedChange = ::onAutoscrollSliderValueChange,
    onSpeedChangeFinished = ::onAutoscrollSliderValueChangeFinished,
    onVolumeKeyStep = ::onVolumeKeyStep,
    onVolumeKeyReleased = ::onVolumeKeyReleased,
    onKeyboardSpeedStep = ::onKeyboardSpeedStep,
    onModeChange = ::onAutoscrollModeChange,
    onContinue = ::onContinueAutoscroll,
    onFollowPositionSet = ::onFollowPositionSet,
    onFollowPositionTapped = ::onFollowPositionTapped,
    onFollowVisibleRangeChanged = ::onFollowVisibleRangeChanged,
    calibration = ChordCalibrationActions(onNext = ::onCalibrationNext, onDone = ::onCalibrationDone, onCancel = ::onCalibrationCancel),
)

/** What the user can do with their own tab or fix, by this ViewModel */
private fun TabViewModel.ownTabActions() = OwnTabActions(
    onSubmitForReview = ::onSubmitForReview,
    onCancelReview = ::onCancelReview,
    onPublish = ::onPublish,
    onDelete = ::onDeleteTab,
    onReviewCardShown = ::onReviewCardShown,
    onDismissReviewCard = ::onDismissReviewCard,
    onDiscardDeclinedFix = ::onDiscardDeclinedFix,
)

/** What the cast remote does, by this ViewModel; [onPage] moves a screen forward or back */
private fun TabViewModel.remoteActions(onPage: (forward: Boolean) -> Unit) = TabRemoteActions(
    onStop = ::onCastStop,
    onPlayPause = ::onCastAutoscroll,
    onPage = onPage,
    onTranspose = ::onCastTranspose,
    onSimplify = ::onCastSimplify,
    onSimplifyLevel = ::onCastSimplifyLevel,
    onZoom = ::onCastZoom,
    onSpeed = ::onCastAutoscrollSpeed,
    onRetry = ::onCastRetry,
    onUseFlats = { onUseFlatsToggled(it, UseFlatsToggleLocation.Remote) },
    onModeChange = ::onCastAutoscrollModeChange,
)

/** What the cast remote's menu does, by this ViewModel */
private fun TabViewModel.remoteMenuActions() = TabRemoteMenuActions(
    onFavorite = ::onFavoriteButtonClick,
    onPlaylistsChanged = ::onPlaylistsChanged,
    onCreatePlaylist = ::onCreatePlaylist,
    onSendFeedback = ::sendFeedback,
)

/** Where things go on the tab screen at its size, which decides how the pinned chords and a tapped chord are shown */
internal class TabScreenLayout(state: TabUiState, widthDp: Float, heightDp: Float, val smallestScreenWidthDp: Float, isTv: Boolean) {
    /** Whether this is a tablet */
    val largeScreen = smallestScreenWidthDp >= TabPageLayout.LARGE_SCREEN_MIN_WIDTH_DP

    /** Portrait and landscape each remember whether the chords are pinned */
    val landscape = TabPageLayout.isLandscape(widthDp, heightDp)

    /** Whether the tab's chords are pinned here; none are while the tab has or shows no chords */
    val chordsPinned = state.chords.isPinned(landscape) && state.showsChords

    /** The least room left at each side of the tab */
    val minSideMargin = if (largeScreen) 16.dp else 4.dp

    /** The width left for the tab beside the narrowest rail of pinned chords, or without one if none are pinned, in dp */
    private val widthBesideChords = widthDp - 2 * minSideMargin.value - if (chordsPinned) narrowestChordRail(state.chords.instrument).value else 0f

    /** Whether there may be room for the columns the user picked, which are only counted once the tab is laid out */
    val roomForColumns = !isTv && SongColumnsLayout.mostColumns(widthBesideChords) > 1

    /**
     * Whether the pinned chords go down the side, as in landscape, rather than taking height from the tab. In portrait they do for
     * columns, which can't have them in the list.
     */
    val chordsInRail = chordsPinned &&
        (TabPageLayout.chordsInRail(widthDp, heightDp) || (roomForColumns && state.songColumns != SongColumns.One))

    /** Whether the pinned chords are in the list, below the header, sticking to the top */
    val chordsInHeader = chordsPinned && !chordsInRail

    /**
     * Whether a tapped chord opens in a panel at the end, in place of the pinned chords, and the tab makes room for it:
     * on a phone in landscape a sheet would cover the tab
     */
    val chordDetailsDocked = landscape && !largeScreen

    /** Whether that panel is open */
    val chordPanelOpen = chordDetailsDocked && state.chordDetails != null

    /** Whether something is beside the tab, at the end: the pinned chords or a chord's details */
    val panelAtEnd get() = chordPanelOpen || chordsInRail

    /** The list item of the pinned chords, which come after the header, or null if they aren't in the list */
    val stickyHeaderItemIndex = if (chordsInHeader) 1 else null

    /** The list item the tab's content starts at */
    val firstBlockItemIndex = if (chordsInHeader) 2 else 1
}

/** The tab screen, drawn from [state]: the header, the tab's content, chords, autoscroll and the dialogs. */
@Composable
fun TabScreen(
    state: TabUiState,
    navigation: TabNavigation = TabNavigation(),
    actions: TabActions = TabActions(),
    chordActions: TabChordActions = TabChordActions(),
    autoscrollActions: TabAutoscrollActions = TabAutoscrollActions(),
    ownTabActions: OwnTabActions = OwnTabActions(),
    /** How far the tab is scrolled, which the caller keeps when the screen is left for a while (casting) */
    scrollState: LazyListState = rememberLazyListState(),
    /** Where in the tab to start, and where the user is after that */
    placeKeeper: TabPlaceKeeper = rememberTabPlaceKeeper(scrollState),
    /** Replaces the Back button, e.g. with the button that hides the list beside the tab */
    navigationIcon: (@Composable () -> Unit)? = null,
    /** Set on a TV that a phone can control (Cast): the commands to scroll the tab, and where to report how far it is */
    tvRemote: TvRemote? = null,
    /** Whether to start scrolled past the header, at the music: on a TV, for a tab a phone opened */
    startAtContent: Boolean = false,
    /** Set while this phone casts to a TV: the tab then scrolls along with the TV's, which autoscrolls in its place */
    castSync: CastScrollSync? = null,
    /** Room to leave below the end of the tab and the snackbar, for what's laid over the bottom of the screen (the remote's bar) */
    bottomClearance: Dp = 0.dp,
) {
    // the user deleted their private tab from here, so there's nothing left to show
    LaunchedEffect(state.isTabDeleted) {
        if (state.isTabDeleted) navigation.onBack()
    }
    val sheets = rememberTabSheets()
    val title = rememberTabTitle(state.tab, navigation.toArtist)
    val followedChordPosition = remember { FollowedChordPosition() }

    // on a TV focus is either on the tab, which the remote then scrolls, or on one of the buttons around it
    val isTv = LocalIsTv.current
    val focus = remember { TabFocus() }
    val tvFocus = if (isTv) {
        Modifier
            .onFocusChanged { focus.onControl = it.hasFocus && !it.isFocused }
            .focusRequester(focus.reading)
            .noFocusRing()
            .focusTarget()
    } else Modifier
    if (isTv) LaunchedEffect(Unit) { focus.reading.requestFocus() }
    val noPhone = remember { MutableStateFlow(false) }
    val phoneCasting by (tvRemote?.phoneConnected ?: noPhone).collectAsState()
    // a TV has the rating in its settings panel, and leaves it to the remote while a phone casts to it
    val showRating = state.showRating && !isTv
    // without accounts problems are reported by email (the state says which)
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val onReportProblem = {
        if (!state.reportsProblemsByEmail) {
            sheets.feedback = true
        } else {
            uriHandler.tryOpenUri(supportEmailUri(context, subject = "Problem with a tab", about = state.tab?.let { "Tab: ${TabLink.link(it.tabId)}" }))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().then(tvFocus)) {
        val layout = TabScreenLayout(state, maxWidth.value, maxHeight.value, LocalConfiguration.current.smallestScreenWidthDp.toFloat(), isTv)
        // however wide or tall the user makes the pinned chords, the tab keeps half the screen
        val maxChordRailWidth = if (layout.landscape) maxWidth / 2 else maxWidth - layout.minSideMargin * 2 - SongColumnsLayout.narrowestFor(2).dp
        val maxPinnedChordsHeight = maxHeight / 2
        val chordSheet: @Composable (docked: Boolean) -> Unit = { docked ->
            TabChordSheet(
                state = state,
                onDismiss = chordActions.onDetailsDismiss,
                onOriginalChange = chordActions.onDetailsOriginalChange,
                onInstrumentSelected = chordActions.onInstrumentSelected,
                onTuningSelected = chordActions.onTuningSelected,
                onNavigateToAccount = navigation.toAccount,
                onUseFlatsToggled = { chordActions.onUseFlatsToggled(it, UseFlatsToggleLocation.ChordSheet) },
                onNotationChange = chordActions.onNotationChange,
                // opens on top of the chord sheet, so closing it comes back to the chord
                onSimplifyClick = { sheets.openSimplify(chordActions.simplify) },
                docked = docked,
            )
        }
        RestoreTabPlace(placeKeeper, contentShown = state.content.isNotEmpty(), chordsInList = layout.chordsInHeader, autoscrollActions.onContinue)
        if (startAtContent) StartAtContent(scrollState, contentShown = state.content.isNotEmpty(), layout)
        val pinnedChordsStuckFraction by rememberPinnedChordsStuckFraction(scrollState, layout.stickyHeaderItemIndex)

        KeepScreenOn()
        HideSystemBars(hidden = state.hidesSystemBars)

        val lineHeightPx = with(LocalDensity.current) { state.fontSizeSp.sp.toPx() } * LINE_HEIGHT_FACTOR
        // distances to scroll while following chords, which then carries on from there rather than scrolling back
        val followScrolls = remember { MutableSharedFlow<Float>(extraBufferCapacity = 4) }
        if (tvRemote != null) TvRemoteEffects(tvRemote, scrollState, lineHeightPx, layout.firstBlockItemIndex)
        if (castSync != null) {
            CastScrollSyncEffects(castSync, scrollState, layout.firstBlockItemIndex, layout.stickyHeaderItemIndex, phoneLeads = state.wantsMicrophone)
        }
        val autoscrollControls = rememberAutoscrollControlsReveal(running = !state.autoscroll.paused)
        TabKeys(
            state = state,
            focus = focus,
            scrollState = scrollState,
            lineHeightPx = lineHeightPx,
            followScrolls = followScrolls,
            showRating = showRating,
            navigation = navigation,
            actions = actions,
            chordActions = chordActions,
            onToggleAutoscroll = autoscrollActions.onButtonClick,
            onVolumeKeyStep = { faster ->
                autoscrollControls.reveal()
                autoscrollActions.onVolumeKeyStep(faster)
            },
            onVolumeKeyReleased = autoscrollActions.onVolumeKeyReleased,
            onAutoscrollSpeedStep = { faster ->
                autoscrollControls.reveal()
                autoscrollActions.onKeyboardSpeedStep(faster)
            },
        )

        val sideMargins = tabSideMargins(layout)
        val blockTextMeasurer = rememberTabTextMeasurer()
        val columns = rememberTabColumns(state, scrollState, room = layout.roomForColumns)
        // the room for the tab, between its side margins
        var pageSize by remember { mutableStateOf(IntSize.Zero) }
        val density = LocalDensity.current
        val pageTop = TabInsets.statusBars.getTop(density)
        val pageBottom = TabInsets.navigationBars.getBottom(density) + with(density) { bottomClearance.roundToPx() }
        // a TV's settings have no switch for it, so there one restored from a phone's backup couldn't be turned off
        val awaitingFit = !isTv && fitSongOnPage(
            state = state,
            scrollState = scrollState,
            columns = if (columns == null) SongColumns.One else state.songColumns,
            page = { pageSize },
            top = {
                // the pinned chords stick below the status bar, and grow by its height as they get there
                val pinned = layout.stickyHeaderItemIndex?.let { index -> scrollState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } }
                if (pinned == null) pageTop else pinned.size + ((1 - pinnedChordsStuckFraction) * pageTop).roundToInt()
            },
            bottom = pageBottom,
            firstBlockItemIndex = layout.firstBlockItemIndex,
            onFitTextSize = actions.onFitTextSize,
        )
        // making room for the panel would put the song back in one column, with the chord that was tapped off the screen
        val chordPanelOverColumns = layout.chordPanelOpen && (columns?.layout?.count ?: 1) > 1
        val pinching = remember { mutableStateOf(false) }
        val noteAboveKeyboard = rememberNoteAboveKeyboard(sheets.noteDraft)
        val writingNote = sheets.noteDraft != null && state.canEditNote && state.noteState == NoteState.Loaded
        // autoscroll would take the box away from under the user's typing
        LaunchedEffect(writingNote) { if (writingNote && !state.autoscroll.paused) autoscrollActions.onButtonClick() }
        if (columns != null && !pinching.value) SideEffect { columns.settledFontSizeSp = state.fontSizeSp }
        val listInColumns = if (columns == null) Modifier else {
            Modifier.tabColumns(
                columns = columns,
                chosen = state.songColumns,
                longestFixedLine = remember(state.content) { longestFixedLine(state.content) },
                fontSizeSp = state.fontSizeSp,
                compactSpacing = state.compactSpacing,
                top = pageTop,
                bottom = pageBottom,
            )
        }
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                LazyColumn(
                    state = scrollState,
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(0, -noteAboveKeyboard.shift) }
                        .onPlaced { noteAboveKeyboard.list = it }
                        .revealsAutoscrollControls(autoscrollControls)
                        .onGloballyPositioned { followedChordPosition.listTop = it.positionInWindow().y }
                        .pinchToZoom(
                            onZoom = { factor ->
                                pinching.value = true
                                actions.onZoom(factor)
                            },
                            onZoomFinished = {
                                pinching.value = false
                                actions.onZoomFinished()
                            },
                        )
                        .windowInsetsPadding(sideMargins)
                        .onSizeChanged { pageSize = it }
                        .then(listInColumns)
                ) {
                    // keys, so pinning or unpinning the chords mid-tab keeps the same lines on screen
                    item(key = "header") {
                        InColumns(columns, index = 0) {
                            TabHeader(
                                state = state,
                                title = title,
                                chordsPinned = layout.chordsPinned,
                                landscape = layout.landscape,
                                sheets = sheets,
                                navigation = navigation,
                                actions = actions,
                                chordActions = chordActions,
                                ownTabActions = ownTabActions,
                                onReportProblem = onReportProblem,
                                navigationIcon = navigationIcon,
                                onNoteEditorMoved = { noteAboveKeyboard.editor = it },
                            )
                        }
                    }

                    if (layout.chordsInHeader) {
                        stickyHeader(key = "pinned chords") {
                            PinnedChords(
                                chords = state.chords.pinnedVariations,
                                pianoChords = state.chords.pinnedPianoChords,
                                instrument = state.chords.instrument,
                                stuckFraction = pinnedChordsStuckFraction,
                                notation = state.chords.chordNotation,
                                chosenRows = state.chords.pinnedRows,
                                maxHeight = maxPinnedChordsHeight,
                                onRowsChange = chordActions.onPinnedRowsChange,
                                onUnpin = { chordActions.onPinnedToggled(false, layout.landscape) },
                                onChordClick = { chordActions.onChordClick(it, null) }
                            )
                        }
                    }

                    if (state.loadingState is LoadingState.Success) {
                        itemsIndexed(items = state.content, key = { blockIndex, _ -> blockIndex }) { blockIndex, block ->
                            InColumns(columns, index = layout.firstBlockItemIndex + blockIndex) { toListY ->
                                // hidden rather than seen jumping to another size as the tab opens
                                Box(Modifier.graphicsLayer { alpha = if (awaitingFit) 0f else 1f }) {
                                    TabBlock(blockIndex, block, state, followedChordPosition, toListY, blockTextMeasurer, focus, chordActions, autoscrollActions)
                                }
                            }
                        }
                        item {
                            InColumns(columns, index = layout.firstBlockItemIndex + state.content.size) {
                                TabEnd(state, showRating, navigation, actions.onRate, focus.endControls, bottomClearance)
                            }
                        }
                    } else {
                        item { TabNotLoaded(state.loadingState, onReload = actions.onReload, onJoin = actions.onJoin) }
                    }
                }

                if (columns != null) {
                    val background = MaterialTheme.colorScheme.background
                    val divider = MaterialTheme.colorScheme.outlineVariant
                    Box(Modifier.fillMaxSize().windowInsetsPadding(sideMargins).columnEdges(columns, background, divider))
                }

                // the tab scrolls up under the status bar, which would leave its text and the toolbar's buttons behind the clock;
                // with the clock gone the text shows there too, without moving
                val underStatusBar by animateFloatAsState(if (state.hidesSystemBars) 0f else 1f, label = "status bar background")
                Box(
                    Modifier
                        .graphicsLayer { alpha = underStatusBar }
                        .fillMaxWidth()
                        // as wide as the pinned chords, whose color it takes once they're stuck
                        .windowInsetsPadding(sideMargins)
                        .windowInsetsTopHeight(TabInsets.statusBars)
                        .background(pinnedChordsColor(pinnedChordsStuckFraction))
                )

                // it sits on top of the keyboard, where it would cover the note's Save button
                if (state.calibration == null && castSync == null && !writingNote) {
                    // while casting, the remote's play button runs the TV's autoscroll, which this tab follows
                    AutoscrollFloatingActionButton(
                        sliderValue = state.autoscroll.sliderPosition,
                        onButtonClick = autoscrollActions.onButtonClick,
                        onValueChange = {
                            autoscrollControls.reveal()
                            autoscrollActions.onSpeedChange(it)
                        },
                        paused = state.autoscroll.paused,
                        onValueChangeFinished = {
                            autoscrollControls.reveal()
                            autoscrollActions.onSpeedChangeFinished()
                        },
                        mode = state.autoscroll.mode,
                        canFollowChords = state.autoscroll.canFollowChords,
                        followStatus = state.autoscroll.followStatus,
                        onModeChange = {
                            autoscrollControls.reveal()
                            autoscrollActions.onModeChange(it)
                        },
                        runningOpacity = state.autoscroll.buttonOpacity,
                        revealed = autoscrollControls.revealed,
                        atScreenEnd = !layout.panelAtEnd,
                    )
                }
            }

            if (layout.chordPanelOpen && !chordPanelOverColumns) {
                chordSheet(true)
            } else if (layout.chordsInRail) {
                // a TV has room for two columns, and the chords are readable from across the room
                val maxColumns = if (layout.landscape) TabPageLayout.maxChordRailColumns(layout.smallestScreenWidthDp) else 1
                ChordRail(
                    chords = state.chords.pinnedVariations,
                    pianoChords = state.chords.pinnedPianoChords,
                    instrument = state.chords.instrument,
                    notation = state.chords.chordNotation,
                    // below the TV's top bar, which would cover the first chord when it slides in
                    modifier = if (isTv) Modifier.padding(top = TV_TOP_BAR_HEIGHT) else Modifier,
                    maxColumns = if (isTv) maxOf(TV_CHORD_COLUMNS, maxColumns) else maxColumns,
                    chosenColumns = state.chords.pinnedColumns ?: if (isTv) TV_CHORD_COLUMNS else null,
                    maxWidth = maxChordRailWidth,
                    bottomClearance = 8.dp + bottomClearance,
                    onColumnsChange = chordActions.onPinnedColumnsChange,
                    onUnpin = { chordActions.onPinnedToggled(false, layout.landscape) },
                    onChordClick = { chordActions.onChordClick(it, null) }
                )
            }
        }

        if (chordPanelOverColumns) Box(Modifier.align(Alignment.CenterEnd)) { chordSheet(true) }

        if (isTv) {
            // on a TV the top bar's buttons are a press to the side of the tab, and the rest is in a settings panel
            TvTabTopBar(
                title = title.toString(),
                atTop = !scrollState.canScrollBackward,
                readingFocus = focus.reading,
                backFocus = focus.back,
                actionsFocus = focus.topActions,
                showPin = state.showsChords,
                chordsPinned = layout.chordsPinned,
                onChordsPinnedToggled = { chordActions.onPinnedToggled(it, layout.landscape) },
                canFavorite = !state.isCopyFromPhone,
                isFavorite = state.isFavorite,
                onFavoriteClick = actions.onFavorite,
                onSettingsClick = { sheets.tvSettings = true },
                onNavigateBack = navigation.onBack,
                navigationIcon = navigationIcon,
            )
        }
        TvTabSheetsHost(sheets, state, navigation, actions, chordActions, autoscrollActions, onReportProblem, showRating = state.showRating && !phoneCasting)
        TabSheetsHost(
            sheets = sheets,
            state = state,
            navigation = navigation,
            actions = actions,
            chordActions = chordActions,
            // picking columns moves the chords pinned in the list to the side
            mostColumns = SongColumnsLayout.mostColumns(
                with(density) { pageSize.width.toDp() }.value - if (layout.chordsInHeader) narrowestChordRail(state.chords.instrument).value else 0f
            ),
        )
        if (!layout.chordDetailsDocked) chordSheet(false)
        state.calibration?.let { ChordCalibrationPanel(it, autoscrollActions.calibration, notation = state.chords.chordNotation) }

        // the tab stays readable while it's downloaded again
        if (state.isReloading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(TabInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            )
        }

        // one-time messages to the user (e.g. PDF export result); drawn last so it's on top of the content
        UserMessageSnackbarHost(
            message = state.userMessage,
            onMessageShown = actions.onUserMessageShown,
            modifier = Modifier.padding(bottom = bottomClearance),
            onAction = { action -> if (action == UserMessage.Action.GetPro) navigation.toAccount() else actions.onUserMessageAction(action) },
        )

        FollowChordsScroll(
            scrollState = scrollState,
            following = state.wantsMicrophone,
            currentChord = state.currentChord,
            sequence = state.chordSequence,
            firstBlockItemIndex = layout.firstBlockItemIndex,
            stickyHeaderItemIndex = layout.stickyHeaderItemIndex,
            position = followedChordPosition,
            // the chord being played stays in the first column, where the next lines are always below it
            readingFraction = columns?.columnFraction ?: 1f,
            onFollowPositionSet = autoscrollActions.onFollowPositionSet,
            onLastVisibleChanged = autoscrollActions.onFollowVisibleRangeChanged,
            scrolls = remember(castSync?.pages) { merge(followScrolls, castSync?.pages?.toScrolls(scrollState) ?: emptyFlow()) },
        )

        if (!state.autoscroll.paused && state.autoscroll.mode == AutoscrollMode.Timed && castSync == null) {
            TimedAutoscroll(scrollState, state.autoscroll.shownDelayMs)
        }
    }
}

/** One block of the tab's content, whose chords open their shapes, or while following the chords being played, move to where they are */
@Composable
private fun TabBlock(
    blockIndex: Int,
    block: TabContentBlock,
    state: TabUiState,
    followedChordPosition: FollowedChordPosition,
    /** Turns a y on the screen into one down the list, which differ in columns */
    toListY: (Float) -> Float,
    textMeasurer: TextMeasurer,
    focus: TabFocus,
    chordActions: TabChordActions,
    autoscrollActions: TabAutoscrollActions,
) {
    val isTv = LocalIsTv.current
    // moving from a button onto the tab goes back to reading it, rather than to the first chord in it
    val backToReading = if (isTv) {
        Modifier
            .focusProperties {
                onEnter = {
                    cancelFocusChange()
                    focus.reading.requestFocus()
                }
            }
            .focusGroup()
    } else Modifier
    val playingChord = state.currentChord?.takeIf { it.blockIndex == blockIndex }

    /** Moves chord following to the chord at or near a tap at [charOffset] */
    fun moveTo(charOffset: Int, precision: SeekPrecision) {
        state.chordSequence.eventAt(blockIndex, charOffset)?.let { autoscrollActions.onFollowPositionTapped(it.index, precision) }
    }
    val lyricsOnly = state.viewMode == TabViewMode.LyricsOnly
    // the chords aren't there to say where they are, so they're taken to be spread evenly down the block's lyrics
    val hiddenChordPosition = if (lyricsOnly && playingChord != null) {
        val inBlock = remember(state.chordSequence, blockIndex) { state.chordSequence.events.filter { it.blockIndex == blockIndex } }
        val through = inBlock.indexOf(playingChord).coerceAtLeast(0).toFloat() / inBlock.size.coerceAtLeast(1)
        Modifier.onGloballyPositioned { followedChordPosition.chord = playingChord to toListY(it.positionInWindow().y) + it.size.height * through }
    } else Modifier
    Box(modifier = backToReading.then(hiddenChordPosition)) {
        TabContentBlockView(
            block = block,
            fontSizeSp = state.fontSizeSp,
            fontStyle = state.fontStyle,
            notation = state.chords.chordNotation,
            highlightedChordOffset = playingChord?.charOffset,
            onHighlightedChordPositioned = { y -> playingChord?.let { followedChordPosition.chord = it to toListY(y) } },
            // offsets in the lyrics alone aren't those of the chords, so a tap there goes to the block's first chord
            onTextTap = if (state.wantsMicrophone) { { charOffset -> moveTo(if (lyricsOnly) 0 else charOffset, SeekPrecision.Near) } } else null,
            onChordTap = if (state.wantsMicrophone) { { charOffset -> moveTo(charOffset, SeekPrecision.Exact) } } else null,
            textMeasurer = textMeasurer,
            // chords in the tab can't be opened with a remote, so there'd be no way to see what the mark means
            markSimplified = !isTv,
            compactSpacing = state.compactSpacing,
            onChordClick = { chordActions.onChordClick(it.chord, it.original) }
        )
    }
}

/** Scrolls past the header once the tab's content is shown ([contentShown]), if the user hasn't scrolled already */
@Composable
private fun StartAtContent(scrollState: LazyListState, contentShown: Boolean, layout: TabScreenLayout) {
    var startedAtContent by rememberSaveable { mutableStateOf(false) }
    if (startedAtContent || !contentShown) return
    LaunchedEffect(Unit) {
        // the pinned chords stick to the top, and would cover the first lines
        if (scrollState.firstVisibleItemIndex == 0 && scrollState.firstVisibleItemScrollOffset == 0) {
            scrollState.scrollToItem(layout.stickyHeaderItemIndex ?: layout.firstBlockItemIndex)
        }
        startedAtContent = true
    }
}

/**
 * How close the pinned chords, the list's item at [stickyHeaderItemIndex] (null if they aren't in it), are to sticking under the
 * status bar: 0 while they're further down than the status bar's height, 1 once they're stuck
 */
@Composable
private fun rememberPinnedChordsStuckFraction(scrollState: LazyListState, stickyHeaderItemIndex: Int?): State<Float> {
    val statusBarHeightPx = TabInsets.safeDrawing.getTop(LocalDensity.current)
    return remember(stickyHeaderItemIndex, statusBarHeightPx) {
        derivedStateOf {
            val index = stickyHeaderItemIndex ?: return@derivedStateOf 0f
            if (scrollState.firstVisibleItemIndex > index) return@derivedStateOf 1f
            val offset = scrollState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.offset
                ?: return@derivedStateOf 0f
            if (statusBarHeightPx <= 0) {
                if (offset <= 0) 1f else 0f
            } else {
                ((statusBarHeightPx - offset).toFloat() / statusBarHeightPx).coerceIn(0f, 1f)
            }
        }
    }
}

/** The margins at the sides of the tab, clear of the system bars and cutouts, except beside the chord rail, which keeps clear of them itself */
@Composable
private fun tabSideMargins(layout: TabScreenLayout): WindowInsets {
    val layoutDirection = LocalLayoutDirection.current
    // leave a little more room at the sides of a tablet's wider screen
    val minSideMargin = layout.minSideMargin
    val leftMargin = max(
        max(minSideMargin, TabInsets.safeDrawing.asPaddingValues().calculateLeftPadding(layoutDirection)),
        sideNavigationBarMargin(TabInsets.navigationBars.asPaddingValues().calculateLeftPadding(layoutDirection))
    )
    val rightMargin = max(
        max(minSideMargin, TabInsets.safeDrawing.asPaddingValues().calculateRightPadding(layoutDirection)),
        sideNavigationBarMargin(TabInsets.navigationBars.asPaddingValues().calculateRightPadding(layoutDirection))
    )
    val railOnRight = layoutDirection == LayoutDirection.Ltr
    return WindowInsets(
        left = if (layout.chordsInRail && !railOnRight) minSideMargin else leftMargin,
        right = if (layout.chordsInRail && railOnRight) minSideMargin else rightMargin,
    )
}

/** The margin beside a navigation bar on the side of the screen ([navigationBarWidth], 0 if none), so controls don't run up against it */
private fun sideNavigationBarMargin(navigationBarWidth: Dp): Dp =
    if (navigationBarWidth > 0.dp) navigationBarWidth + 16.dp else 0.dp

/** Calls [onZoom] with the factor two fingers' distance changes by, as they move, and [onZoomFinished] once one is lifted; the list still scrolls */
@Composable
private fun Modifier.pinchToZoom(onZoom: (zoomFactor: Float) -> Unit, onZoomFinished: () -> Unit): Modifier {
    val currentOnZoom by rememberUpdatedState(onZoom)
    val currentOnZoomFinished by rememberUpdatedState(onZoomFinished)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            var zooming = false
            while (true) {
                val event = awaitPointerEvent()
                val pointers = event.changes
                if (pointers.size > 1) {
                    val zoom = pointers.calculateZoom()
                    if (zoom != 1f) {
                        zooming = true
                        currentOnZoom(zoom)
                        // don't consume the pointer events so scrolling still works
                    }
                }
                if (zooming && pointers.count { it.pressed } < 2) {
                    zooming = false
                    currentOnZoomFinished()
                }
            }
        }
    }
}

/** The factor the distance between the first two pointers changed by since the last event (1 with fewer than two pointers) */
private fun List<PointerInputChange>.calculateZoom(): Float {
    if (size < 2) return 1f

    val first = this[0]
    val second = this[1]

    val prevDist = sqrt((second.previousPosition.x - first.previousPosition.x).pow(2) + (second.previousPosition.y - first.previousPosition.y).pow(2))
    val currDist = sqrt((second.position.x - first.position.x).pow(2) + (second.position.y - first.position.y).pow(2))

    return if (prevDist > 0f) currDist / prevDist else 1f
}

/** Preview of a tab with chords. */
@Composable @PhoneAndTabletPreviews
private fun TabViewPreview() {
    val content = """
        [Verse 1]
        [tab]{ch:G}Amazing {ch:G7}grace, how {ch:C}sweet the {ch:G}sound
        That saved a wretch like {ch:D}me[/tab]
        [tab]I {ch:G}once was {ch:G7}lost, but {ch:C}now am {ch:G}found
        Was {ch:Em}blind, but {ch:D}now I {ch:G}see[/tab]
    """.trimIndent()

    val tabForTest = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow", content = content)

    AppTheme {
        TabScreen(
            state = TabUiState(
                loadingState = LoadingState.Success,
                tab = tabForTest,
                content = TabContent(content).contentBlocks,
                isFavorite = true,
                myRating = 4,
                canRate = true,
                myNote = "Capo 2 when playing with Sam.",
                canEditNote = true,
                fontSizeSp = FALLBACK_FONT_SIZE_SP,
                chords = TabChordsUiState(pinnedInPortrait = true),
            ),
        )
    }
}
