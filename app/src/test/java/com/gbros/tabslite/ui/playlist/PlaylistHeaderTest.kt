package com.gbros.tabslite.ui.playlist

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The size of [PlaylistHeader], which stays in place above the songs */
@RunWith(RobolectricTestRunner::class)
class PlaylistHeaderTest {
    /** Shows the header */
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aLongDescriptionLeavesRoomForTheSongs() {
        val description = (1..30).joinToString("\n") { "Line $it" }
        compose.setContent {
            AppTheme { PlaylistHeader("Title", description, {}, {}, {}, {}) }
        }
        val field = compose.onNode(hasSetTextAction() and hasText("Line 1", substring = true))
        field.assertHeightIsAtLeast(96.dp)
        val height = field.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("the description is $height tall", height < 144.dp)
    }
}
