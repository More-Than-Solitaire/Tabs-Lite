package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.FontStyle
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabContent
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tab screen with the song in columns, on a phone in landscape */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w891dp-h411dp-land")
class TabColumnsTest {
    /** Shows the tab screen. The v2 rule, as v1 would carry on fitting the song on the thread that measured it, not the main one */
    @get:Rule
    val compose = createComposeRule()

    /** Forty lines of lyrics, each with a chord of its own */
    private val content = TabContent((1..40).joinToString("\n") { "[tab]{ch:${chord(it)}}line $it[/tab]" }).contentBlocks

    /** What the screen shows */
    private var state by mutableStateOf(
        TabUiState(
            loadingState = LoadingState.Success,
            tab = Tab("1", songName = "Creep", artistName = "Radiohead", version = 2),
            content = content,
            fontSizeSp = 16f,
            songColumns = SongColumns.Two,
            chords = TabChordsUiState(pinnedInLandscape = false),
        )
    )

    /** How far the tab is scrolled */
    private val scrollState = LazyListState()

    /** The chords tapped */
    private val tapped = mutableListOf<String>()

    /** The chord over line [line], which differs from its neighbors' */
    private fun chord(line: Int) = listOf("A", "B", "C", "D", "E", "F", "G")[line / 7] + listOf("", "m", "7", "m7", "sus4", "dim", "6")[line % 7]

    /** Shows the screen */
    private fun open(actions: TabActions = NoTabActions) {
        val chordActions = object : TabChordActions {
            override fun onChordClick(chord: String, original: String?) {
                tapped += chord
            }
        }
        compose.setContent {
            AppTheme { TabScreen(state = state, actions = actions, scrollState = scrollState, chordActions = chordActions) }
        }
        compose.waitForIdle()
    }

    /** The lyrics of line [line], which are laid out */
    private fun line(line: Int): SemanticsNodeInteraction = compose.onNodeWithText("line $line")

    /** Whether line [line] is in the second column */
    private fun inSecondColumn(line: Int) = line(line).getUnclippedBoundsInRoot().left > 200.dp

    /** The first line in the second column */
    private fun firstInSecondColumn() = (1..40).first { inSecondColumn(it) }

    @Test
    fun theSecondColumnCarriesOnWhereTheFirstEnds() {
        open()
        val first = firstInSecondColumn()

        assertTrue("the first column has some lines, below the title", first > 2)
        assertTrue(line(first).getUnclippedBoundsInRoot().top < 100.dp)
        assertTrue(line(first - 1).getUnclippedBoundsInRoot().bottom > 300.dp)
        assertEquals(line(1).getUnclippedBoundsInRoot().left, line(2).getUnclippedBoundsInRoot().left)
    }

    @Test
    fun chordsInTheSecondColumnCanBeTapped() {
        open()
        val line = firstInSecondColumn() + 2
        compose.onNodeWithText(chord(line)).performClick()
        assertEquals(listOf(chord(line)), tapped)
    }

    @Test
    fun aTappedChordsPanelLeavesTheSongInColumns() {
        open()
        val line = firstInSecondColumn()
        state = state.copy(chordDetails = ChordDetailsUiState("Am"))
        compose.waitForIdle()

        assertTrue(inSecondColumn(line))
        assertEquals(0, scrollState.firstVisibleItemIndex)
    }

