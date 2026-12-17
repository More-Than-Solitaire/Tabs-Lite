package com.gbros.tabslite.ui.create

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.lang.reflect.Proxy

/**
 * Dragging a chord in the visual tab editor puts it above another letter. Text is measured for real (native graphics),
 * since where a chord goes depends on it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DragChordTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<Pair<String, List<Any?>>>()

    private fun setContent(markup: String) {
        val actions = Proxy.newProxyInstance(IDocumentEditorActions::class.java.classLoader, arrayOf(IDocumentEditorActions::class.java)) { _, method, args ->
            calls += method.name to args.orEmpty().toList()
            null
        } as IDocumentEditorActions
        compose.setContent {
            AppTheme { DocumentEditor(DocumentEditorState(EditorContent.fromMarkup(markup)), actions) }
        }
    }

    /** The chord above the text; the bar at the bottom offers it too */
    private fun chord() = compose.onAllNodesWithText("Gsus4").onFirst()

    private fun drops() = calls.filter { it.first == "moveChordTo" }.map { it.second }

    @Test
    fun aDraggedChordGoesWhereItIsDropped() {
        setContent("{ch:Gsus4}Today is gonna be the day\nthat they're gonna throw it back")

        chord().performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(width / 5f, 0f)) }
            up()
        }
        val (line, chordIndex, to) = drops().single()
        assertEquals(0, line)
        assertEquals(0, chordIndex)
        assertEquals(0, (to as DocPosition).line)
        assertTrue("dropped at $to", to.column > 0)
    }

    @Test
    fun aChordCanBeDraggedToAnotherLine() {
        setContent("{ch:Gsus4}Today is gonna be the day\nthat they're gonna throw it back")

        chord().performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, height * 0.3f)) }
            up()
        }
        assertEquals(DocPosition(1, 0), drops().single()[2])
    }

    @Test
    fun tappingAChordStillOpensItsMenu() {
        setContent("{ch:Gsus4}Today is gonna be the day")

        chord().performClick()
        compose.onNodeWithText("Move right", substring = true, ignoreCase = true).assertExists()
        assertEquals(emptyList<List<Any?>>(), drops())
    }
}
