package com.gbros.tabslite.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldDefaults
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldDestinationItem
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculateThreePaneScaffoldValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.window.core.layout.WindowSizeClass
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A tab to show: by its ID, or a playlist entry (which can move to the next and previous entries)
 */
@Serializable
sealed interface TabTarget {
    /** A tab by its ID, with where it was opened from */
    @Serializable
    data class Tab(val tabId: String, val source: TabSource) : TabTarget

    /** A playlist entry, with where it was opened from if known and where in the tab to start */
    @Serializable
    data class PlaylistEntry(val entryId: Int, val source: TabSource?, val place: TabPlace = TabPlace()) : TabTarget
}

/** Where the user is in a tab */
@Serializable
data class TabPlace(
    /** The first item shown: 0 for the header, 1 for the pinned chords (counted even when there are none), 2 and up for the content's blocks */
    val item: Int = 0,
    /** How far that item is scrolled off the top, in pixels */
    val offsetPx: Int = 0,
    /** Whether the tab was autoscrolling, so it carries on */
    val autoscrolling: Boolean = false,
)

/** What the tab pane of a [TabListDetail] can do besides showing its tab */
class TabPaneControls(
    /** Whether the list is shown beside the tab */
    val listShown: Boolean,
    /** Hides or shows the list beside the tab; null when the tab can't be shown beside the list */
    val onToggleList: (() -> Unit)?,
    /** Shows another tab in the pane, e.g. the next one in a playlist or another version */
    val onOpen: (TabTarget) -> Unit,
    /** Closes the tab and shows the list again */
    val onClose: () -> Unit,
)

/**
 * Shows a tab in the detail pane of a [TabListDetail]. Built in `RootNavHost.kt` from the tab
 * screen, so list screens don't reference it.
 */
fun interface TabPane {
    /** The pane's content showing [target] */
    @Composable
    fun Content(target: TabTarget, controls: TabPaneControls)
}

/**
 * The [SavedStateHandle] for a ViewModel being created, kept when the process is stopped; or, for a tab
 * in a [TabListDetail]'s pane, whose ViewModel store keeps no saved state, one that isn't kept
 */
fun CreationExtras.savedStateHandleIfKept(): SavedStateHandle =
    if (this[SAVED_STATE_REGISTRY_OWNER_KEY] != null && this[VIEW_MODEL_STORE_OWNER_KEY] != null) createSavedStateHandle() else SavedStateHandle()

/** About how wide the list pane beside a tab is (the scaffold's default preferred pane width) */
val LIST_PANE_WIDTH = 360.dp

