package com.gbros.tabslite.ui.tab

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.gbros.tabslite.data.tab.TabText
import com.gbros.tabslite.data.tab.TextMark

/**
 * The text to draw for a [TabText]: its marks as styles and its links as link annotations (with no
 * click handler, so they open with the screen's `LocalUriHandler`). Chords aren't part of it;
 * [TabContentBlockView] draws a button over each one.
 */
fun TabText.toAnnotatedString(): AnnotatedString = buildAnnotatedString {
    append(text)
    for (mark in marks) {
        val style = when (mark.mark) {
            TextMark.Hidden -> SpanStyle(color = Color.Transparent)
        }
        addStyle(style, mark.start, mark.end)
    }
    for (link in links) {
        addLink(LinkAnnotation.Url(link.url), link.start, link.end)
    }
}
