package com.gbros.tabslite.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class TabContentTest {
    /**
     * The text, `[tab]` flag and monospace flag of each rendered block
     */
    private fun blocks(content: String): List<Triple<String, Boolean, Boolean>> {
        return TabContent(urlHandler = {}, content = content).contentBlocks.map { Triple(it.content.text, it.tab, it.monospace) }
    }

    @Test
    fun multiLineTabBlockIsMonospace() {
        val content = "[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]"
        assertEquals(
            listOf(
                Triple("[Solo]", false, false),
                Triple("e|--------3-0----|\nB|-1-0-1---------|", true, true),
            ),
            blocks(content)
        )
    }

    @Test
    fun windowsLineEndingsCountAsMultipleLines() {
        val content = "[tab]G     3-5-5-4-3-3\r\nB     7-9-9-8-7-7[/tab]"
        assertEquals(true, blocks(content).single().third)
    }

    @Test
    fun singleLineTabBlockKeepsChosenFont() {
        val content = "[tab]We're just {ch:Am/E}two lost souls[/tab]\n[tab]  {ch:G}year after year[/tab]"
        assertEquals(listOf(false, false), blocks(content).map { it.third })
    }

    @Test
    fun surroundingLineBreaksDoNotMakeABlockMonospace() {
        val content = "[tab]\n\nThe same old {ch:Am}fears\n\n[/tab]"
        assertEquals(false, blocks(content).single().third)
    }

    @Test
    fun textOutsideTabBlocksIsNeverMonospace() {
        val content = "e|-----0-----|\nB|-----1-----|"
        assertEquals(listOf(Triple(content, false, false)), blocks(content))
    }
}
