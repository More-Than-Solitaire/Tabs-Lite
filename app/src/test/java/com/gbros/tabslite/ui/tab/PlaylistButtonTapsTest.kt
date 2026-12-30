package com.gbros.tabslite.ui.tab

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.performTouchInput
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Taps on the playlist's next button while the tab scrolls by itself, when the list takes touches to stop it (ANDROID-BH) */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port")
class PlaylistButtonTapsTest {
    /** Shows the tab screen */
    @get:Rule
    val compose = createComposeRule()

    /** How far the tab is scrolled */
    private val scrollState = LazyListState()

    /** Scrolls the tab, set by [open] */
    private lateinit var scope: CoroutineScope

    /** The playlist entries opened */
    private val opened = mutableListOf<Int>()

    /** The lifecycle of the screen's back stack entry, which isn't resumed until it has faded in */
    private val screen = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    /** Shows the first of two songs, in a screen that's [screenState] */
    private fun open(screenState: Lifecycle.State = Lifecycle.State.RESUMED) {
        val state = TabUiState(
            loadingState = LoadingState.Success,
            tab = Tab("1", songName = "Creep", artistName = "Radiohead"),
            content = TabContent((1..15).joinToString("\n\n") { "[Verse $it]\n[tab]{ch:Am}line $it[/tab]" }).contentBlocks,
            fontSizeSp = 14f,
            playlist = TabPlaylistUiState("Gig", nextEntryId = 2),
        )
        compose.runOnUiThread { screen.lifecycle.currentState = screenState }
        compose.setContent {
            scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalLifecycleOwner provides screen) {
                AppTheme { TabScreen(state = state, scrollState = scrollState, navigation = TabNavigation(toPlaylistEntry = { opened += it })) }
            }
        }
        compose.waitForIdle()
    }

    /** Starts scrolling the tab slowly, as Smart Scroll and the end of a fling do, and leaves it doing so */
    private fun startScrolling() {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { scope.launch { scrollState.animateScrollBy(60f, tween(1_500)) } }
        compose.mainClock.advanceTimeBy(300)
        assertTrue(scrollState.isScrollInProgress)
    }

    /** Touches the next button in the header with [gesture], from its center */
    private fun touchNext(gesture: TouchInjectionScope.(center: Offset) -> Unit) {
        val center = compose.onAllNodes(hasContentDescription("Next song in playlist"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.center
        compose.onRoot().performTouchInput { gesture(center) }
        compose.mainClock.advanceTimeBy(500)
    }

    @Test
    fun aTapWhileTheTabScrollsByItselfOpensTheNextSong() {
        open()
        startScrolling()
        touchNext { click(it) }
        assertEquals(listOf(2), opened)
    }

    @Test
    fun aTapWhileTheTabIsStillOpensItOnce() {
        open()
        touchNext { click(it) }
        assertEquals(listOf(2), opened)
    }

    @Test
    fun aDragFromTheButtonOnlyScrolls() {
        open()
        startScrolling()
        touchNext {
            down(it)
            moveBy(Offset(0f, -100f))
            moveBy(Offset(0f, 100f))
            up()
        }
        assertEquals(emptyList<Int>(), opened)
    }

    @Test
    fun aTapTakenWhileTheScreenFadesInIsLeftAlone() {
        open(Lifecycle.State.STARTED)
        startScrolling()
        touchNext { click(it) }
        assertEquals(emptyList<Int>(), opened)
    }
}
