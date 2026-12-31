package com.gbros.tabslite.ui.common

import com.gbros.tabslite.ui.home.NoHomeActions
import com.gbros.tabslite.ui.playlist.SwipeToRemove
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.material3.Text
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.performTouchInput
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.home.HomeNavigation
import com.gbros.tabslite.ui.home.HomeScreen
import com.gbros.tabslite.ui.home.HomeUiState
import com.gbros.tabslite.ui.search.TabsSearchBarState
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.tuner.CustomTuningEditor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Dialogs keep what was typed or changed when the activity is recreated, as on rotation
 */
@RunWith(RobolectricTestRunner::class)
class RotationStateTest {
    /** Shows the dialogs in an activity */
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun createPlaylistDialogKeepsItsFields() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { AppTheme { CreatePlaylistDialog(onConfirm = { _, _ -> }, onDismiss = {}) } }
        compose.onNodeWithText(compose.activity.getString(R.string.placeholder_playlist_title)).performTextInput("Campfire songs")

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Campfire songs").assertIsDisplayed()
    }

    @Test
    fun customTuningEditorKeepsItsEditedStrings() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            AppTheme {
                CustomTuningEditor(existing = null, initialInstrument = TunerInstrument.Guitar, useFlats = false, onSave = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("E2").assertIsDisplayed()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.tuner_action_raise_string, 1)).performClick()
        compose.onNodeWithText("F2").assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("F2").assertIsDisplayed()
    }

    @Test
    fun aSwipedAwaySongStillAsksWhetherToRemoveIt() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            AppTheme { SwipeToRemove(onRemove = {}, enabled = true, content = { Text("Wonderwall", Modifier.fillMaxWidth()) }) }
        }
        compose.onNodeWithText("Wonderwall").performTouchInput { swipeLeft() }
        val title = compose.activity.getString(R.string.playlist_entry_remove_confirm_title)
        compose.onNodeWithText(title).assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText(title).assertIsDisplayed()
    }

    @Test
    fun aSongThatCouldntBeRemovedComesBack() {
        compose.setContent {
            AppTheme { SwipeToRemove(onRemove = {}, enabled = true, content = { Text("Wonderwall", Modifier.fillMaxWidth()) }) }
        }
        compose.onNodeWithText("Wonderwall").performTouchInput { swipeLeft() }
        compose.onNodeWithText(compose.activity.getString(R.string.generic_action_delete)).performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText("Wonderwall").assertDoesNotExist()

        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText("Wonderwall").assertIsDisplayed()
    }

    @Test
    fun homeStaysOnThePagePickedInTheOtherLayout() {
        // not Compose state, so it only takes effect when the screen is made again, as when Android recreates the activity
        var size = IntSize(400, 800)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val window = object : WindowInfo {
                override val isWindowFocused = true
                override val containerSize = size
            }
            CompositionLocalProvider(LocalWindowInfo provides window, LocalDensity provides Density(1f)) {
                AppTheme {
                    HomeScreen(HomeUiState(), TabsSearchBarState(query = ""), NoHomeActions, NoHomeActions, HomeNavigation())
                }
            }
        }
        val playlists = compose.activity.getString(R.string.title_playlists_page)
        val popular = compose.activity.getString(R.string.title_popular_playlist)
        compose.onNodeWithText(popular).performClick()
        compose.waitForIdle()

        // opened out to a tablet's size, then folded again
        size = IntSize(1280, 800)
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(playlists).performClick()
        compose.waitForIdle()
        size = IntSize(400, 800)
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText(playlists).assertIsSelected()
    }

    @Test
    fun theQuestionAboutThePickedSongsStaysOpenInTheOtherLayout() {
        var size = IntSize(400, 800)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val window = object : WindowInfo {
                override val isWindowFocused = true
                override val containerSize = size
            }
            CompositionLocalProvider(LocalWindowInfo provides window, LocalDensity provides Density(1f)) {
                AppTheme {
                    val state = HomeUiState(selection = SongSelectionUiState(selectedEntryIds = setOf(1), canRemove = true))
                    HomeScreen(state, TabsSearchBarState(query = ""), NoHomeActions, NoHomeActions, HomeNavigation())
                }
            }
        }
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.action_remove_from_favorites)).performClick()
        val title = compose.activity.getString(R.string.favorites_remove_confirm_title)
        compose.onNodeWithText(title).assertIsDisplayed()

        size = IntSize(1280, 800)
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText(title).assertIsDisplayed()
    }
}
