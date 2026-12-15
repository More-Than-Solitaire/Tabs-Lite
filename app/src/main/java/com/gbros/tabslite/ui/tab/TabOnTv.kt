package com.gbros.tabslite.ui.tab

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.ViewGroup
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * What the TV shows of a tab: the same title and content as the phone, with its own scroll position
 * following the phone's ([scrollBlock]).
 */
data class TabOnTvContent(
    val title: String,
    val blocks: List<TabContentBlock>,
    val fontSizeSp: Float,
    val fontStyle: FontStyle,
    val notation: ChordNotation,
    /**
     * How far down the tab the phone is, in blocks: the whole part is the first block in view, the
     * fraction how far through that block the top of the screen is
     */
    val scrollBlock: Float,
)

/**
 * The TV text is this much bigger than on the phone at the same zoom, since it's read from across a room
 */
private const val TV_TEXT_SCALE = 1.5f

/**
 * Finds the first external display an app can draw its own content on (an HDMI or USB-C monitor or
 * TV, or a wireless display the system exposes this way), and follows displays being connected and
 * disconnected. It's null while there's none. Screen mirroring (Cast screen) isn't such a display:
 * it only copies the phone, so this shows nothing for it.
 */
@Composable
fun rememberTvDisplay(): State<Display?> {
    val context = LocalContext.current
    val displayManager = remember(context) { context.getSystemService(DisplayManager::class.java) }
    val display = remember { mutableStateOf(presentationDisplay(displayManager)) }
    DisposableEffect(displayManager) {
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) { display.value = presentationDisplay(displayManager) }
            override fun onDisplayRemoved(displayId: Int) { display.value = presentationDisplay(displayManager) }
            override fun onDisplayChanged(displayId: Int) { display.value = presentationDisplay(displayManager) }
        }
        displayManager.registerDisplayListener(listener, null)
        onDispose { displayManager.unregisterDisplayListener(listener) }
    }
    return display
}

private fun presentationDisplay(displayManager: DisplayManager): Display? =
    displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull { it.isValid }

/**
 * Shows [content] full screen on [display] while this is in the composition. Closed when it leaves
 * it, and by the system when the display is disconnected.
 */
@Composable
fun TabOnTvPresentation(display: Display, content: () -> TabOnTvContent) {
    val activity = LocalActivity.current ?: return
    val currentContent = rememberUpdatedState(content)
    val lifecycleOwner = LocalLifecycleOwner.current
    val savedStateOwner = LocalSavedStateRegistryOwner.current
    val viewModelStoreOwner = LocalViewModelStoreOwner.current

    DisposableEffect(display, activity) {
        val presentation = TabPresentation(activity, display, lifecycleOwner, savedStateOwner, viewModelStoreOwner) {
            currentContent.value()
        }
        try {
            presentation.show()
        } catch (e: android.view.WindowManager.InvalidDisplayException) {
            // the display went away between finding it and showing on it
            com.gbros.tabslite.utilities.AppLog.w("TabOnTv", "couldn't show on display ${display.displayId}", e)
        }
        onDispose { presentation.dismiss() }
    }
}

private class TabPresentation(
    context: Context,
    display: Display,
    private val lifecycleOwner: LifecycleOwner,
    private val savedStateOwner: SavedStateRegistryOwner,
    private val viewModelStoreOwner: ViewModelStoreOwner?,
    private val content: () -> TabOnTvContent,
) : Presentation(context, display) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // a Presentation is its own window, so it has no lifecycle owner of its own to host Compose
        window?.decorView?.let {
            it.setViewTreeLifecycleOwner(lifecycleOwner)
            it.setViewTreeSavedStateRegistryOwner(savedStateOwner)
            viewModelStoreOwner?.let { owner -> it.setViewTreeViewModelStoreOwner(owner) }
        }
        setContentView(
            ComposeView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setContent { AppTheme { TabOnTvScreen(content()) } }
            }
        )
    }
}

/**
 * The tab as the TV shows it. It's laid out in the TV's own pixels (the Presentation's context has
 * the display's density), so text is as sharp as the TV allows rather than the phone's picture scaled up.
 */
@Composable
fun TabOnTvScreen(content: TabOnTvContent) {
    val listState = rememberLazyListState()
    FollowScroll(listState, content.scrollBlock)
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 48.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
                Text(
                    text = content.title,
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        itemsIndexed(content.blocks) { _, block ->
            TabContentBlockView(
                block = block,
                fontSizeSp = content.fontSizeSp * TV_TEXT_SCALE,
                fontStyle = content.fontStyle,
                notation = content.notation,
                onChordClick = {},
            )
        }
    }
}

/**
 * Scrolls [listState] to [scrollBlock] blocks down the tab. The TV's blocks are a different size
 * from the phone's, so the position is by block and the fraction of it, not pixels.
 */
@Composable
private fun FollowScroll(listState: LazyListState, scrollBlock: Float) {
    LaunchedEffect(scrollBlock) {
        // the title is the first item, so block n is item n + 1
        val block = scrollBlock.coerceAtLeast(0f)
        val index = block.toInt() + 1
        val fraction = block - block.toInt()
        listState.scrollToItem(index)
        val size = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size
        if (size != null && fraction > 0f) listState.scrollToItem(index, (fraction * size).toInt())
    }
}
