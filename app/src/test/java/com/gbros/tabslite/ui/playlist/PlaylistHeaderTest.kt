package com.gbros.tabslite.ui.playlist

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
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

    @Test
    fun theSongControlsStayClearOfANavigationBarAtTheSide() {
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 60, 0)).build()
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                AppTheme {
                    PlaylistHeader(
                        "Title", "Description", {}, {}, {}, {},
                        controlsBesideDescription = true,
                        songControls = { Text("Sort", modifier = Modifier.fillMaxWidth()) },
                    )
                }
            }
        }
        val room = with(compose.density) { 60.toDp() }
        val screen = compose.onAllNodes(isRoot())[0].getUnclippedBoundsInRoot()
        val controls = compose.onNodeWithText("Sort").getUnclippedBoundsInRoot()
        assertTrue("the controls end at ${controls.right} of ${screen.right}", controls.right <= screen.right - room)
    }
}
