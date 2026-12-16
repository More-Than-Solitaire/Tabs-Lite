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
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldDestinationItem
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculateThreePaneScaffoldValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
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
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.UsageMetrics.TabSource

/**
 * A tab to show: by its ID, or a playlist entry (which can move to the next and previous entries)
 */
sealed interface TabTarget {
    data class Tab(val tabId: String, val source: TabSource) : TabTarget
    data class PlaylistEntry(val entryId: Int, val source: TabSource?) : TabTarget
}

/**
 * What the tab pane of a [TabListDetail] can do besides showing its tab
 *
 * @param listShown Whether the list is shown beside the tab (false when the user hid it to play,
 * or the window is too narrow for both)
 * @param onToggleList Hides or shows the list beside the tab; null when the window is too narrow
 * for both, where Back returns to the list instead
 * @param onOpen Shows another tab in the pane, e.g. the next one in a playlist or another version
 * @param onClose Goes back to the list, when the window is too narrow for both
 */
class TabPaneControls(
    val listShown: Boolean,
    val onToggleList: (() -> Unit)?,
    val onOpen: (TabTarget) -> Unit,
    val onClose: () -> Unit,
)

/**
 * Shows a tab in the detail pane of a [TabListDetail]. Built in `RootNavHost.kt` from the tab
 * screen, so list screens don't reference it.
 */
fun interface TabPane {
    @Composable
    fun Content(target: TabTarget, controls: TabPaneControls)
}

/**
 * Whether this is drawn in the list pane of a [TabListDetail] beside a tab, where a screen has
 * the width of a phone even in landscape
 */
val LocalInListPane = compositionLocalOf { false }

/** About how wide the list pane beside a tab is (the scaffold's default preferred pane width) */
val LIST_PANE_WIDTH = 360.dp

/**
 * A list of songs that, on a wide window (expanded width, and not a phone's landscape height), shows the tab the user picks beside it instead of
 * navigating to it, with a control on the tab to hide the list while playing. On narrower windows
 * it's just the [list], which navigates as before.
 *
 * @param tabPane Shows the picked tab; null to always navigate
 * @param listWidth How wide the list is beside the tab
 * @param list The list screen, given a function that opens a tab: in the pane beside it if the
 * window is wide enough, otherwise by calling the navigation passed with it
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun TabListDetail(
    tabPane: TabPane?,
    listWidth: Dp = LIST_PANE_WIDTH,
    list: @Composable (openTab: (target: TabTarget, navigate: () -> Unit) -> Unit) -> Unit,
) {
    var selected by rememberSaveable(stateSaver = TabTargetSaver) { mutableStateOf<TabTarget?>(null) }
    // the user hid the list to play
    var listHidden by rememberSaveable { mutableStateOf(false) }

    val adaptiveInfo = currentWindowAdaptiveInfo()
    val directive = calculatePaneScaffoldDirective(adaptiveInfo)
    // a phone in landscape is wide enough too, but too short for a list beside the tab: it stays as it was
    // and on a TV the tab takes the whole screen: the remote scrolls it, so it couldn't also pick songs from a list
    val wide = tabPane != null && !LocalIsTv.current && directive.maxHorizontalPartitions > 1 &&
        adaptiveInfo.windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    val openTab: (TabTarget, () -> Unit) -> Unit = { target, navigate ->
        if (wide) selected = target else navigate()
    }

    val shownTab = selected
    if (tabPane == null || (!wide && shownTab == null)) {
        // a phone (or a window too narrow for two panes): unchanged
        list(openTab)
        return
    }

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
        if (wide) {
            listHidden = false
        } else {
            selected = null
            listHidden = false
        }
    }

    // each tab's ViewModel is kept while it's shown, and cleared when another tab replaces it
    val paneStores = viewModel { PaneViewModelStores() }

    ListDetailPaneScaffold(
        directive = directive,
        value = value,
        listPane = {
            AnimatedPane(modifier = Modifier.preferredWidth(listWidth).testTag(LIST_PANE_TAG)) {
                // a Box like a navigation destination's, so a screen's overlapping layers (its
                // floating buttons, snackbars) stack on its content as they do there
                Box(modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalInListPane provides true) {
                        list(openTab)
                    }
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

/** Test tags of the two panes, for tests */
const val LIST_PANE_TAG = "list_pane"
const val TAB_PANE_TAG = "tab_pane"

/**
 * The ViewModels of the tab shown in a [TabListDetail], kept with the list's screen (so they
 * survive configuration changes) and cleared when another tab replaces it
 */
private class PaneViewModelStores : ViewModel() {
    private var target: TabTarget? = null
    private var store: ViewModelStore? = null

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

private val TabTargetSaver = listSaver<TabTarget?, Any>(
    save = { target ->
        when (target) {
            is TabTarget.Tab -> listOf("tab", target.tabId, target.source.value)
            is TabTarget.PlaylistEntry -> listOf("entry", target.entryId, target.source?.value.orEmpty())
            null -> emptyList()
        }
    },
    restore = { saved ->
        when (saved.firstOrNull()) {
            "tab" -> TabTarget.Tab(saved[1] as String, TabSource.fromValue(saved[2] as String) ?: TabSource.LINK)
            "entry" -> TabTarget.PlaylistEntry(saved[1] as Int, TabSource.fromValue(saved[2] as String))
            else -> null
        }
    },
)