/**
 * A song list that shows the picked tab beside it on a wide window (two panes, at least medium height, not a TV)
 * instead of navigating; [list] gets a function that does either, and a null [tabPane] always navigates.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun TabListDetail(
    tabPane: TabPane?,
    listWidth: Dp = LIST_PANE_WIDTH,
    list: @Composable (openTab: (target: TabTarget, navigate: () -> Unit) -> Unit) -> Unit,
) {
    var selected by rememberSaveable(stateSaver = TabTargetSaver) { mutableStateOf<TabTarget?>(null) }
    var listHidden by rememberSaveable { mutableStateOf(false) }

    val adaptiveInfo = currentWindowAdaptiveInfo()
    val directive = calculatePaneScaffoldDirective(adaptiveInfo)
    // a phone in landscape is wide enough too, but too short for a list beside the tab, and on a TV the
    // tab takes the whole screen: the remote scrolls it, so it couldn't also pick songs from a list
    val wide = tabPane != null && !LocalIsTv.current && directive.maxHorizontalPartitions > 1 &&
        adaptiveInfo.windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    val openTab: (TabTarget, () -> Unit) -> Unit = { target, navigate ->
        if (wide) selected = target else navigate()
    }

    val shownTab = selected
    if (tabPane == null) {
        list(openTab)
        return
    }
    // A narrow window shows just the list, but still through the scaffold, so it stays at the same place in the
    // composition when the window gets wide enough for both (a tablet rotated) and what it saved is restored.

    val showBoth = wide && !listHidden
    val value = calculateThreePaneScaffoldValue(
        maxHorizontalPartitions = if (showBoth) 2 else 1,
        adaptStrategies = ListDetailPaneScaffoldDefaults.adaptStrategies(),
        currentDestination = ThreePaneScaffoldDestinationItem<Nothing>(
            if (shownTab != null || showBoth) ListDetailPaneScaffoldRole.Detail else ListDetailPaneScaffoldRole.List
        ),
    )
    val listVisible = value[ListDetailPaneScaffoldRole.List] != PaneAdaptedValue.Hidden

    // Back shows the list again: after hiding it, or when the window got too narrow for both
    BackHandler(enabled = !listVisible) {
        if (!wide) selected = null
        listHidden = false
    }

    // each tab's ViewModel is kept while it's shown, and cleared when another tab replaces it
    val paneStores = viewModel { PaneViewModelStores() }

    ListDetailPaneScaffold(
        // with just the list, focus stays where it was, rather than moving into the list and
        // opening the search bar at the top of it
        directive = if (wide) directive else PaneScaffoldDirective(
            maxHorizontalPartitions = directive.maxHorizontalPartitions,
            horizontalPartitionSpacerSize = directive.horizontalPartitionSpacerSize,
            maxVerticalPartitions = directive.maxVerticalPartitions,
            verticalPartitionSpacerSize = directive.verticalPartitionSpacerSize,
            defaultPanePreferredWidth = directive.defaultPanePreferredWidth,
            defaultPanePreferredHeight = directive.defaultPanePreferredHeight,
            excludedBounds = directive.excludedBounds,
            shouldAutoFocusCurrentDestination = false,
        ),
        value = value,
        listPane = {
            AnimatedPane(modifier = Modifier.preferredWidth(listWidth).testTag(LIST_PANE_TAG)) {
                // a Box like a navigation destination's, so a screen's overlapping layers (its
                // floating buttons, snackbars) stack on its content as they do there
                Box(modifier = Modifier.fillMaxSize()) {
                    list(openTab)
                }
            }
        },
        detailPane = {
            AnimatedPane(modifier = Modifier.testTag(TAB_PANE_TAG)) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (shownTab == null) {
                        NoTabPicked()
                    } else {
                        val controls = TabPaneControls(
                            listShown = listVisible,
                            onToggleList = if (wide) ({ listHidden = !listHidden }) else null,
                            onOpen = { selected = it },
                            onClose = {
                                selected = null
                                listHidden = false
                            },
                        )
                        val owner = remember(shownTab, paneStores) { paneStores.ownerFor(shownTab) }
                        key(shownTab) {
                            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                                tabPane.Content(shownTab, controls)
                            }
                        }
                    }
                }
            }
        },
    )
}

/** Placeholder in the tab pane before a tab is picked */
@Composable
private fun NoTabPicked() {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(32.dp)) {
            Text(
                text = stringResource(R.string.list_detail_no_tab_picked),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Test tag of the list pane */
const val LIST_PANE_TAG = "list_pane"
/** Test tag of the tab pane */
const val TAB_PANE_TAG = "tab_pane"

/**
 * The ViewModels of the tab shown in a [TabListDetail], kept with the list's screen (so they
 * survive configuration changes) and cleared when another tab replaces it
 */
private class PaneViewModelStores : ViewModel() {
    /** The tab whose ViewModels [store] holds */
    private var target: TabTarget? = null
    /** The ViewModels of the tab shown, or null before one is */
    private var store: ViewModelStore? = null

    /** An owner of [target]'s ViewModel store, clearing the previous tab's when [target] changes */
    fun ownerFor(target: TabTarget): ViewModelStoreOwner {
        val current = store
        val kept = if (current != null && this.target == target) {
            current
        } else {
            current?.clear()
            ViewModelStore().also {
                this.target = target
                store = it
            }
        }
        return object : ViewModelStoreOwner {
            override val viewModelStore = kept
        }
    }

    override fun onCleared() {
        store?.clear()
    }
}

/** Saves the picked [TabTarget] as JSON */
private val TabTargetSaver = Saver<TabTarget?, String>(
    save = { target -> target?.let { Json.encodeToString(it) } },
    restore = { Json.decodeFromString<TabTarget>(it) },
)
