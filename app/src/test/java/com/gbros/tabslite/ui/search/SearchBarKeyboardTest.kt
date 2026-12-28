package com.gbros.tabslite.ui.search

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.HardwareKeyEvents
import com.gbros.tabslite.utilities.HardwareKeyInterceptingLayout
import com.gbros.tabslite.utilities.KeyboardFocus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The search bar used with a keyboard: Tab passes through it, and it opens once it's used */
@RunWith(RobolectricTestRunner::class)
class SearchBarKeyboardTest {
    /** Shows the search bar */
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Whether the search bar is open */
    private var expanded by mutableStateOf(false)

    /** The text in the search bar */
    private var query by mutableStateOf("")

    /** The search field */
    private val field get() = compose.onNode(hasSetTextAction())

    @Before
    fun showBar(): Unit = compose.runOnUiThread {
        val view = ComposeView(compose.activity).apply {
            setContent {
                AppTheme {
                    TabsSearchBar(
                        state = TabsSearchBarState(query = query, onQueryChange = { query = it }, expanded = expanded, onExpandedChange = { expanded = it }),
                        onSearch = { _, _ -> }, onNavigateToTab = {}, onNavigateToPlaylistEntry = {},
                    )
                }
            }
        }
        val root = HardwareKeyInterceptingLayout(compose.activity).apply { addView(view) }
        compose.activity.setContentView(root)
        root.requestFocus()
        Unit
    }

    @After
    fun forgetKeys() = KeyboardFocus.onTouch()

    /** Moves the focus to the field as Tab does */
    private fun tabToField() {
        KeyboardFocus.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB))
        field.requestFocus()
        compose.waitForIdle()
        field.assertIsFocused()
    }

    @Test
    fun tabbingToItLeavesItClosedUntilSomethingIsTyped() {
        tabToField()
        assertFalse(expanded)

        field.performTextInput("w")
        compose.waitForIdle()
        assertTrue(expanded)
        assertEquals("w", query)
    }

    @Test
    fun tappingItOpensItEvenWhenTabHadFocusedIt() {
        tabToField()
        field.performClick()
        compose.waitForIdle()
        assertTrue(expanded)
    }

    @Test
    fun ctrlFAndCtrlKOpenIt() {
        for (key in listOf(KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_K)) {
            expanded = false
            compose.waitForIdle()
            compose.runOnUiThread { assertTrue(HardwareKeyEvents.dispatch(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, 0, KeyEvent.META_CTRL_ON))) }
            compose.waitForIdle()
            assertTrue(expanded)
        }
    }

    @Test
    fun ctrlFOpensItWhenTabHadFocusedIt() {
        tabToField()
        compose.runOnUiThread { HardwareKeyEvents.dispatch(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F, 0, KeyEvent.META_CTRL_ON)) }
        compose.waitForIdle()
        assertTrue(expanded)
    }
}
