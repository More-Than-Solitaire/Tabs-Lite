package com.gbros.tabslite.ui.tab

import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.gbros.tabslite.data.tab.KeyCalculator
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.testing.RecordingMetrics
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.MetricsSink
import com.gbros.tabslite.utilities.UsageMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where the tab screen's top bar opens its menu */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w384dp-h832dp-mdpi")
class TabTopAppBarTest {
    /** Shows the top bar */
    @get:Rule
    val compose = createComposeRule()

    /** A tab with every item in its menu */
    private val loaded = "{ch:G}Amazing {ch:C}grace".let { content ->
        TabUiState(
            tab = Tab("1", content = content),
            content = TabContent(content).contentBlocks,
            hasChords = true,
            keyCalculator = KeyCalculator.of(content, key = "G", capo = 0, transpose = 0, useFlats = false),
        )
    }

    /** The top bar for [state], with an empty button for the Cast button, which needs the edition's services */
    @Composable
    private fun TopBar(state: TabUiState) {
        TabTopAppBar(
            state = state,
            title = "",
            chordsPinned = false,
            landscape = false,
            sheets = rememberTabSheets(),
            navigation = TabNavigation(),
            actions = NoTabActions,
            chordActions = NoTabActions,
            onSharePrivateTab = {},
            onReportProblem = {},
            castButton = { IconButton(onClick = {}) {} },
        )
    }

    @Test
    fun theMenuOpensUnderItsButtonWhenThereIsACastButton() {
        compose.setContent {
            AppTheme {
                TopBar(TabUiState(cast = TabCastUiState(available = true)))
            }
        }
        val button = compose.onNodeWithContentDescription("More")
        button.performClick()

        val menuItem = compose.onNode(hasText("Reload") and hasClickAction()).fetchSemanticsNode()
        assertEquals(button.fetchSemanticsNode().rightOnScreen(), menuItem.rightOnScreen(), 8f)
    }

    @Test
    fun reloadIsSecondFromTheBottomAndTheViewModeGoesByItsName() {
        compose.setContent {
            AppTheme {
                TopBar(TabUiState())
            }
        }
        compose.onNodeWithContentDescription("More").performClick()

        val items = listOf("Chords and lyrics", "Export", "Edit tab", "Reload", "Send feedback")
        val tops = items.map { compose.onNode(hasText(it) and hasClickAction()).fetchSemanticsNode().positionOnScreen.y }
        assertEquals(tops.sorted(), tops)
    }

    @Test
    fun everyMenuItemIsCountedOnce() {
        val metrics = RecordingMetrics()
        UsageMetrics.sink = metrics
        try {
            compose.setContent {
                AppTheme {
                    TopBar(loaded)
                }
            }
            // the ones that open a dialog over the menu's button come last
            val items = listOf("Chords and lyrics", "Use flats", "Key calculator", "Text and layout", "Edit tab", "Reload", "Send feedback", "Export")
            for (item in items) {
                compose.onNodeWithContentDescription("More").performClick()
                assertEquals("items in the menu", items.size + 1, compose.onAllNodes(hasClickAction() and hasAnyAncestor(isPopup())).fetchSemanticsNodes().size)
                compose.onNode(hasText(item) and hasClickAction()).performClick()
            }
            assertEquals(
                listOf("view_mode", "use_flats", "key_calculator", "text_and_layout", "edit", "reload", "feedback", "export"),
                metrics.named("tab.menu.picked").map { it.attributes["item"] },
            )
            assertTrue(metrics.named("tab.menu.picked").all { it.attributes.keys == setOf("item") })
        } finally {
            UsageMetrics.sink = MetricsSink.None
        }
    }

    /** The x of this node's right edge on the screen, in pixels */
    private fun SemanticsNode.rightOnScreen() = positionOnScreen.x + size.width
}
