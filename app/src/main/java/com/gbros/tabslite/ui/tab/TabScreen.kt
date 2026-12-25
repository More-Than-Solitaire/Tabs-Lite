package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.tab.ReviewOutcome
import androidx.compose.foundation.layout.fillMaxHeight
import kotlinx.coroutines.flow.merge
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.background
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.TabPlace
import android.annotation.SuppressLint
import android.net.Uri
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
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
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.noFocusRing
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.playlist.Playlist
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
import com.gbros.tabslite.data.tab.editor.FixLimit
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.TabFileFormat
import com.gbros.tabslite.data.tab.TabLink
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.HideSystemBars
import com.gbros.tabslite.utilities.KeepScreenOn
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.hasMicrophone
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import com.gbros.tabslite.utilities.OnKeyboardShortcut
import com.gbros.tabslite.utilities.ProvideKeyboardShortcutHelp
import com.gbros.tabslite.utilities.handleShortcut
import com.gbros.tabslite.utilities.modifiers
import androidx.compose.ui.input.key.key
import com.gbros.tabslite.utilities.SafeUriHandler
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.JoinWithInvite
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.AddToPlaylistDialog
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.utilities.openWebPage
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.sqrt

/** The font size, in sp, when the theme's body font size is neither in sp nor em */
private const val FALLBACK_FONT_SIZE_SP = 14f
/** Approximate rendered line height as a multiple of the font size, for scrolling by lines */
private const val LINE_HEIGHT_FACTOR = 1.5f

/** How much of the tab a TV keeps laid out beyond what it shows: a screen ahead, and half one behind */
@OptIn(ExperimentalFoundationApi::class)
private val TV_CACHE_WINDOW = LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f)
/** How many columns of pinned chords a TV shows until the user picks */
private const val TV_CHORD_COLUMNS = 2

/** Room to leave at the end of controls below the tab so the autoscroll button's column (56dp wide, 16dp in) never covers them */
private val AUTOSCROLL_BUTTON_CLEARANCE = 96.dp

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

