package com.gbros.tabslite.ui.tab

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import com.gbros.tabslite.data.tab.TabContent
import org.junit.Assert.assertEquals
import org.junit.Test

class TabTextAnnotatedStringTest {
    @Test
    fun hiddenTextIsTransparent() {
        val text = TabContent("Intro: {ch:G}").contentBlocks.single().content.toAnnotatedString()
        assertEquals("Intro: G ", text.text)
        val style = text.spanStyles.single()
        assertEquals(Color.Transparent, style.item.color)
        assertEquals(7 to 8, style.start to style.end)
    }

    @Test
    fun linksBecomeUrlAnnotations() {
        val text = TabContent("See www.example.com").contentBlocks.single().content.toAnnotatedString()
        val link = text.getLinkAnnotations(0, text.length).single()
        assertEquals("https://www.example.com", (link.item as LinkAnnotation.Url).url)
        assertEquals(4 to 19, link.start to link.end)
    }
}
