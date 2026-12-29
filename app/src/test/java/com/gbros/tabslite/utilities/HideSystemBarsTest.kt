package com.gbros.tabslite.utilities

import android.graphics.Insets
import android.view.Window
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/** Hiding the system bars, in the sheets over the screen too, without anything moving */
@RunWith(RobolectricTestRunner::class)
class HideSystemBarsTest {
    /** Shows a screen and a sheet over it */
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Whether a swipe shows this window's bars for a moment, as only [HideSystemBars] and [KeepSystemBarsHidden] ask for */
    private val Window.barsAreHidden: Boolean
        get() = WindowCompat.getInsetsController(this, decorView).systemBarsBehavior == WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun aSheetKeepsTheBarsAsTheScreenUnderItHasThem() {
        var hidden by mutableStateOf(true)
        var sheetOpen by mutableStateOf(false)
        compose.setContent {
            HideSystemBars(hidden)
            if (sheetOpen) ModalBottomSheet(onDismissRequest = {}) {
                KeepSystemBarsHidden()
                Text("sheet")
            }
        }
        compose.waitForIdle()
        assertEquals(true, compose.activity.window.barsAreHidden)

        sheetOpen = true
        compose.waitForIdle()
        val sheet = ShadowDialog.getLatestDialog().window!!
        assertEquals(true, sheet.barsAreHidden)

        // autoscroll stopped under it
        hidden = false
        compose.waitForIdle()
        assertEquals(false, compose.activity.window.barsAreHidden)
        assertEquals(false, sheet.barsAreHidden)
    }

    @Test
    fun hiddenBarsKeepTheirRoomAndTheKeyboardItsOwn() {
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.NONE)
            .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), Insets.of(0, 100, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.NONE)
            .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 135))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 800))
            .build()

        val steady = insetsWithBarsShowing(insets)

        assertEquals(Insets.of(0, 100, 0, 0), steady.getInsets(WindowInsets.Type.statusBars()))
        assertEquals(Insets.of(0, 0, 0, 135), steady.getInsets(WindowInsets.Type.navigationBars()))
        assertEquals(Insets.of(0, 0, 0, 800), steady.getInsets(WindowInsets.Type.ime()))
    }
}
