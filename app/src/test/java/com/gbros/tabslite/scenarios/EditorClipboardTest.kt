package com.gbros.tabslite.scenarios

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextRange
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import com.gbros.tabslite.ui.create.DocumentEditor
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cutting, copying and pasting in the visual editor's real text field, which only puts the text on the clipboard. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalTestApi::class)
class EditorClipboardTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Shows the editor. */
    @get:Rule
    val compose = createComposeRule()

    /** The editor's text field. */
    private val field get() = compose.onNode(hasSetTextAction())

    /** Shows the editor on [markup], as the create tab screen does. */
    private fun TestApp.editorOf(markup: String): TestCreateTabScreen {
        val screen = newCreateTab(importFile = { markup })
        screen.state.shown()
        compose.setContent {
            val state by screen.state.collectAsState()
            AppTheme { DocumentEditor(state.editor, screen) }
        }
        field.requestFocus()
        return screen
    }

    /** Selects [text] in the editor. */
    private fun select(screen: TestCreateTabScreen, text: String) {
        val content = screen.state.value.editor.content
        val start = content.textOf(content.sections.first()).indexOf(text)
        field.performTextInputSelection(TextRange(start, start + text.length))
        compose.waitForIdle()
    }

    /** Puts the cursor at [offset]. */
    private fun moveTo(offset: Int) {
        field.performTextInputSelection(TextRange(offset))
        compose.waitForIdle()
    }

    @Test
    fun cutLinesArePastedWithTheirChords() = app.scenario {
        val screen = editorOf("[tab]{ch:C}one {ch:F}two[/tab]\n[tab]{ch:G}three[/tab]")
        select(screen, "one two\n")
        field.performSemanticsAction(SemanticsActions.CutText)
        compose.waitForIdle()
        assertEquals("[tab]{ch:G}three[/tab]", screen.state.shown().content)

        moveTo(0)
        field.performSemanticsAction(SemanticsActions.PasteText)
        compose.waitForIdle()
        assertEquals("[tab]{ch:C}one {ch:F}two[/tab]\n[tab]{ch:G}three[/tab]", screen.state.shown().content)
    }

    @Test
    fun copiedWordsPastedOverOthersBringTheirChords() = app.scenario {
        val screen = editorOf("[tab]{ch:C}one {ch:F}two[/tab]\n[tab]{ch:G}three[/tab]")
        select(screen, "one two")
        field.performSemanticsAction(SemanticsActions.CopyText)
        compose.waitForIdle()
        select(screen, "three")
        field.performSemanticsAction(SemanticsActions.PasteText)
        compose.waitForIdle()
        assertEquals("[tab]{ch:C}one {ch:F}two[/tab]\n[tab]{ch:C}one {ch:F}two[/tab]", screen.state.shown().content)
    }

    @Test
    fun chordsCopiedFromOneTabArePastedInAnother() = app.scenario {
        val song = "[Verse]\n[tab]{ch:C}one {ch:F}two[/tab]"
        val copiedFrom = editorOf(song)
        select(copiedFrom, "[Verse]\none two")
        field.performSemanticsAction(SemanticsActions.CopyText)
        compose.waitForIdle()

        val pastedIn = newCreateTab()
        pastedIn.writeInEditor("[Verse]\none two")
        assertEquals(song, pastedIn.state.shown().content)
    }
}