    @Test
    fun theSecondColumnScrollsTheTabAndLinesMoveOnToTheFirst() {
        open()
        val line = firstInSecondColumn()
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) }
        compose.waitForIdle()

        assertTrue(scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 0)
        assertFalse(inSecondColumn(line))
    }

    @Test
    fun theTabEndsAtTheEndOfTheLastColumn() {
        open()
        compose.runOnIdle { runBlocking { scrollState.scrollToItem(41) } }
        compose.waitForIdle()

        assertFalse(scrollState.canScrollForward)
        assertTrue(inSecondColumn(40))
        assertTrue(line(40).getUnclippedBoundsInRoot().bottom < 411.dp)
    }

    @Test
    fun aVerseCutByTheEndOfAColumnCanBeTappedInBoth() {
        // one block of lines that have to stay lined up, taller than the screen
        state = state.copy(content = TabContent("[tab]" + (1..20).joinToString("\n") { "{ch:${chord(it)}}line $it" } + "[/tab]").contentBlocks)
        open()

        // both copies are of all of it, so each chord is twice, and one of them is on the screen
        for (line in listOf(2, 10)) {
            val shown = compose.onAllNodes(hasText(chord(line))).fetchSemanticsNodes()
                .map { it.positionInRoot + Offset(it.size.width / 2f, it.size.height / 2f) }
                .single { it.y > 0 && it.y < compose.onRoot().fetchSemanticsNode().size.height - 60 }
            compose.onRoot().performTouchInput { click(shown) }
        }
        assertEquals(listOf(chord(2), chord(10)), tapped)
    }

    @Test
    fun theTabIsInOneColumnWhenItsTextIsTooBigForTwo() {
        state = state.copy(songColumns = SongColumns.Auto, fontSizeSp = 30f)
        open()
        assertEquals(compose.onRoot().fetchSemanticsNode().size.height, scrollState.layoutInfo.viewportSize.height)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun aPhoneInPortraitHasOneColumn() {
        state = state.copy(songColumns = SongColumns.Three)
        open()
        assertEquals(scrollState.layoutInfo.viewportSize.height, compose.onRoot().fetchSemanticsNode().size.height)
        assertEquals(line(1).getUnclippedBoundsInRoot().left, line(10).getUnclippedBoundsInRoot().left)
    }

    @Test
    fun theChordBeingPlayedMovesToTheFirstColumn() = assertFollowed()

    @Test
    fun theLyricsOfTheChordBeingPlayedMoveToTheFirstColumnWhenChordsAreHidden() {
        state = state.copy(viewMode = TabViewMode.LyricsOnly, content = TabViewMode.LyricsOnly.blocks(content, state.chords.chordNotation))
        assertFollowed()
    }

    /** Plays a chord that starts out in the second column or below it, and checks it's scrolled to where it's read in the first */
    private fun assertFollowed() {
        val sequence = ChordSequence.from(content)
        val line = 20
        state = state.copy(
            autoscroll = AutoscrollUiState(paused = false, mode = AutoscrollMode.FollowChords, canFollowChords = true),
            chordSequence = sequence,
            currentChord = sequence.events[1],
        )
        open()
        // first a chord that's in the second column already, whose place on the screen isn't its place in the list
        val inSecond = firstInSecondColumn() + 1
        state = state.copy(currentChord = sequence.events[inSecond - 1])
        compose.waitForIdle()
        assertFalse(inSecondColumn(inSecond))
        state = state.copy(currentChord = sequence.events[line - 1])
        compose.waitForIdle()

        val bounds = line(line).getUnclippedBoundsInRoot()
        assertFalse(inSecondColumn(line))
        assertTrue("$bounds should be about a third of the way down", bounds.top > 80.dp && bounds.bottom < 230.dp)
    }

    @Test
    @Config(qualifiers = "sw800dp-w800dp-h1280dp-port")
    fun aTabletInPortraitHasColumnsWithThePinnedChordsBesideThem() {
        state = state.copy(chords = TabChordsUiState(pinnedInPortrait = true))
        open()

        assertTrue(inSecondColumn(firstInSecondColumn()))
        // the first line comes right after the header: the chords aren't in the list
        assertEquals(1 + content.size + 1, scrollState.layoutInfo.totalItemsCount)
    }

    /** Opens the Text and layout sheet from the menu */
    private fun openSheet() {
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Text and layout").performClick()
        compose.waitForIdle()
    }

    @Test
    fun columnsThatDontFitAreGreyedOut() {
        state = state.copy(songColumns = SongColumns.Three)
        open()
        openSheet()

        compose.onNodeWithText("2").assertIsEnabled()
        // still picked, for when there's room
        compose.onNodeWithText("3").assertIsNotEnabled().assertIsSelected()
        compose.onNodeWithText("Auto").assertIsEnabled()
        compose.onNodeWithText("More columns fit on a wider screen").assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun aPhoneInPortraitOnlyHasRoomForOne() {
        open()
        openSheet()

        compose.onNodeWithText("1").assertIsEnabled()
        compose.onNodeWithText("2").assertIsNotEnabled().assertIsSelected()
        compose.onNodeWithText("3").assertIsNotEnabled()
    }

    /** Actions that show the size the song fits at, as the ViewModel does, and add it to [sizes] */
    private fun fitActions(sizes: MutableList<Float?>) = object : TabActions {
        override fun onFitSongOnPageChange(fit: Boolean) {
            state = state.copy(fitSongOnPage = fit)
        }

        override fun onFitTextSize(fontSizeSp: Float?) {
            sizes += fontSizeSp
            state = state.copy(fontSizeSp = fontSizeSp ?: state.fontSizeSp, songTooLongToFit = fontSizeSp == null)
        }
    }

    /** Whether all of a song of [lines] lines is on the screen, in two columns */
    private fun assertAllShown(lines: Int) {
        assertTrue(line(1).getUnclippedBoundsInRoot().top >= 0.dp)
        assertTrue(inSecondColumn(lines))
        assertTrue(line(lines).getUnclippedBoundsInRoot().bottom <= 411.dp)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun turningOnFittingShowsTheWholeSong() {
        state = state.copy(content = content.take(24))
        val sizes = mutableListOf<Float?>()
        open(fitActions(sizes))
        openSheet()
        compose.onNodeWithText("Fit song on page").performClick()
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 10_000) { sizes.isNotEmpty() }
        // it scrolls to the song only once the text has its new size
        compose.waitUntil(timeoutMillis = 10_000) { scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 0 }
        compose.waitForIdle()

        assertTrue("$sizes", sizes.last()!! in TabSettings.FONT_SIZES_SP.start..15.9f)
        assertAllShown(24)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aSongOpenedWithFittingOnIsFittedBelowItsTitleAndAgainWhenItChanges() {
        state = state.copy(content = content.take(24), fitSongOnPage = true)
        val sizes = mutableListOf<Float?>()
        open(fitActions(sizes))
        compose.waitUntil(timeoutMillis = 10_000) { sizes.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(0, scrollState.firstVisibleItemIndex)
        assertEquals(0, scrollState.firstVisibleItemScrollOffset)
        val first = sizes.last()!!

        runBlocking { scrollState.scrollToItem(1) }
        compose.waitForIdle()
        assertEquals("scrolling doesn't change the size", listOf<Float?>(first), sizes.distinct())
        assertAllShown(24)

        state = state.copy(content = content.take(34))
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 10_000) { sizes.last() != first }
        compose.waitForIdle()
        assertTrue("$sizes", sizes.last()!! < first)
        assertAllShown(34)
    }

    @Test
    fun aSongThatCantFitSaysSo() {
        val sizes = mutableListOf<Float?>()
        state = state.copy(content = TabContent((1..400).joinToString("\n") { "[tab]line $it[/tab]" }).contentBlocks)
        open(fitActions(sizes))
        openSheet()
        compose.onNodeWithText("Fit song on page").performClick()
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 10_000) { sizes.isNotEmpty() }
        compose.waitForIdle()

        assertEquals(null, sizes.last())
        compose.onNodeWithText("This song is too long to fit on the page").assertExists()
    }

    // text is only really laid out with native graphics
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun blocksAreMeasuredAsTallAsTheyAreShown() = assertMeasuredAsShown(compactSpacing = false)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactBlocksAreMeasuredAsTallAsTheyAreShown() = assertMeasuredAsShown(compactSpacing = true)

    /** Checks that [TabContentMeasurer] agrees with how tall blocks of every kind are on the screen */
    private fun assertMeasuredAsShown(compactSpacing: Boolean) {
        val blocks = TabContent(
            "[Verse]\n[tab]{ch:Am7}Some lyrics {ch:Cadd9}long enough that they have to wrap {ch:G}onto another line of the column or two[/tab]\n" +
                "Just words\n\n\nand {ch:G} more\n[tab]{ch:G}  {ch:D}\ne|--3--|\nB|--3--|\nG|--0--|[/tab]\n[tab]e|${"-".repeat(70)}|\nB|${"-".repeat(70)}|[/tab]"
        ).contentBlocks
        val shown = IntArray(blocks.size)
        val measured = mutableListOf<Int?>()
        compose.setContent {
            val measurer = TabContentMeasurer(rememberTextMeasurer(), LocalDensity.current, FontStyle.Modern, ChordNotation.English, compactSpacing)
            Column(Modifier.width(300.dp)) {
                blocks.forEachIndexed { i, block ->
                    Box(Modifier.onSizeChanged { shown[i] = it.height }) { TabContentBlockView(block = block, fontSizeSp = 13f, fontStyle = FontStyle.Modern, compactSpacing = compactSpacing) {} }
                }
            }
            val width = with(LocalDensity.current) { 300.dp.roundToPx() }
            measured.clear()
            blocks.mapTo(measured) { measurer.height(it, 13f, width) }
        }
        compose.waitForIdle()

        assertTrue(blocks.any { it.monospace } && blocks.any { it.tab && !it.monospace })
        // one that has to scroll sideways doesn't fit at all
        assertEquals(null, measured.last())
        assertEquals(shown.toList().dropLast(1), measured.dropLast(1))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactSpacingHalvesTheBlankLinesInPlainText() {
        fun block(blankLines: Int) = TabContent("Just words" + "\n".repeat(blankLines + 1) + "and {ch:G} more").contentBlocks.single()
        val heights = mutableMapOf<Pair<Int, Boolean>, Int>()
        var lineHeight = 0f
        var compactLineHeight = 0f
        compose.setContent {
            val textMeasurer = rememberTextMeasurer()
            lineHeight = with(LocalDensity.current) { 24.sp.toPx() }
            compactLineHeight = with(LocalDensity.current) { 20.8.sp.toPx() }
            for (compact in listOf(false, true)) for (blankLines in 0..3) {
                val measurer = TabContentMeasurer(textMeasurer, LocalDensity.current, FontStyle.Modern, ChordNotation.English, compact)
                heights[blankLines to compact] = measurer.height(block(blankLines), 16f, 1000)!!
            }
        }
        compose.waitForIdle()

        for (blankLines in 1..3) {
            assertEquals(blankLines * lineHeight, (heights.getValue(blankLines to false) - heights.getValue(0 to false)).toFloat(), 2f)
            assertEquals(blankLines * compactLineHeight / 2, (heights.getValue(blankLines to true) - heights.getValue(0 to true)).toFloat(), 6f)
        }
    }
}
