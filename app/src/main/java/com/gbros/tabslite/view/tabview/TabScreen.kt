
package com.gbros.tabslite.view.tabview

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.ChordFollowStatus
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.chord.ChordEvent
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.TabLink
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.KeepScreenOn
import com.gbros.tabslite.utilities.OnHardwareKeyEvent
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.view.card.ErrorCard
import com.gbros.tabslite.view.chorddisplay.ChordModalBottomSheet
import com.gbros.tabslite.view.usermessage.UserMessage
import com.gbros.tabslite.view.usermessage.UserMessageSnackbarHost
import com.gbros.tabslite.viewmodel.TabViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.pow
import kotlin.math.sqrt

private const val FALLBACK_FONT_SIZE_SP = 14f  // fall back to a font size of 14.sp if the system font size can't be read
private const val LINE_HEIGHT_FACTOR = 1.5f  // approximate rendered line height as a multiple of the font size, for page turner line scrolls

//#region use case tab screen

private const val TAB_NAV_ARG = "tabId"
const val TAB_ROUTE_TEMPLATE = "tab/%s"

fun NavController.navigateToTab(tabId: String) {
    navigate(TAB_ROUTE_TEMPLATE.format(tabId))
}

/**
 * Navigate to a tab by tab ID, but replace the current item in the back stack.
 */
fun NavController.swapToTab(tabId: String) {
    navigate(TAB_ROUTE_TEMPLATE.format(tabId)) {
        popUpTo(route = TAB_ROUTE_TEMPLATE.format("{$TAB_NAV_ARG}")) { inclusive = true }
    }
}

fun NavGraphBuilder.tabScreen(
    onNavigateBack: () -> Unit,
    onNavigateToArtistIdSongList: (artistId: String) -> Unit,
    onNavigateToTabVersionById: (id: String) -> Unit,
    onNavigateToEditTab: (songId: String, tabId: String) -> Unit,
    onNavigateToAccount: () -> Unit
) {
    composable(
        route = TAB_ROUTE_TEMPLATE.format("{$TAB_NAV_ARG}"),
        arguments = listOf(navArgument(TAB_NAV_ARG) { type = NavType.StringType } ),
        deepLinks = listOf(navDeepLink { uriPattern = TabLink.LINK_PATTERN })
    ) { navBackStackEntry ->
        val id = navBackStackEntry.arguments!!.getString(TAB_NAV_ARG)?.let(TabLink::normalizeTabId)
        val app = LocalContext.current.appContainer

        // default the font size to whatever the user default font size is.  This respects system font settings.
        val defaultFontSize = MaterialTheme.typography.bodyLarge.fontSize
        val defaultFontSizeInSp = if (defaultFontSize.isSp) {
            defaultFontSize.value
        } else if (defaultFontSize.isEm) {
            defaultFontSize.value / LocalDensity.current.density
        } else {
            FALLBACK_FONT_SIZE_SP
        }

        val urlHandler = LocalUriHandler.current
        val context = LocalContext.current
        val audioInput = remember { AudioInput(context) }
        val viewModel: TabViewModel = hiltViewModel<TabViewModel, TabViewModel.TabViewModelFactory> { factory -> factory.create(
            tabId = id,
            defaultFontSize = defaultFontSizeInSp,
            dataAccess = app.dataAccess,
            tabs = app.tabs,
            playlists = app.playlists,
            account = app.account,
            urlHandler = urlHandler,
            audioInput = audioInput,
            navigateToPlaylistEntryById = { /* ignore playlist navigation because we're not in a playlist */ }
        )}

        ChordFollowMicrophone(viewModel)

        TabScreen(
            viewState = viewModel,
            onNavigateBack = onNavigateBack,
            onNavigateToTabByTabId = onNavigateToTabVersionById,
            onArtistClicked = onNavigateToArtistIdSongList,
            onPlaylistNextSongClick = viewModel::onPlaylistNextSongClick,
            onPlaylistPreviousSongClick = viewModel::onPlaylistPreviousSongClick,
            onTransposeUpClick = viewModel::onTransposeUpClick,
            onTransposeDownClick = viewModel::onTransposeDownClick,
            onTransposeResetClick = viewModel::onTransposeResetClick,
            onTextClick = viewModel::onChordClick,
            onZoom = viewModel::onZoom,
            onZoomFinished = viewModel::onZoomFinished,
            onChordDetailsDismiss = viewModel::onChordDetailsDismiss,
            onAutoscrollButtonClick = viewModel::onAutoscrollButtonClick,
            onAutoscrollSliderValueChange = viewModel::onAutoscrollSliderValueChange,
            onAutoscrollSliderValueChangeFinished = viewModel::onAutoscrollSliderValueChangeFinished,
            onAutoscrollModeChange = viewModel::onAutoscrollModeChange,
            onFollowPositionSet = viewModel::onFollowPositionSet,
            onReload = viewModel::onReload,
            onFavoriteButtonClick = viewModel::onFavoriteButtonClick,
            onAddPlaylistDialogPlaylistSelected = viewModel::onAddPlaylistDialogPlaylistSelected,
            onAddToPlaylist = viewModel::onAddToPlaylist,
            onCreatePlaylist = viewModel::onCreatePlaylist,
            onInstrumentSelected = viewModel::onInstrumentSelected,
            onUseFlatsToggled = viewModel::onUseFlatsToggled,
            onChordsPinnedToggled = viewModel::onChordsPinnedToggled,
            onExportToPdfClick = viewModel::onExportToPdfClick,
            onUserMessageShown = viewModel::onUserMessageShown,
            onRate = viewModel::onRate,
            onSignInToRate = onNavigateToAccount,
            onEditTabClick = onNavigateToEditTab
        )
    }
}