/** Registers the tab screen, for both tabs opened by ID ([TabRoute]) and playlist entries ([PlaylistEntryRoute]) */
fun NavGraphBuilder.tabScreen(
    onNavigateBack: () -> Unit,
    onNavigateToArtistIdSongList: (artistId: String, artistName: String) -> Unit,
    onNavigateToTabVersionById: (id: String, source: UsageMetrics.TabSource) -> Unit,
    onNavigateToPlaylistEntry: (entryId: Int) -> Unit,
    onOpenAsPlaylistEntry: (entryId: Int, place: TabPlace) -> Unit,
    onNavigateToNewVersion: (songId: String, tabId: String, importUri: String?) -> Unit,
    onNavigateToSuggestFix: (songId: String, tabId: String, importUri: String?) -> Unit,
    onNavigateToEditOwnTab: (songId: String, tabId: String, importUri: String?) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSignIn: () -> Unit,
) {
    composable<TabRoute>(
        deepLinks = listOf(navDeepLink { uriPattern = TabLink.INVITE_LINK_PATTERN })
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
    onNavigateToNewVersion: (songId: String, tabId: String, importUri: String?) -> Unit,
    onNavigateToSuggestFix: (songId: String, tabId: String, importUri: String?) -> Unit,
    onNavigateToEditOwnTab: (songId: String, tabId: String, importUri: String?) -> Unit,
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
    onNavigateToNewVersion: (songId: String, tabId: String, importUri: String?) -> Unit,
    onNavigateToSuggestFix: (songId: String, tabId: String, importUri: String?) -> Unit,
    onNavigateToEditOwnTab: (songId: String, tabId: String, importUri: String?) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSignIn: () -> Unit,
    navigationIcon: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val app = context.appContainer
    val hasMicrophone = context.hasMicrophone()
    val isTv = LocalIsTv.current

    val defaultFontSize = MaterialTheme.typography.bodyLarge.fontSize
    val systemFontSizeInSp = if (defaultFontSize.isSp) {
        defaultFontSize.value
    } else if (defaultFontSize.isEm) {
        defaultFontSize.value / LocalDensity.current.density
    } else {
        FALLBACK_FONT_SIZE_SP
    }
    val defaultFontSizeInSp = TabPageLayout.defaultFontSize(
        systemDefaultSp = systemFontSizeInSp,
        smallestScreenWidthDp = LocalConfiguration.current.smallestScreenWidthDp.toFloat(),
    )

    val viewModel = viewModel {
        TabViewModel(
            tabId = tabId,
            entryId = entryId,
            defaultFontSize = defaultFontSizeInSp,
            tabs = app.tabs,
            playlists = app.playlists,
            account = app.account,
            settings = app.settings,
            reviews = app.reviews,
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
        sequence = state.chordSequence,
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

    val uriHandler = LocalUriHandler.current
    // a link to another tab replaces this one, as picking another version does, so Back doesn't
    // come back to it
    val openTab by rememberUpdatedState(onNavigateToTabVersionById)
    val safeUriHandler = remember(uriHandler) {
        val links = SafeUriHandler(uriHandler)
        object : UriHandler {
            override fun openUri(uri: String) {
                val tabId = TabLink.tabIdFromLink(uri)
                if (tabId != null) openTab(TabLink.normalizeTabId(tabId), UsageMetrics.TabSource.LINK) else links.openUri(uri)
            }
        }
    }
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
    val simplifyActions = remember(viewModel, onNavigateToAccount) {
        SimplifyChordsActions(
            onOpened = viewModel::onSimplifyOpened,
            onLevelChange = viewModel::onSimplifyLevelChange,
            onCustomizeToggled = viewModel::onSimplifyCustomizeToggled,
            onQualityToggled = viewModel::onSimplifyQualityToggled,
            onKeepBassToggled = viewModel::onSimplifyKeepBassToggled,
            onKeepRepeatsToggled = viewModel::onSimplifyKeepRepeatsToggled,
            onNavigateToAccount = onNavigateToAccount,
        )
    }
    Box(modifier = Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalUriHandler provides safeUriHandler) {
        TabScreen(
            state = state,
            scrollState = tabScrollState,
            placeKeeper = placeKeeper,
            onContinueAutoscroll = viewModel::onContinueAutoscroll,
            onNavigateBack = onNavigateBack,
            onNavigateToTabByTabId = { onNavigateToTabVersionById(it, UsageMetrics.TabSource.VERSION) },
            onArtistClicked = onNavigateToArtistIdSongList,
            onPlaylistNextSongClick = { navigateToEntry(state.playlist?.nextEntryId) },
            onPlaylistPreviousSongClick = { navigateToEntry(state.playlist?.previousEntryId) },
            onTransposeUpClick = viewModel::onTransposeUpClick,
            onTransposeDownClick = viewModel::onTransposeDownClick,
            onTransposeResetClick = viewModel::onTransposeResetClick,
            onTextClick = viewModel::onChordClick,
            onZoom = viewModel::onZoom,
            onZoomFinished = viewModel::onZoomFinished,
            onChordDetailsDismiss = viewModel::onChordDetailsDismiss,
            onChordDetailsOriginalChange = viewModel::onChordDetailsOriginalChange,
            onAutoscrollButtonClick = viewModel::onAutoscrollButtonClick,
            onAutoscrollSliderValueChange = viewModel::onAutoscrollSliderValueChange,
            onAutoscrollSliderValueChangeFinished = viewModel::onAutoscrollSliderValueChangeFinished,
            onVolumeKeyStep = viewModel::onVolumeKeyStep,
            onVolumeKeyReleased = viewModel::onVolumeKeyReleased,
            onReload = viewModel::onReload,
            onFavoriteButtonClick = viewModel::onFavoriteButtonClick,
            onAddPlaylistDialogPlaylistSelected = viewModel::onAddPlaylistDialogPlaylistSelected,
            onAddToPlaylist = viewModel::onAddToPlaylist,
            onCreatePlaylist = viewModel::onCreatePlaylist,
            onInstrumentSelected = viewModel::onInstrumentSelected,
            onTuningSelected = viewModel::onTuningSelected,
            onUseFlatsToggled = viewModel::onUseFlatsToggled,
            onChordsPinnedToggled = viewModel::onChordsPinnedToggled,
            onPinnedChordColumnsChange = viewModel::onPinnedChordColumnsChange,
            onPinnedChordRowsChange = viewModel::onPinnedChordRowsChange,
            onExport = viewModel::onExport,
            onUserMessageShown = viewModel::onUserMessageShown,
            onRate = viewModel::onRate,
            onSignInToRate = onNavigateToSignIn,
            onNavigateToAccount = onNavigateToAccount,
            onSaveNote = viewModel::onSaveNote,
            onRetryNote = viewModel::onRetryNote,
            onSendFeedback = viewModel::sendFeedback,
            onNewVersionClick = onNavigateToNewVersion,
            onSuggestFixClick = onNavigateToSuggestFix,
            onEditOwnClick = onNavigateToEditOwnTab,
            onSubmitForReview = viewModel::onSubmitForReview,
            onCancelReview = viewModel::onCancelReview,
            onPublish = viewModel::onPublish,
            onDeleteTab = viewModel::onDeleteTab,
            onReviewCardShown = viewModel::onReviewCardShown,
            onDismissReviewCard = viewModel::onDismissReviewCard,
            onDiscardDeclinedFix = viewModel::onDiscardDeclinedFix,
            onAutoscrollModeChange = viewModel::onAutoscrollModeChange,
            onFollowPositionSet = viewModel::onFollowPositionSet,
            onFollowPositionTapped = viewModel::onFollowPositionTapped,
            onFollowVisibleRangeChanged = viewModel::onFollowVisibleRangeChanged,
            onUserMessageAction = viewModel::onUserMessageAction,
            calibrationActions = ChordCalibrationActions(
                onNext = viewModel::onCalibrationNext,
                onDone = viewModel::onCalibrationDone,
                onCancel = viewModel::onCalibrationCancel,
            ),
            simplifyActions = simplifyActions,
            onChordNotationChange = viewModel::onChordNotationChange,
            onFontStyleChange = viewModel::onFontStyleChange,
            onSharePrivateTab = { showShareDialog = true },
            onJoinClick = if (invite != null) { { showJoinSheet = true } } else null,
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
                TabRemoteActions(
                    onStop = viewModel::onCastStop,
                    onPlayPause = viewModel::onCastAutoscroll,
                    onPage = { forward -> if (phoneLeads) remotePages.tryEmit(forward) else viewModel.onCastScrollPage(forward) },
                    onTranspose = viewModel::onCastTranspose,
                    onSimplify = viewModel::onCastSimplify,
                    onSimplifyLevel = viewModel::onCastSimplifyLevel,
                    onZoom = viewModel::onCastZoom,
                    onSpeed = viewModel::onCastAutoscrollSpeed,
                    onRetry = viewModel::onCastRetry,
                    onUseFlats = { viewModel.onUseFlatsToggled(it, UseFlatsToggleLocation.Remote) },
                    onModeChange = viewModel::onCastAutoscrollModeChange,
                )
            },
            expanded = remoteExpanded,
            onExpandedChange = { remoteExpanded = it },
            onPlaylistEntry = ::navigateToEntry,
            onSharePrivateTab = { showShareDialog = true },
            menu = remember(viewModel) {
                TabRemoteMenuActions(
                    onFavorite = viewModel::onFavoriteButtonClick,
                    onPlaylistSelected = viewModel::onAddPlaylistDialogPlaylistSelected,
                    onAddToPlaylist = viewModel::onAddToPlaylist,
                    onCreatePlaylist = viewModel::onCreatePlaylist,
                    onSendFeedback = viewModel::sendFeedback,
                )
            },
        )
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

/** The song (1) and artist (2) placeholders in R.string.tab_title_song_by_artist */
private val TITLE_PLACEHOLDER = Regex("%([12])\\\$s")

/** The tab screen, drawn from [state]: the header, the tab's content, chords, autoscroll and the dialogs. */
@Composable
fun TabScreen(
    state: TabUiState,
    onNavigateBack: () -> Unit,
    onNavigateToTabByTabId: (id: String) -> Unit,
    onArtistClicked: (artistId: String, artistName: String) -> Unit,
    onPlaylistNextSongClick: () -> Unit,
    onPlaylistPreviousSongClick: () -> Unit,
    onTransposeUpClick: () -> Unit,
    onTransposeDownClick: () -> Unit,
    onTransposeResetClick: () -> Unit,
    onTextClick: (chord: String, original: String?) -> Unit,
    onZoom: (zoomFactor: Float) -> Unit,
    onZoomFinished: () -> Unit,
    onChordDetailsDismiss: () -> Unit,
    onAutoscrollSliderValueChange: (Float) -> Unit,
    onAutoscrollButtonClick: () -> Unit,
    onAutoscrollSliderValueChangeFinished: () -> Unit,
    onReload: () -> Unit,
    onFavoriteButtonClick: () -> Unit,
    onAddPlaylistDialogPlaylistSelected: (Playlist) -> Unit,
    onAddToPlaylist: () -> Unit,
    onCreatePlaylist: (title: String, description: String) -> Unit,
    onInstrumentSelected: (instrument: Instrument) -> Unit,
    onTuningSelected: (tuning: ChordTuning) -> Unit,
    onUseFlatsToggled: (useFlats: Boolean, from: UseFlatsToggleLocation) -> Unit,
    onChordsPinnedToggled: (pinChords: Boolean, landscape: Boolean) -> Unit,
    onPinnedChordColumnsChange: (columns: Int) -> Unit = {},
    onPinnedChordRowsChange: (rows: Int) -> Unit = {},
    onExport: (format: TabFileFormat, exportFile: String) -> Unit,
    onUserMessageShown: () -> Unit,
    onRate: (stars: Int) -> Unit,
    /** Opens the account screen, to sign in to rate the tab or write a note, or to get Pro for a Pro instrument or tuning */
    onSignInToRate: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNewVersionClick: (songId: String, tabId: String, importUri: String?) -> Unit,
    onSuggestFixClick: (songId: String, tabId: String, importUri: String?) -> Unit,
    onSaveNote: (text: String) -> Unit = {},
    /** Loads the user's note again, after it failed to load */
    onRetryNote: () -> Unit = {},
    onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
    onAutoscrollModeChange: (AutoscrollMode) -> Unit = {},
    /** A volume key changed the autoscroll speed a step */
    onVolumeKeyStep: (faster: Boolean) -> Unit = {},
    /** The volume key that changed the autoscroll speed was let go */
    onVolumeKeyReleased: () -> Unit = {},
    onFollowPositionSet: (eventIndex: Int) -> Unit = {},
    onFollowPositionTapped: (eventIndex: Int, precision: SeekPrecision) -> Unit = { _, _ -> },
    /** Tells chord following the last chord on screen, or null if none is */
    onFollowVisibleRangeChanged: (lastVisibleEventIndex: Int?) -> Unit = {},
    onUserMessageAction: (UserMessage.Action) -> Unit = {},
    calibrationActions: ChordCalibrationActions = ChordCalibrationActions(),
    simplifyActions: SimplifyChordsActions = SimplifyChordsActions(),
    onChordDetailsOriginalChange: (showOriginal: Boolean) -> Unit = {},
    onChordNotationChange: (ChordNotation) -> Unit = {},
    onFontStyleChange: (FontStyle) -> Unit = {},
    onEditOwnClick: (songId: String, tabId: String, importUri: String?) -> Unit = { _, _, _ -> },
    onSubmitForReview: () -> Unit = {},
    onCancelReview: () -> Unit = {},
    onPublish: () -> Unit = {},
    /** How far the tab is scrolled, which the caller keeps when the screen is left for a while (casting) */
    scrollState: LazyListState = rememberLazyListState(),
    /** Where in the tab to start, and where the user is after that */
    placeKeeper: TabPlaceKeeper = rememberTabPlaceKeeper(scrollState),
    /** Starts autoscroll, which was running where [placeKeeper] starts */
    onContinueAutoscroll: () -> Unit = {},
    onDeleteTab: () -> Unit = {},
    /** The card with the moderators' answer ([TabUiState.reviewCard]) is on the screen */
    onReviewCardShown: () -> Unit = {},
    /** The user closed the card saying that their tab or fix was approved */
    onDismissReviewCard: () -> Unit = {},
    /** The user threw away their declined fix */
    onDiscardDeclinedFix: () -> Unit = {},
    /** Opens the share dialog of a private tab, which shares it with people rather than with its link */
    onSharePrivateTab: () -> Unit = {},
    /** Opens the sheet to join a private tab opened from an invite link, after the user closed it; null if it wasn't */
    onJoinClick: (() -> Unit)? = null,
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
        if (state.isTabDeleted) onNavigateBack()
    }
    var showSimplifySheet by rememberSaveable { mutableStateOf(false) }
    val openSimplifySheet = {
        simplifyActions.onOpened()
        showSimplifySheet = true
    }
    var showNoteDialog by rememberSaveable { mutableStateOf(false) }
    var showEditChoice by rememberSaveable { mutableStateOf(false) }
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    // without accounts: no rating, notes, private sharing or editing in place; editing opens the
    // website, and problems are reported by email (the state says which)
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    // a file the user picked to import, while they choose whether it's a fix or a new version
    var importUri by rememberSaveable { mutableStateOf<String?>(null) }
    val tab = state.tab
    val songName = tab?.songName ?: "..."
    val artistName = tab?.artistName ?: "..."
    val artistId = tab?.artistId
    // "%1$s by %2$s", in the user's language, with the artist's name a link
    val titleTemplate = stringResource(R.string.tab_title_song_by_artist)
    val titleBuilder = remember(songName, artistName, artistId, titleTemplate) {
        buildAnnotatedString {
            var start = 0
            for (placeholder in TITLE_PLACEHOLDER.findAll(titleTemplate)) {
                append(titleTemplate.substring(start, placeholder.range.first))
                start = placeholder.range.last + 1
                if (placeholder.groupValues[1] == "1") {
                    append(songName)
                    continue
                }
                withLink(
                    link = LinkAnnotation.Clickable(
                        tag = "artistId",
                        linkInteractionListener = LinkInteractionListener {
                            AppLog.d(TAG, "artist $artistId ($artistName) clicked")
                            if (!artistId.isNullOrEmpty()) {
                                onArtistClicked(artistId, artistName)
                            }
                        }
                    )
                ) {
                    append(artistName)
                }
            }
            append(titleTemplate.substring(start))
        }
    }
    val playlist = state.playlist
    // tabs without chords have nothing to transpose or pin
    val hasChords = state.hasChords

    val followingChords = state.wantsMicrophone
    val currentChord = state.currentChord
    val followedChordPosition = remember { FollowedChordPosition() }

    // on a TV focus is either on the tab, which the remote then scrolls, or on one of the buttons around it
    val isTv = LocalIsTv.current
    val readingFocus = remember { FocusRequester() }
    val topControlsFocus = remember { FocusRequester() }
    val endControlsFocus = remember { FocusRequester() }
    var controlHasFocus by remember { mutableStateOf(false) }
    val tvFocus = if (isTv) {
        Modifier
            .onFocusChanged { controlHasFocus = it.hasFocus && !it.isFocused }
            .focusRequester(readingFocus)
            .noFocusRing()
            .focusTarget()
    } else Modifier
    // moving from a button onto the tab goes back to reading it, rather than to the first chord in it
    val backToReading = if (isTv) {
        Modifier
            .focusProperties {
                onEnter = {
                    cancelFocusChange()
                    readingFocus.requestFocus()
                }
            }
            .focusGroup()
    } else Modifier
    if (isTv) LaunchedEffect(Unit) { readingFocus.requestFocus() }
    // on a TV the top bar's buttons are a press to the side of the tab, and the rest is in a settings panel
    val tvBackFocus = remember { FocusRequester() }
    val tvActionsFocus = remember { FocusRequester() }
    var showTvSettings by rememberSaveable { mutableStateOf(false) }
    var showTvAddToPlaylist by rememberSaveable { mutableStateOf(false) }
    val noPhone = remember { MutableStateFlow(false) }
    val phoneCasting by (tvRemote?.phoneConnected ?: noPhone).collectAsState()
    // a TV has the rating in its settings panel, and leaves it to the remote while a phone casts to it
    val showRating = state.showRating && !isTv
    val showTvRating = state.showRating && !phoneCasting
    val onReportProblem = {
        if (!state.reportsProblemsByEmail) {
            showFeedbackSheet = true
        } else {
            uriHandler.tryOpenUri(supportEmailUri(context, subject = "Problem with a tab", about = tab?.let { "Tab: ${TabLink.link(it.tabId)}" }))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().then(tvFocus)) {
    val smallestScreenWidthDp = LocalConfiguration.current.smallestScreenWidthDp.toFloat()
    val largeScreen = smallestScreenWidthDp >= TabPageLayout.LARGE_SCREEN_MIN_WIDTH_DP
    // portrait and landscape each remember whether the chords are pinned
    val landscape = TabPageLayout.isLandscape(maxWidth.value, maxHeight.value)
    val chordsPinned = state.chords.isPinned(landscape) && hasChords
    // in landscape the pinned chords go down the side, rather than taking height from the tab
    val chordsInRail = chordsPinned && TabPageLayout.chordsInRail(maxWidth.value, maxHeight.value)
    val chordsInHeader = chordsPinned && !chordsInRail
    // on a phone in landscape a tapped chord opens in a panel at the end, in place of the pinned chords, and the tab
    // makes room for it, where a sheet would cover it
    val chordDetailsDocked = landscape && !largeScreen
    val chordPanelOpen = chordDetailsDocked && state.chordDetails != null
    val chordSheet: @Composable (docked: Boolean) -> Unit = { docked ->
        TabChordSheet(
            state = state,
            onDismiss = onChordDetailsDismiss,
            onOriginalChange = onChordDetailsOriginalChange,
            onInstrumentSelected = onInstrumentSelected,
            onTuningSelected = onTuningSelected,
            onNavigateToAccount = onNavigateToAccount,
            onUseFlatsToggled = { onUseFlatsToggled(it, UseFlatsToggleLocation.ChordSheet) },
            onNotationChange = onChordNotationChange,
            // opens on top of the chord sheet, so closing it comes back to the chord
            onSimplifyClick = { openSimplifySheet() },
            docked = docked,
        )
    }
    // however wide or tall the user makes them, the tab keeps half the screen
    val maxChordRailWidth = maxWidth / 2
    val maxPinnedChordsHeight = maxHeight / 2
    // the header is the first item, then the pinned chords if they're shown
    val stickyHeaderItemIndex = if (chordsInHeader) 1 else null
    val firstBlockItemIndex = if (chordsInHeader) 2 else 1
    RestoreTabPlace(placeKeeper, contentShown = state.content.isNotEmpty(), chordsInList = chordsInHeader, onContinueAutoscroll)
    var startedAtContent by rememberSaveable { mutableStateOf(false) }
    if (startAtContent && !startedAtContent && state.content.isNotEmpty()) {
        LaunchedEffect(Unit) {
            // the pinned chords stick to the top, and would cover the first lines; not if the user
            // has scrolled already
            if (scrollState.firstVisibleItemIndex == 0 && scrollState.firstVisibleItemScrollOffset == 0) {
                scrollState.scrollToItem(stickyHeaderItemIndex ?: firstBlockItemIndex)
            }
            startedAtContent = true
        }
    }
    // how close the pinned chords are to sticking under the status bar: 0 while they're further
    // down the list than the status bar's height, 1 once they're stuck
    val statusBarHeightPx = WindowInsets.safeDrawing.getTop(LocalDensity.current)
    val pinnedChordsStuckFraction by remember(stickyHeaderItemIndex, statusBarHeightPx) {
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

    KeepScreenOn()
    HideSystemBars(hidden = state.autoscroll.systemBarsHidden)

    val lineHeightPx = with(LocalDensity.current) { state.fontSizeSp.sp.toPx() } * LINE_HEIGHT_FACTOR
    val coroutineScope = rememberCoroutineScope()
    // distances to scroll while following chords, which then carries on from there rather than scrolling back
    val followScrolls = remember { MutableSharedFlow<Float>(extraBufferCapacity = 4) }
    if (tvRemote != null) TvRemoteEffects(tvRemote, scrollState, lineHeightPx, firstBlockItemIndex)
    if (castSync != null) CastScrollSyncEffects(castSync, scrollState, firstBlockItemIndex, stickyHeaderItemIndex, phoneLeads = followingChords)
    OnKeyboardShortcut { event ->
        // handled at the root layout level rather than through Compose focus, so presses work
        // without the user tapping first and never activate whichever button has focus
        handlePageTurnerKeyEvent(
            event = event,
            mode = state.pageTurnerMode,
            onControl = isTv && controlHasFocus,
            viewportHeightPx = scrollState.layoutInfo.viewportSize.height,
            lineHeightPx = lineHeightPx,
            onToggleAutoscroll = onAutoscrollButtonClick,
            scrollBy = { px -> if (followingChords) followScrolls.tryEmit(px) else coroutineScope.launch { scrollState.animateScrollBy(px) } },
        )
    }

    val volumeKeys = remember { VolumeKeySpeed() }
    var volumeKeySteps by remember { mutableIntStateOf(0) }
    // a TV's volume keys are for its sound
    if (!isTv) {
        OnKeyboardShortcut { event ->
            volumeKeys.handle(
                event = event,
                active = state.volumeKeysActive,
                onStep = { faster ->
                    volumeKeySteps++
                    onVolumeKeyStep(faster)
                },
                onRelease = onVolumeKeyReleased,
            )
        }
    }

    if (isTv) {
        OnKeyboardShortcut { event ->
            handleTvRemoteKeyEvent(
                event = event,
                onControl = controlHasFocus,
                atTop = !scrollState.canScrollBackward,
                atEnd = !scrollState.canScrollForward,
                viewportHeightPx = scrollState.layoutInfo.viewportSize.height,
                lineHeightPx = lineHeightPx,
                onToggleAutoscroll = onAutoscrollButtonClick,
                scrollBy = { px -> coroutineScope.launch { scrollState.animateScrollBy(px) } },
                goToTopControls = { tvBackFocus.requestFocus() },
                // the controls at the end that take focus are the rating and the playlist's
                goToEndControls = {
                    if ((state.playlist != null || showRating) && state.loadingState is LoadingState.Success) endControlsFocus.requestFocus()
                },
                goToBack = { tvBackFocus.requestFocus() },
                goToTopActions = { tvActionsFocus.requestFocus() },
            )
        }
    }

    // moving through the playlist from the keyboard is Tabs Lite Pro, as the page turner is; the
    // buttons on screen are for everyone
    val playlistShortcuts = playlist != null && state.chords.isPlus
    ProvideKeyboardShortcutHelp(remember(playlistShortcuts) { tabShortcutHelp(playlistShortcuts) })
    OnKeyboardShortcut { event ->
        handleShortcut(event, tabShortcut(event.key, event.modifiers)) { shortcut ->
            when (shortcut) {
                TabShortcut.TextBigger -> { onZoom(KEYBOARD_ZOOM_FACTOR); onZoomFinished() }
                TabShortcut.TextSmaller -> { onZoom(1 / KEYBOARD_ZOOM_FACTOR); onZoomFinished() }
                TabShortcut.TransposeUp -> if (hasChords) onTransposeUpClick() else return@handleShortcut false
                TabShortcut.TransposeDown -> if (hasChords) onTransposeDownClick() else return@handleShortcut false
                // a held key repeats; toggling on every repeat would flicker autoscroll on and off
                TabShortcut.ToggleAutoscroll -> if (event.nativeKeyEvent.repeatCount == 0) onAutoscrollButtonClick()
                TabShortcut.NextInPlaylist ->
                    if (playlistShortcuts && playlist?.nextEntryId != null) onPlaylistNextSongClick() else return@handleShortcut false
                TabShortcut.PreviousInPlaylist ->
                    if (playlistShortcuts && playlist?.previousEntryId != null) onPlaylistPreviousSongClick() else return@handleShortcut false
            }
            true
        }
    }

    val layoutDirection = LocalLayoutDirection.current
    // leave a little more room at the sides of a tablet's wider screen
    val minSideMargin = if (largeScreen) 16.dp else 4.dp
    val leftMargin = max(
        max(minSideMargin, WindowInsets.safeDrawing.asPaddingValues().calculateLeftPadding(layoutDirection)),
        sideNavigationBarMargin(WindowInsets.navigationBars.asPaddingValues().calculateLeftPadding(layoutDirection))
    )
    val rightMargin = max(
        max(minSideMargin, WindowInsets.safeDrawing.asPaddingValues().calculateRightPadding(layoutDirection)),
        sideNavigationBarMargin(WindowInsets.navigationBars.asPaddingValues().calculateRightPadding(layoutDirection))
    )
    // the chord rail is at the end, and keeps clear of the system bars itself
    val railOnRight = layoutDirection == LayoutDirection.Ltr
    val blockTextMeasurer = rememberTabTextMeasurer()
    val sideMargins = WindowInsets(
        left = if (chordsInRail && !railOnRight) minSideMargin else leftMargin,
        right = if (chordsInRail && railOnRight) minSideMargin else rightMargin,
    )
    // beside the tab, at the end: the pinned chords or a chord's details
    val panelAtEnd = chordPanelOpen || chordsInRail
    Row(modifier = Modifier.fillMaxSize()) {
    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
    LazyColumn (
        state = scrollState,
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { followedChordPosition.listTop = it.positionInWindow().y }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var zooming = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointers = event.changes
                        if (pointers.size > 1) {
                            val zoom = pointers.calculateZoom()
                            if (zoom != 1f) {
                                zooming = true
                                onZoom(zoom)
                                // don't consume the pointer events so scrolling still works
                            }
                        }
                        if (zooming && pointers.count { it.pressed } < 2) {
                            // pinch gesture ended (a finger was lifted)
                            zooming = false
                            onZoomFinished()
                        }
                    }
                }
            }
            .windowInsetsPadding(sideMargins)
    )
    {
        // keys, so pinning or unpinning the chords mid-tab keeps the same lines on screen
        item(key = "header") {
            if (isTv) Spacer(Modifier.height(TV_TOP_BAR_HEIGHT))
            else Box(modifier = Modifier.focusRequester(topControlsFocus).focusGroup()) { TabTopAppBar(
                title = titleBuilder.toString(),
                allPlaylists = state.addToPlaylist.playlists,
                shareUrl = TabLink.link(tab?.tabId.orEmpty()),
                onShareClick = if (state.sharesPrivateTab) onSharePrivateTab else null,
                canShare = tab != null,
                canExport = state.canExport,
                isFavorite = state.isFavorite,
                chordsPinned = chordsPinned,
                onNavigateBack = onNavigateBack,
                castButton = if (state.cast.available) { { EditionServices.CastButton() } } else null,
                canFavorite = !state.isCopyFromPhone,
                navigationIcon = navigationIcon,
                onReloadClick = onReload,
                onFavoriteButtonClick = onFavoriteButtonClick,
                onAddToPlaylist = onAddToPlaylist,
                onCreatePlaylist = onCreatePlaylist,
                onPlaylistSelectionChange = onAddPlaylistDialogPlaylistSelected,
                onExport = onExport,
                onChordsPinnedToggled = { onChordsPinnedToggled(it, landscape) },
                onEditTabClick = {
                    if (tab != null) {
                        importUri = null
                        showEditChoice = true
                    } else {
                        AppLog.w(TAG, "onEditTabClick called before the tab loaded")
                    }
                },
                onImportFile = { file ->
                    if (tab != null) {
                        importUri = file.toString()
                        showEditChoice = true
                    } else {
                        AppLog.w(TAG, "onImportFile called before the tab loaded")
                    }
                },
                hasNote = state.myNote != null,
                canEditNote = state.canEditNote,
                noteState = state.noteState,
                onNoteClick = {
                    when {
                        !state.canEditNote -> onSignInToRate()
                        state.noteState == NoteState.Failed -> onRetryNote()
                        state.noteState == NoteState.Loaded -> showNoteDialog = true
                    }
                },
                hasChords = hasChords,
                useFlats = state.chords.useFlats,
                onUseFlatsToggled = { onUseFlatsToggled(it, UseFlatsToggleLocation.Menu) },
                monospace = state.fontStyle == FontStyle.Mono,
                onMonospaceToggled = { onFontStyleChange(if (it) FontStyle.Mono else FontStyle.Modern) },
                onReportProblemClick = onReportProblem,
                showImport = state.showImport,
                showNote = state.showNote,
            ) }

            Text(
                text = titleBuilder,
                style = MaterialTheme.typography.headlineMedium,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            )
            // on a TV these are in the settings panel, so the remote's presses go to the tab
            if (playlist != null && !isTv) {
                TabPlaylistNavigation(
                    title = playlist.title,
                    nextSongButtonEnabled = playlist.nextEntryId != null,
                    previousSongButtonEnabled = playlist.previousEntryId != null,
                    onNextSongClick = onPlaylistNextSongClick,
                    onPreviousSongClick = onPlaylistPreviousSongClick
                )
            }

            if (tab != null && !isTv) {
                state.reviewCard?.let { card ->
                    ReviewResponseCard(
                        card = card,
                        isBusy = state.isChangingStatus,
                        onShown = onReviewCardShown,
                        onResubmit = {
                            if (card.outcome == ReviewOutcome.FixDeclined) onSuggestFixClick(tab.songId, tab.tabId, null)
                            else onEditOwnClick(tab.songId, tab.tabId, null)
                        },
                        onKeepPrivate = onCancelReview,
                        onDiscardFix = onDiscardDeclinedFix,
                        onDismiss = onDismissReviewCard,
                        modifier = Modifier.padding(vertical = 8.dp),
                        showsOwnFix = state.ownFix == OwnFixStatus.Declined,
                    )
                }
                if (state.ownFix == OwnFixStatus.Pending) {
                    InfoCard(stringResource(if (state.isReviewSlow) R.string.message_own_fix_slow_review else R.string.message_own_fix_pending))
                } else if (state.isReviewSlow) {
                    InfoCard(stringResource(R.string.message_own_tab_slow_review))
                }
                TabStatusRow(
                    status = tab.status,
                    isOwnTab = state.isOwnTab,
                    sharedWithCount = if (tab.isPrivate) (tab.readers.size - 1).coerceAtLeast(0) else 0,
                    isChangingStatus = state.isChangingStatus,
                    onSubmitForReview = onSubmitForReview,
                    onCancelReview = onCancelReview,
                    onPublish = onPublish.takeIf { state.isAdmin },
                    isSeenAsAdmin = state.isSeenAsAdmin,
                    onDelete = onDeleteTab,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }

            TabDescription(
                text = tab?.versionDescription.orEmpty(),
                key = tab?.tabId.orEmpty(),
                modifier = Modifier.padding(bottom = 8.dp),
            )

            TabSummary(
                difficulty = tab?.difficulty.orEmpty(),
                tuning = tab?.tuning.orEmpty(),
                capo = tab?.capo ?: 0,
                key = tab?.tonalityName.orEmpty(),
                version = tab?.version ?: 0,
                tabId = tab?.tabId.orEmpty(),
                songVersions = state.songVersions,
                versionMarks = state.versionMarks,
                onNavigateToTabById = onNavigateToTabByTabId,
                showVersions = !isTv,
            ) {
                if (hasChords) {
                    TabTransposeControls(
                        currentTransposition = state.transpose,
                        onTransposeResetClick = onTransposeResetClick,
                        onTransposeUpClick = onTransposeUpClick,
                        onTransposeDownClick = onTransposeDownClick,
                    )
                    SimplifyChordsButton(state = state.chords.simplify, onClick = { openSimplifySheet() })
                }
            }

            val note = state.myNote
            if (isTv) {
                // notes need a keyboard, so the TV leaves them to the phone
            } else if (state.canEditNote && state.noteState == NoteState.Failed) {
                // not "no note": one may be there, which a new note would replace
                NoteLoadFailed(onRetry = onRetryNote, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            } else if (note != null && state.canEditNote) {
                TabNote(
                    note = note,
                    onClick = { showNoteDialog = true },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (chordsInHeader) {
            stickyHeader(key = "pinned chords") {
                PinnedChords(
                    chords = state.chords.pinnedVariations,
                    pianoChords = state.chords.pinnedPianoChords,
                    instrument = state.chords.instrument,
                    stuckFraction = pinnedChordsStuckFraction,
                    notation = state.chords.chordNotation,
                    chosenRows = state.chords.pinnedRows,
                    maxHeight = maxPinnedChordsHeight,
                    onRowsChange = onPinnedChordRowsChange,
                    onUnpin = { onChordsPinnedToggled(false, landscape) },
                    onChordClick = { onTextClick(it, null) }
                )
            }
        }

        val loadingState = state.loadingState
        if (loadingState is LoadingState.Success) {
            itemsIndexed(items = state.content, key = { blockIndex, _ -> blockIndex }) { blockIndex, block ->
                val playingChord = currentChord?.takeIf { it.blockIndex == blockIndex }
                Box(modifier = backToReading) {
                    TabContentBlockView(
                        block = block,
                        fontSizeSp = state.fontSizeSp,
                        fontStyle = state.fontStyle,
                        notation = state.chords.chordNotation,
                        highlightedChordOffset = playingChord?.charOffset,
                        onHighlightedChordPositioned = { y -> playingChord?.let { followedChordPosition.chord = it to y } },
                        // while following the chords being played, tapping a chord or the line near one skips to it
                        onTextTap = if (followingChords) {
                            { charOffset -> state.chordSequence.eventAt(blockIndex, charOffset)?.let { onFollowPositionTapped(it.index, SeekPrecision.Near) } }
                        } else null,
                        onChordTap = if (followingChords) {
                            { charOffset -> state.chordSequence.eventAt(blockIndex, charOffset)?.let { onFollowPositionTapped(it.index, SeekPrecision.Exact) } }
                        } else null,
                        textMeasurer = blockTextMeasurer,
                        // chords in the tab can't be opened with a remote, so there'd be no way to see what the mark means
                        markSimplified = !isTv,
                        onChordClick = { onTextClick(it.chord, it.original) }
                    )
                }
            }
            item {
                Column(Modifier.focusRequester(endControlsFocus).focusGroup()) {
                    // rate the tab once you've seen all of it. Private tabs aren't rated, and nothing is
                    // rated without accounts.
                    if (showRating) {
                        TabRating(
                            myRating = state.myRating,
                            canRate = state.canRate,
                            onRate = onRate,
                            onSignInToRate = onSignInToRate,
                            // beside the autoscroll button, never under it, even while its slider and
                            // mode toggle stretch the button's column up the screen
                            modifier = Modifier.padding(top = 32.dp, end = AUTOSCROLL_BUTTON_CLEARANCE)
                        )
                    }
                    Spacer(modifier = Modifier.padding(vertical = 24.dp))
                    if (playlist != null) {
                        TabPlaylistNavigation(
                            modifier = Modifier.padding(end = AUTOSCROLL_BUTTON_CLEARANCE),
                            title = playlist.title,
                            nextSongButtonEnabled = playlist.nextEntryId != null,
                            previousSongButtonEnabled = playlist.previousEntryId != null,
                            onNextSongClick = onPlaylistNextSongClick,
                            onPreviousSongClick = onPlaylistPreviousSongClick,
                        )
                    } else {
                        Spacer(Modifier.padding(vertical = 16.dp))
                    }
                }

                Spacer(
                    Modifier.windowInsetsPadding(
                        WindowInsets(
                            bottom = max(
                                WindowInsets.safeDrawing.asPaddingValues()
                                    .calculateBottomPadding() + 16.dp,
                                WindowInsets.safeContent.asPaddingValues().calculateBottomPadding()
                            ) + bottomClearance
                        )
                    )
                )
            }
        } else {
            item {
                Box(
                    modifier = Modifier
                        .padding(all = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (loadingState is LoadingState.Error) {
                        ErrorCard(
                            text = String.format(stringResource(loadingState.message.stringRes()), loadingState.errorDetails),
                            action = when {
                                loadingState.message == Message.TabJoinToOpen && onJoinClick != null -> {
                                    { TextButton(onClick = onJoinClick) { Text(stringResource(R.string.action_join_shared)) } }
                                }
                                // taken down, so it would only fail again
                                loadingState.message == Message.TabUnavailableForLegalReasons -> null
                                else -> {
                                    { TextButton(onClick = onReload) { Text(stringResource(R.string.generic_action_try_again)) } }
                                }
                            },
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }

    // the tab scrolls up under the status bar, which would leave its text and the toolbar's buttons behind the clock
    Box(
        Modifier
            .fillMaxWidth()
            // as wide as the pinned chords, whose color it takes once they're stuck
            .windowInsetsPadding(sideMargins)
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(pinnedChordsColor(pinnedChordsStuckFraction))
    )

    if (state.calibration == null && castSync == null) {
        // while casting, the remote's play button runs the TV's autoscroll, which this tab follows
        AutoscrollFloatingActionButton(
            sliderValue = state.autoscroll.sliderPosition,
            onButtonClick = onAutoscrollButtonClick,
            onValueChange = onAutoscrollSliderValueChange,
            paused = state.autoscroll.paused,
            onValueChangeFinished = onAutoscrollSliderValueChangeFinished,
            mode = state.autoscroll.mode,
            canFollowChords = state.autoscroll.canFollowChords,
            followStatus = state.autoscroll.followStatus,
            onModeChange = onAutoscrollModeChange,
            runningOpacity = state.autoscroll.buttonOpacity,
            revealed = rememberRevealOnManualScroll(scrollState, enabled = !state.autoscroll.paused) or rememberRevealOnSpeedStep(volumeKeySteps),
            atScreenEnd = !panelAtEnd,
        )
    }
    }

    if (chordPanelOpen) {
        chordSheet(true)
    } else if (chordsInRail) {
        ChordRail(
            chords = state.chords.pinnedVariations,
            pianoChords = state.chords.pinnedPianoChords,
            instrument = state.chords.instrument,
            notation = state.chords.chordNotation,
            // below the TV's top bar, which would cover the first chord when it slides in
            modifier = if (isTv) Modifier.padding(top = TV_TOP_BAR_HEIGHT) else Modifier,
            // a TV has room for two columns, and the chords are readable from across the room
            maxColumns = if (isTv) maxOf(TV_CHORD_COLUMNS, TabPageLayout.maxChordRailColumns(smallestScreenWidthDp)) else TabPageLayout.maxChordRailColumns(smallestScreenWidthDp),
            chosenColumns = state.chords.pinnedColumns ?: if (isTv) TV_CHORD_COLUMNS else null,
            maxWidth = maxChordRailWidth,
            bottomClearance = 8.dp + bottomClearance,
            onColumnsChange = onPinnedChordColumnsChange,
            onUnpin = { onChordsPinnedToggled(false, landscape) },
            onChordClick = { onTextClick(it, null) }
        )
    }
    }

    if (isTv) {
        TvTabTopBar(
            title = titleBuilder.toString(),
            atTop = !scrollState.canScrollBackward,
            readingFocus = readingFocus,
            backFocus = tvBackFocus,
            actionsFocus = tvActionsFocus,
            showPin = hasChords,
            chordsPinned = chordsPinned,
            onChordsPinnedToggled = { onChordsPinnedToggled(it, landscape) },
            canFavorite = !state.isCopyFromPhone,
            isFavorite = state.isFavorite,
            onFavoriteClick = onFavoriteButtonClick,
            onSettingsClick = { showTvSettings = true },
            onNavigateBack = onNavigateBack,
            navigationIcon = navigationIcon,
        )
    }
    if (showTvSettings) {
        TvTabSettingsPanel(
            state = state,
            actions = TvTabSettingsActions(
                onTransposeUp = onTransposeUpClick,
                onTransposeDown = onTransposeDownClick,
                onZoom = { bigger ->
                    onZoom(if (bigger) KEYBOARD_ZOOM_FACTOR else 1 / KEYBOARD_ZOOM_FACTOR)
                    onZoomFinished()
                },
                onSpeed = {
                    onAutoscrollSliderValueChange(it)
                    onAutoscrollSliderValueChangeFinished()
                },
                // the panel closes for the sheets and dialogs it opens, so Back from them goes to the tab
                onSimplify = {
                    showTvSettings = false
                    openSimplifySheet()
                },
                onUseFlats = { onUseFlatsToggled(it, UseFlatsToggleLocation.Menu) },
                onMonospace = { onFontStyleChange(if (it) FontStyle.Mono else FontStyle.Modern) },
                onPreviousSong = {
                    showTvSettings = false
                    onPlaylistPreviousSongClick()
                },
                onNextSong = {
                    showTvSettings = false
                    onPlaylistNextSongClick()
                },
                onVersion = {
                    showTvSettings = false
                    onNavigateToTabByTabId(it)
                },
                onAddToPlaylist = {
                    showTvSettings = false
                    showTvAddToPlaylist = true
                },
                onReload = {
                    showTvSettings = false
                    onReload()
                },
                onReportProblem = {
                    showTvSettings = false
                    onReportProblem()
                },
                onRate = onRate,
                onSignInToRate = {
                    showTvSettings = false
                    onSignInToRate()
                },
                onArtist = {
                    showTvSettings = false
                    if (!artistId.isNullOrEmpty()) onArtistClicked(artistId, artistName)
                },
            ),
            onDismiss = { showTvSettings = false },
            showRating = showTvRating,
        )
    }
    if (showTvAddToPlaylist) {
        AddToPlaylistDialog(
            playlists = state.addToPlaylist.playlists,
            onPlaylistPicked = {
                showTvAddToPlaylist = false
                onAddPlaylistDialogPlaylistSelected(it)
                onAddToPlaylist()
            },
            onCreatePlaylist = onCreatePlaylist,
            onDismiss = { showTvAddToPlaylist = false },
        )
    }

    if (showSimplifySheet) {
        SimplifyChordsSheet(state = state.chords.simplify, actions = simplifyActions, onDismiss = { showSimplifySheet = false })
    }

    if (showEditChoice && tab != null) {
        EditTabChoiceDialog(
            isImport = importUri != null,
            fixLimit = state.fixLimit ?: FixLimit.AnyMistake,
            // a tab that isn't on the server any more can't be fixed
            onSuggestFix = if (tab.status == Tab.STATUS_GONE) null else {
                {
                    showEditChoice = false
                    val onWeb = state.suggestFixOnWebUrl
                    if (onWeb == null) onSuggestFixClick(tab.songId, tab.tabId, importUri) else context.openWebPage(onWeb)
                }
            },
            onAddNewVersion = {
                showEditChoice = false
                val onWeb = state.newVersionOnWebUrl
                if (onWeb == null) onNewVersionClick(tab.songId, tab.tabId, importUri) else context.openWebPage(onWeb)
            },
            onDismiss = { showEditChoice = false },
            onEditOwn = if (state.canEditOwn) {
                {
                    showEditChoice = false
                    onEditOwnClick(tab.songId, tab.tabId, importUri)
                }
            } else null,
        )
    }

    if (showNoteDialog && state.canEditNote && state.noteState == NoteState.Loaded) {
        NoteDialog(
            note = state.myNote,
            onSave = { text ->
                showNoteDialog = false
                onSaveNote(text)
            },
            onDismiss = { showNoteDialog = false }
        )
    }

    if (!chordDetailsDocked) chordSheet(false)

    state.calibration?.let { ChordCalibrationPanel(it, calibrationActions, notation = state.chords.chordNotation) }

    if (showFeedbackSheet) {
        FeedbackSheet(
            title = stringResource(R.string.feedback_title_tab),
            defaultEmail = state.accountEmail,
            isPro = state.chords.isPlus,
            onSend = { message, email, screenshot ->
                showFeedbackSheet = false
                onSendFeedback(message, email, screenshot)
            },
            onDismiss = { showFeedbackSheet = false }
        )
    }

    // the tab stays readable while it's downloaded again
    if (state.isReloading) {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        )
    }

    // one-time messages to the user (e.g. PDF export result); drawn last so it's on top of the content
    UserMessageSnackbarHost(
        message = state.userMessage,
        onMessageShown = onUserMessageShown,
        modifier = Modifier.padding(bottom = bottomClearance),
        onAction = onUserMessageAction,
    )

    FollowChordsScroll(
        scrollState = scrollState,
        following = followingChords,
        currentChord = currentChord,
        sequence = state.chordSequence,
        firstBlockItemIndex = firstBlockItemIndex,
        stickyHeaderItemIndex = stickyHeaderItemIndex,
        position = followedChordPosition,
        onFollowPositionSet = onFollowPositionSet,
        onLastVisibleChanged = onFollowVisibleRangeChanged,
        scrolls = remember(castSync?.pages) { merge(followScrolls, castSync?.pages?.toScrolls(scrollState) ?: emptyFlow()) },
    )

    if (!state.autoscroll.paused && state.autoscroll.mode == AutoscrollMode.Timed && castSync == null) {
        // read the latest speed each frame, so moving the slider doesn't restart the scrolling
        val autoscrollDelay by rememberUpdatedState(state.autoscroll.delayMs)
        val density = LocalDensity.current.density
        LaunchedEffect(density) {
            // scroll by the time since the last frame, so the speed doesn't depend on the refresh rate
            val pacer = AutoscrollPacer(pxPerReferencePx = density / AUTOSCROLL_REFERENCE_PX_PER_DP)
            /** Whether it can move now: not with the slider at the bottom, while the user scrolls, or at the end (it carries on if they scroll back up) */
            fun canScroll() = autoscrollDelay != null && !scrollState.isScrollInProgress && scrollState.canScrollForward
            while (isActive) {
                if (!canScroll()) {
                    // asking for frames while held would keep the display busy for nothing
                    snapshotFlow { canScroll() }.first { it }
                    pacer.reset()
                }
                val frameTimeNanos = withFrameNanos { it }
                // checked again: the user may have started scrolling during the frame, and scrollBy would then throw
                val delayMs = autoscrollDelay
                if (delayMs == null || !canScroll()) continue
                val px = pacer.pixelsFor(frameTimeNanos, delayMs)
                if (px > 0) scrollState.scrollBy(px.toFloat())
            }
        }
    }
    }
}

/** The margin beside a navigation bar on the side of the screen ([navigationBarWidth], 0 if none), so controls don't run up against it */
private fun sideNavigationBarMargin(navigationBarWidth: Dp): Dp =
    if (navigationBarWidth > 0.dp) navigationBarWidth + 16.dp else 0.dp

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
            onNavigateBack = { },
            onPlaylistNextSongClick = { },
            onPlaylistPreviousSongClick = { },
            onTransposeUpClick = { },
            onTransposeDownClick = { },
            onTransposeResetClick = { },
            onTextClick = { _, _ -> },
            onChordDetailsDismiss = { },
            onAutoscrollSliderValueChange = { },
            onAutoscrollButtonClick = { },
            onAutoscrollSliderValueChangeFinished = { },
            onReload = { },
            onFavoriteButtonClick = { },
            onAddPlaylistDialogPlaylistSelected = { },
            onAddToPlaylist = { },
            onCreatePlaylist = { _, _ -> },
            onZoom = { },
            onZoomFinished = { },
            onInstrumentSelected = { },
            onTuningSelected = { },
            onUseFlatsToggled = { _, _ -> },
            onArtistClicked = { _, _ -> },
            onExport = { _, _ -> },
            onUserMessageShown = { },
            onRate = { },
            onSignInToRate = { },
            onNavigateToAccount = { },
            onNavigateToTabByTabId = { _ -> },
            onChordsPinnedToggled = { _, _ -> },
            onNewVersionClick = { _, _, _ -> },
            onSuggestFixClick = { _, _, _ -> },
        )
    }
}
