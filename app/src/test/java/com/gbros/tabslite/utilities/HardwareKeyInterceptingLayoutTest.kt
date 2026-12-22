package com.gbros.tabslite.utilities

import android.view.View
import android.widget.Button
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Whether [HardwareKeyInterceptingLayout] keeps focus itself or gives it to its content */
@RunWith(RobolectricTestRunner::class)
class HardwareKeyInterceptingLayoutTest {
    /** A layout that holds focus itself if [holdsFocus] */
    private fun layout(holdsFocus: Boolean) = HardwareKeyInterceptingLayout(ApplicationProvider.getApplicationContext(), holdsFocus)

    /** Adds a focusable button and lays this layout out 100 px square, since a view without a size can't have focus */
    private fun HardwareKeyInterceptingLayout.addContent(): Button = Button(context).also {
        it.isFocusableInTouchMode = true  // Robolectric is in touch mode, which a TV never is
        addView(it)
        measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY))
        layout(0, 0, 100, 100)
    }

    @Test
    fun onAPhoneItHoldsFocusForPageTurners() {
        val layout = layout(holdsFocus = true)
        layout.addContent()
        layout.requestFocus()
        assertTrue(layout.isFocused)
    }

    @Test
    fun onATvTheContentGetsFocusSoTheRemoteCanMoveIt() {
        val layout = layout(holdsFocus = false)
        val content = layout.addContent()
        layout.requestFocus()
        assertFalse(layout.isFocused)
        assertTrue(content.isFocused)
    }

    @Test
    fun holdingFocusDoesNotHighlightTheWholeApp() {
        // it fills the screen, so Android would draw its focus highlight over everything once a key is pressed
        assertFalse(layout(holdsFocus = true).defaultFocusHighlightEnabled)
    }
}