//#endregion

//#region use case playlist entry

private const val PLAYLIST_ENTRY_NAV_ARG = "playlistEntryId"
private const val PLAYLIST_ENTRY_ROUTE_TEMPLATE = "playlist/entry/%s"
private val PLAYLIST_ENTRY_ROUTE = PLAYLIST_ENTRY_ROUTE_TEMPLATE.format("{$PLAYLIST_ENTRY_NAV_ARG}")

fun NavController.navigateToPlaylistEntry(playlistEntryId: Int) {
    navigate(PLAYLIST_ENTRY_ROUTE_TEMPLATE.format(playlistEntryId.toString())) {
        popUpTo(route = PLAYLIST_ENTRY_ROUTE) { inclusive = true }
    }
}

fun NavGraphBuilder.playlistEntryScreen(
    onNavigateToPlaylistEntry: (Int) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToArtistIdSongList: (artistId: String) -> Unit,
    onNavigateToTabVersionById: (id: String) -> Unit,
    onNavigateToEditTab: (songId: String, tabId: String) -> Unit,
    onNavigateToAccount: () -> Unit
) {
    composable(
        route = PLAYLIST_ENTRY_ROUTE,
        arguments = listOf(navArgument(PLAYLIST_ENTRY_NAV_ARG) { type = NavType.IntType } )
    ) { navBackStackEntry ->
        val id = navBackStackEntry.arguments!!.getInt(PLAYLIST_ENTRY_NAV_ARG)
        val app = LocalContext.current.appContainer

        // default the font size to whatever the user default font size is.  This respects system font settings.
        val defaultFontSize = MaterialTheme.typography.bodyLarge.fontSize
        val defaultFontSizeInSp = if (defaultFontSize.isSp) {
            defaultFontSize.value
        } else if (defaultFontSize.isEm) {
            defaultFontSize.value / LocalDensity.current.density
        } else {
            FALLBACK_FONT_SIZE_SP
        }

        val urlHandler = LocalUriHandler.current
        val context = LocalContext.current
        val audioInput = remember { AudioInput(context) }
        val viewModel: TabViewModel = hiltViewModel<TabViewModel, TabViewModel.TabViewModelFactory> { factory -> factory.create(
            entryId = id,
            defaultFontSize = defaultFontSizeInSp,
            dataAccess = app.dataAccess,
            tabs = app.tabs,
            playlists = app.playlists,
            account = app.account,
            urlHandler = urlHandler,
            audioInput = audioInput,
            navigateToPlaylistEntryById = { entryId ->
                // Ignore taps from a screen that's already navigating away (e.g. a quick double tap on next),
                // which would otherwise pop the just-added entry before it's created and crash
                if (navBackStackEntry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                    onNavigateToPlaylistEntry(entryId)
                }
            }
        )}
        ChordFollowMicrophone(viewModel)
        TabScreen(
            viewState = viewModel,
            onNavigateBack = onNavigateBack,
            onNavigateToTabByTabId = onNavigateToTabVersionById,
            onArtistClicked = onNavigateToArtistIdSongList,
            onPlaylistNextSongClick = viewModel::onPlaylistNextSongClick,
            onPlaylistPreviousSongClick = viewModel::onPlaylistPreviousSongClick,
            onTransposeUpClick = viewModel::onTransposeUpClick,
            onTransposeDownClick = viewModel::onTransposeDownClick,
            onTransposeResetClick = viewModel::onTransposeResetClick,
            onTextClick = viewModel::onChordClick,
            onZoom = viewModel::onZoom,
            onZoomFinished = viewModel::onZoomFinished,
            onChordDetailsDismiss = viewModel::onChordDetailsDismiss,
            onAutoscrollButtonClick = viewModel::onAutoscrollButtonClick,
            onAutoscrollSliderValueChange = viewModel::onAutoscrollSliderValueChange,
            onAutoscrollSliderValueChangeFinished = viewModel::onAutoscrollSliderValueChangeFinished,
            onAutoscrollModeChange = viewModel::onAutoscrollModeChange,
            onFollowPositionSet = viewModel::onFollowPositionSet,
            onReload = viewModel::onReload,
            onFavoriteButtonClick = viewModel::onFavoriteButtonClick,
            onAddPlaylistDialogPlaylistSelected = viewModel::onAddPlaylistDialogPlaylistSelected,
            onAddToPlaylist = viewModel::onAddToPlaylist,
            onCreatePlaylist = viewModel::onCreatePlaylist,
            onInstrumentSelected = viewModel::onInstrumentSelected,
            onUseFlatsToggled = viewModel::onUseFlatsToggled,
            onChordsPinnedToggled = viewModel::onChordsPinnedToggled,
            onExportToPdfClick = viewModel::onExportToPdfClick,
            onUserMessageShown = viewModel::onUserMessageShown,
            onRate = viewModel::onRate,
            onSignInToRate = onNavigateToAccount,
            onEditTabClick = onNavigateToEditTab
        )
    }
}

