package com.gbros.tabslite.ui.tab

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabText
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The tab as shown on a TV, drawn at a 1080p landscape size
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-xhdpi")
class TabOnTvTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun showsTheTitleAndTheStartOfTheTab() {
        compose.setContent {
            AppTheme {
                TabOnTvScreen(
                    TabOnTvContent(
                        title = "Wonderwall by Oasis",
                        blocks = listOf(TabContentBlock(TabText("Today is gonna be the day"), tab = false)),
                        fontSizeSp = 14f,
                        fontStyle = FontStyle.Modern,
                        notation = ChordNotation.English,
                        scrollBlock = 0f,
                    )
                )
            }
        }
        compose.onNodeWithText("Wonderwall by Oasis").assertIsDisplayed()
        compose.onNodeWithText("Today is gonna be the day").assertIsDisplayed()
    }
}