//#endregion

@Composable
fun TabScreen(
    viewState: ITabViewState,
    onNavigateBack: () -> Unit,
    onNavigateToTabByTabId: (id: String) -> Unit,
    onArtistClicked: (artistId: String) -> Unit,
    onPlaylistNextSongClick: () -> Unit,
    onPlaylistPreviousSongClick: () -> Unit,
    onTransposeUpClick: () -> Unit,
    onTransposeDownClick: () -> Unit,
    onTransposeResetClick: () -> Unit,
    onTextClick: (chord: String) -> Unit,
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
    onUseFlatsToggled: (useFlats: Boolean) -> Unit,
    onChordsPinnedToggled: (pinChords: Boolean) -> Unit,
    onExportToPdfClick: (exportFile: Uri, contentResolver: ContentResolver) -> Unit,
    onUserMessageShown: () -> Unit,
    onRate: (stars: Int) -> Unit,
    onSignInToRate: () -> Unit,
    onEditTabClick: (songId: String, tabId: String) -> Unit,
    onAutoscrollModeChange: (AutoscrollMode) -> Unit = {},
    onFollowPositionSet: (eventIndex: Int) -> Unit = {},
) {
    // handle autoscroll
    val scrollState = rememberLazyListState()
    // create clickable title
    val songName by viewState.songName.observeAsState("...")
    val artistName by viewState.artist.observeAsState("...")
    val artistId = viewState.artistId.observeAsState("").value
    val titleBuilder = remember(songName, artistName, artistId) {
        buildAnnotatedString {
            append(songName)
            append(" by ")
            // make the artist name clickable
            withLink(
                link = LinkAnnotation.Clickable(
                    tag = "artistId",
                    linkInteractionListener = LinkInteractionListener {
                        Log.d(TAG, "artist $artistId ($artistName) clicked")
                        if (!artistId.isNullOrEmpty()) {
                            onArtistClicked(artistId)
                        }
                    }
                )) {
                append(artistName)
            }
        }
    }
    val isPlaylistEntry by viewState.isPlaylistEntry.observeAsState(false)
    val playlistTitle by viewState.playlistTitle.observeAsState("...")
    val songId by viewState.songId.observeAsState()
    val tabId by viewState.tabId.observeAsState()
    // tabs without chords (e.g. bass or drum tabs) have nothing to transpose or pin
    val hasChords by viewState.hasChords.observeAsState(true)
    val chordsPinned = viewState.chordsPinned.observeAsState(false).value && hasChords
    val chordBlocks = viewState.content.observeAsState(emptyList()).value
    val loadingState = viewState.state.observeAsState(LoadingState.Loading).value

    // chord following
    val autoscrollPaused = viewState.autoscrollPaused.observeAsState(true).value
    val autoscrollMode = viewState.autoscrollMode.observeAsState(AutoscrollMode.Timed).value
    val followingChords = autoscrollMode == AutoscrollMode.FollowChords && !autoscrollPaused
    val currentChord = viewState.currentChord.observeAsState(null).value
    val chordSequence = viewState.chordSequence.observeAsState(ChordSequence.EMPTY).value
    val followedChordPosition = remember { FollowedChordPosition() }
    // the header is the first item, then the pinned chords if they're shown
    val stickyHeaderItemIndex = if (chordsPinned) 1 else null
    val firstBlockItemIndex = if (chordsPinned) 2 else 1

    KeepScreenOn()

    // handle Bluetooth page turners / foot pedals (they act as keyboards)
    val pageTurnerMode by viewState.pageTurnerMode.observeAsState(PageTurnerMode.Autoscroll)
    val fontSizeSp by viewState.fontSizeSp.observeAsState(FALLBACK_FONT_SIZE_SP)
    val lineHeightPx = with(LocalDensity.current) { fontSizeSp.sp.toPx() } * LINE_HEIGHT_FACTOR
    val coroutineScope = rememberCoroutineScope()
    OnHardwareKeyEvent { event ->
        // handled at the root layout level rather than through Compose focus, so presses work
        // without the user tapping first and never activate whichever button has focus
        handlePageTurnerKeyEvent(
            event = event,
            mode = pageTurnerMode,
            viewportHeightPx = scrollState.layoutInfo.viewportSize.height,
            lineHeightPx = lineHeightPx,
            onToggleAutoscroll = onAutoscrollButtonClick,
            scrollBy = { px -> coroutineScope.launch { scrollState.animateScrollBy(px) } }
        )
    }

    LazyColumn (
        state = scrollState,
        modifier = Modifier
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
            .windowInsetsPadding(
                WindowInsets(
                    left = max(
                        max(4.dp, WindowInsets.safeDrawing.asPaddingValues().calculateLeftPadding(LocalLayoutDirection.current)),
                        sideNavigationBarMargin(WindowInsets.navigationBars.asPaddingValues().calculateLeftPadding(LocalLayoutDirection.current))
                    ),
                    right = max(
                        max(4.dp, WindowInsets.safeDrawing.asPaddingValues().calculateRightPadding(LocalLayoutDirection.current)),
                        sideNavigationBarMargin(WindowInsets.navigationBars.asPaddingValues().calculateRightPadding(LocalLayoutDirection.current))
                    )
                )
            )
            .fillMaxWidth()
    )
    {
        item {
            TabTopAppBar(
                title = titleBuilder.toString(),
                allPlaylists = viewState.allPlaylists.observeAsState(listOf()).value,
                selectedPlaylistTitle = viewState.addToPlaylistDialogSelectedPlaylistTitle.observeAsState(null).value,
                shareUrl = viewState.shareUrl.observeAsState("https://tabslite.com/").value,
                isFavorite = viewState.isFavorite.observeAsState(false).value,
                chordsPinned = chordsPinned,
                onNavigateBack = onNavigateBack,
                onReloadClick = onReload,
                onFavoriteButtonClick = onFavoriteButtonClick,
                onAddToPlaylist = onAddToPlaylist,
                onCreatePlaylist = onCreatePlaylist,
                onPlaylistSelectionChange = onAddPlaylistDialogPlaylistSelected,
                selectPlaylistConfirmButtonEnabled = viewState.addToPlaylistDialogConfirmButtonEnabled.observeAsState(false).value,
                onExportToPdfClick = onExportToPdfClick,
                onChordsPinnedToggled = onChordsPinnedToggled,
                onEditTabClick = {
                    if (songId != null && tabId != null) {
                        onEditTabClick(songId!!, tabId!!)
                    } else {
                        Log.w(TAG, "onEditTabClick called with null songId or tabId: ${viewState.songId.value}, ${viewState.tabId.value}")
                    }
                }
            )

            Text(  // Tab title
                text = titleBuilder,
                style = MaterialTheme.typography.headlineMedium,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            )
            if (isPlaylistEntry) {
                TabPlaylistNavigation(
                    title = playlistTitle,
                    nextSongButtonEnabled = viewState.playlistNextSongButtonEnabled.observeAsState(false).value,
                    previousSongButtonEnabled = viewState.playlistPreviousSongButtonEnabled.observeAsState(false).value,
                    onNextSongClick = onPlaylistNextSongClick,
                    onPreviousSongClick = onPlaylistPreviousSongClick
                )
            }

            TabSummary(
                difficulty = viewState.difficulty.observeAsState("").value,
                tuning = viewState.tuning.observeAsState("").value,
                capo = viewState.capo.observeAsState(0).value,
                key = viewState.key.observeAsState("").value,
                author = viewState.author.observeAsState("").value,
                version = viewState.version.observeAsState(-1).value,
                songVersions = viewState.songVersions.observeAsState(listOf(Tab(tabId = "198052", version = 3))).value,
                onNavigateToTabById = onNavigateToTabByTabId
            )

            if (hasChords) {
                TabTransposeSection(
                    currentTransposition = viewState.transpose.observeAsState(0).value,
                    onTransposeResetClick = onTransposeResetClick,
                    onTransposeUpClick = onTransposeUpClick,
                    onTransposeDownClick = onTransposeDownClick
                )
            }
        }

        // Sticky pinned chords header
        if (chordsPinned) {
            stickyHeader {
                val chordVariations = viewState.pinnedChordVariations.observeAsState(emptyList()).value
                val instrument = viewState.chordInstrument.observeAsState(Instrument.Guitar).value

                PinnedChords(
                    chords = chordVariations,
                    pianoChords = viewState.pinnedPianoChords.observeAsState(emptyList()).value,
                    instrument = instrument,
                    onChordClick = onTextClick
                )
            }
        }

        if (loadingState is LoadingState.Success) {
            // content
            itemsIndexed(items = chordBlocks) { blockIndex, block ->
                val playingChord = currentChord?.takeIf { it.blockIndex == blockIndex }
                TabContentBlockView(
                    block = block,
                    fontSizeSp = viewState.fontSizeSp.observeAsState(FALLBACK_FONT_SIZE_SP).value,
                    fontStyle = viewState.fontStylePreference.observeAsState(FontStyle.Modern).value,
                    highlightedChordOffset = playingChord?.charOffset,
                    onHighlightedChordPositioned = { y -> playingChord?.let { followedChordPosition.chord = it to y } },
                    onChordClick = onTextClick
                )
            }
            item {
                // rate the tab once you've seen all of it
                TabRating(
                    rating = viewState.rating.observeAsState(0.0).value,
                    votes = viewState.votes.observeAsState(0).value,
                    myRating = viewState.myRating.observeAsState(null).value,
                    canRate = viewState.canRate.observeAsState(false).value,
                    onRate = onRate,
                    onSignInToRate = onSignInToRate,
                    modifier = Modifier.padding(top = 32.dp)
                )
                Spacer(modifier = Modifier.padding(vertical = 24.dp))
                if (isPlaylistEntry) {
                    TabPlaylistNavigation(
                        modifier = Modifier.padding(end = 96.dp),  // extra for the autoscroll button
                        title = playlistTitle,
                        nextSongButtonEnabled = viewState.playlistNextSongButtonEnabled.observeAsState(false).value,
                        previousSongButtonEnabled = viewState.playlistPreviousSongButtonEnabled.observeAsState(false).value,
                        onNextSongClick = onPlaylistNextSongClick,
                        onPreviousSongClick = onPlaylistPreviousSongClick,
                    )
                } else {
                    Spacer(Modifier.padding(vertical = 16.dp))
                }

                Spacer(
                    Modifier.windowInsetsPadding(
                        WindowInsets(
                            bottom = max(
                                WindowInsets.safeDrawing.asPaddingValues()
                                    .calculateBottomPadding() + 16.dp,  // leave room between the navigation bar
                                WindowInsets.safeContent.asPaddingValues().calculateBottomPadding()
                            )  // if we're just leaving room for gestures, that's fine
                        )
                    )
                )
            }
        } else {
            // loading
            item {
                Box(
                    modifier = Modifier
                        .padding(all = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (viewState.state.value is LoadingState.Error) {
                        val error = (viewState.state.value as LoadingState.Error)
                        ErrorCard(text = String.format(stringResource(error.messageStringRef), error.errorDetails))
                    } else {
                        CircularProgressIndicator()  // still loading
                    }
                }
            }
        }
    }

    // chord bottom sheet display if a chord was clicked
    if (viewState.chordDetailsActive.observeAsState(false).value) {
        ChordModalBottomSheet(
            title = viewState.chordDetailsTitle.observeAsState("").value,
            chordVariations = viewState.chordDetailsVariations.observeAsState(emptyList()).value,
            pianoVoicings = viewState.chordDetailsPianoVoicings.observeAsState(emptyList()).value,
            instrument = viewState.chordInstrument.observeAsState(Instrument.Guitar).value,
            useFlats = viewState.useFlats.observeAsState(false).value,
            loadingState = viewState.chordDetailsState.observeAsState(LoadingState.Loading).value,
            onDismiss = onChordDetailsDismiss,
            onInstrumentSelected = onInstrumentSelected,
            onUseFlatsToggled = onUseFlatsToggled
        )
    }

    AutoscrollFloatingActionButton(
        sliderValue = viewState.autoScrollSpeedSliderPosition.observeAsState(0.5f).value,
        onButtonClick = onAutoscrollButtonClick,
        onValueChange = onAutoscrollSliderValueChange,
        paused = autoscrollPaused,
        onValueChangeFinished = onAutoscrollSliderValueChangeFinished,
        mode = autoscrollMode,
        canFollowChords = viewState.canFollowChords.observeAsState(false).value,
        followStatus = viewState.chordFollowStatus.observeAsState(null).value,
        onModeChange = onAutoscrollModeChange,
        runningOpacity = viewState.autoscrollButtonOpacity.observeAsState(0.5f).value,
        revealed = rememberRevealOnManualScroll(scrollState, enabled = !autoscrollPaused),
    )

    // one-time messages to the user (e.g. PDF export result); drawn last so it's on top of the content
    UserMessageSnackbarHost(
        message = viewState.userMessage.observeAsState(null).value,
        onMessageShown = onUserMessageShown
    )

    // keep the chord being played in view while following chords
    FollowChordsScroll(
        scrollState = scrollState,
        following = followingChords,
        currentChord = currentChord,
        sequence = chordSequence,
        firstBlockItemIndex = firstBlockItemIndex,
        stickyHeaderItemIndex = stickyHeaderItemIndex,
        position = followedChordPosition,
        onFollowPositionSet = onFollowPositionSet,
    )

    // scroll at the set speed if timed autoscroll isn't paused
    if (!autoscrollPaused && autoscrollMode == AutoscrollMode.Timed) {
        val autoscrollDelay = viewState.autoscrollDelay.observeAsState(Float.POSITIVE_INFINITY)
        LaunchedEffect(key1 = autoscrollDelay.value) {
            while (isActive) {
                delay(autoscrollDelay.value.toLong())
                if (!scrollState.isScrollInProgress && scrollState.canScrollForward) {  // pause autoscroll while user is manually scrolling
                    scrollState.scrollBy(1f)
                }
            }
        }
    }
}

/**
 * In landscape the navigation bar is on the side of the screen. Leave a gap between it and the
 * content so controls (like the version dropdown) don't run right up against it.
 */
private fun sideNavigationBarMargin(navigationBarWidth: Dp): Dp =
    if (navigationBarWidth > 0.dp) navigationBarWidth + 16.dp else 0.dp

private fun List<PointerInputChange>.calculateZoom(): Float {
    if (size < 2) return 1f

    val first = this[0]
    val second = this[1]

    val prevDist = sqrt((second.previousPosition.x - first.previousPosition.x).pow(2) + (second.previousPosition.y - first.previousPosition.y).pow(2))
    val currDist = sqrt((second.position.x - first.position.x).pow(2) + (second.position.y - first.position.y).pow(2))

    return if (prevDist > 0f) currDist / prevDist else 1f
}
//#region previews

@Composable @Preview(showBackground = true)
private fun TabViewPreview() {
    data class TabViewStateForTest(
        override val tabId: LiveData<String>,
        override val songId: LiveData<String>,
        override val songName: LiveData<String>,
        override val isFavorite: LiveData<Boolean>,
        override val isPlaylistEntry: LiveData<Boolean>,
        override val playlistTitle: LiveData<String>,
        override val playlistNextSongButtonEnabled: LiveData<Boolean>,
        override val playlistPreviousSongButtonEnabled: LiveData<Boolean>,
        override val difficulty: LiveData<String>,
        override val tuning: LiveData<String>,
        override val capo: LiveData<Int>,
        override val key: LiveData<String>,
        override val author: LiveData<String>,
        override val version: LiveData<Int>,
        override val rating: LiveData<Double>,
        override val votes: LiveData<Int>,
        override val myRating: LiveData<Int?>,
        override val canRate: LiveData<Boolean>,
        override val songVersions: LiveData<List<Tab>>,
        override val transpose: LiveData<Int>,
        override val content: LiveData<List<TabContentBlock>>,
        override val state: LiveData<LoadingState>,
        override val autoscrollPaused: LiveData<Boolean>,
        override val autoScrollSpeedSliderPosition: LiveData<Float>,
        override val autoscrollDelay: LiveData<Float>,
        override val autoscrollMode: LiveData<AutoscrollMode> = MutableLiveData(AutoscrollMode.Timed),
        override val autoscrollButtonOpacity: LiveData<Float> = MutableLiveData(0.5f),
        override val canFollowChords: LiveData<Boolean> = MutableLiveData(true),
        override val chordSequence: LiveData<ChordSequence> = MutableLiveData(ChordSequence.EMPTY),
        override val currentChord: LiveData<ChordEvent?> = MutableLiveData(null),
        override val chordFollowStatus: LiveData<ChordFollowStatus?> = MutableLiveData(null),
        override val chordDetailsActive: LiveData<Boolean>,
        override val chordDetailsTitle: LiveData<String>,
        override val chordDetailsState: LiveData<LoadingState>,
        override val chordDetailsVariations: LiveData<List<ChordVariation>>,
        override val chordDetailsPianoVoicings: LiveData<List<PianoChordVoicing>>,
        override val shareUrl: LiveData<String>,
        override val allPlaylists: LiveData<List<Playlist>>,
        override val artist: LiveData<String>,
        override val artistId: LiveData<String?>,
        override val addToPlaylistDialogSelectedPlaylistTitle: LiveData<String?>,
        override val addToPlaylistDialogConfirmButtonEnabled: LiveData<Boolean>,
        override val fontSizeSp: LiveData<Float>,
        override val chordInstrument: LiveData<Instrument>,
        override val useFlats: LiveData<Boolean>,
        override val chordsPinned: LiveData<Boolean>,
        override val pinnedChordVariations: LiveData<List<ChordVariation>>,
        override val pinnedPianoChords: LiveData<List<PianoChordVoicing>>,
        override val fontStylePreference: LiveData<FontStyle>,
        override val userMessage: LiveData<UserMessage?>,
        override val pageTurnerMode: LiveData<PageTurnerMode>,
        override val hasChords: LiveData<Boolean> = MutableLiveData(true),
    ) : ITabViewState {
        constructor(tab: Tab): this(
            tabId = MutableLiveData(tab.tabId),
            songId = MutableLiveData(tab.songId),
            songName = MutableLiveData(tab.songName),
            isFavorite = MutableLiveData(true),
            isPlaylistEntry = MutableLiveData(false),
            playlistTitle = MutableLiveData("none"),
            playlistNextSongButtonEnabled = MutableLiveData(false),
            playlistPreviousSongButtonEnabled = MutableLiveData(false),
            difficulty = MutableLiveData(tab.difficulty),
            tuning = MutableLiveData(tab.tuning),
            capo = MutableLiveData(tab.capo),
            key = MutableLiveData(tab.tonalityName),
            author = MutableLiveData(tab.artistName),
            version = MutableLiveData(tab.version),
            rating = MutableLiveData(tab.rating),
            votes = MutableLiveData(tab.votes),
            myRating = MutableLiveData(4),
            canRate = MutableLiveData(true),
            songVersions = MutableLiveData(listOf()),
            transpose = MutableLiveData(0),
            content = MutableLiveData(listOf(TabContentBlock(AnnotatedString(tab.content), tab = true))),
            state = MutableLiveData(LoadingState.Success),
            autoscrollPaused = MutableLiveData(true),
            autoScrollSpeedSliderPosition = MutableLiveData(0.5f),
            autoscrollDelay = MutableLiveData(Float.POSITIVE_INFINITY),
            chordDetailsActive = MutableLiveData(false),
            chordDetailsTitle = MutableLiveData("A#m"),
            chordDetailsState = MutableLiveData(LoadingState.Loading),
            chordDetailsVariations = MutableLiveData(listOf()),
            chordDetailsPianoVoicings = MutableLiveData(listOf()),
            shareUrl = MutableLiveData("https://tabslite.com/tab/1234"),
            allPlaylists = MutableLiveData(listOf()),
            artist = MutableLiveData("Artist Name"),
            artistId = MutableLiveData("1"),
            addToPlaylistDialogSelectedPlaylistTitle = MutableLiveData("Playlist1"),
            addToPlaylistDialogConfirmButtonEnabled = MutableLiveData(false),
            fontSizeSp = MutableLiveData(FALLBACK_FONT_SIZE_SP),
            chordInstrument = MutableLiveData(Instrument.Guitar),
            useFlats = MutableLiveData(false),
            chordsPinned = MutableLiveData(true),
            pinnedChordVariations = MutableLiveData(emptyList()),
            pinnedPianoChords = MutableLiveData(emptyList()),
            fontStylePreference = MutableLiveData(FontStyle.Modern),
            userMessage = MutableLiveData(null),
            pageTurnerMode = MutableLiveData(PageTurnerMode.Autoscroll)
        )

        override fun getShareTitle(context: Context): LiveData<String> {
            return MutableLiveData("Song Name by Author (test)")
        }
    }

    val hallelujahTabForTest = """
        [Intro]
        [ch]C[/ch] [ch]Em[/ch] [ch]C[/ch] [ch]Em[/ch]
         
        [Verse]
        [tab][ch]C[/ch]                [ch]Em[/ch]
          Hey there Delilah, What’s it like in New York City?[/tab]
        [tab]      [ch]C[/ch]                                      [ch]Em[/ch]                                  [ch]Am[/ch]   [ch]G[/ch]
        I’m a thousand miles away, But girl tonight you look so pretty, Yes you do, [/tab]
        
        [tab]F                   [ch]G[/ch]                  [ch]Am[/ch]
          Time Square can’t shine as bright as you, [/tab]
        [tab]             [ch]G[/ch]
        I swear it’s true. [/tab]
        [tab][ch]C[/ch]
          Hey there Delilah, [/tab]
        [tab]          [ch]Em[/ch]
        Don’t you worry about the distance, [/tab]
        [tab]          [ch]C[/ch]
        I’m right there if you get lonely, [/tab]
        [tab]          [ch]Em[/ch]
        [ch]G[/ch]ive this song another listen, [/tab]
        [tab]           [ch]Am[/ch]     [ch]G[/ch]
        Close your eyes, [/tab]
        [tab]F              [ch]G[/ch]                [ch]Am[/ch]
          Listen to my voice it’s my disguise, [/tab]
        [tab]            [ch]G[/ch]
        I’m by your side.[/tab]    """.trimIndent()

    val tabForTest = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")


    AppTheme {
        TabScreen(
            viewState = TabViewStateForTest(tabForTest),
            onNavigateBack = { },
            onPlaylistNextSongClick = { },
            onPlaylistPreviousSongClick = { },
            onTransposeUpClick = { },
            onTransposeDownClick = { },
            onTransposeResetClick = { },
            onTextClick = { },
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
            onUseFlatsToggled = { },
            onArtistClicked = { },
            onExportToPdfClick = { _, _ -> },
            onUserMessageShown = { },
            onRate = { },
            onSignInToRate = { },
            onNavigateToTabByTabId = { _ -> },
            onChordsPinnedToggled = { },
            onEditTabClick = { _, _ -> }
        )
    }
}

//#endregion
