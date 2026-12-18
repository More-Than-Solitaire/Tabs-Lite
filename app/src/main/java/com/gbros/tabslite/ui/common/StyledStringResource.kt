package com.gbros.tabslite.ui.common

import android.graphics.Typeface
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/** A string resource with its `<b>` and `<i>` tags kept as bold and italic text (`stringResource` drops them) */
@Composable
fun styledStringResource(@StringRes id: Int): AnnotatedString {
    val resources = LocalResources.current
    return remember(id, resources) { resources.getText(id).toAnnotatedString() }
}

/** This text with its bold and italic [StyleSpan]s as styles; other spans are dropped */
private fun CharSequence.toAnnotatedString(): AnnotatedString = buildAnnotatedString {
    val text = this@toAnnotatedString
    append(text.toString())
    if (text !is Spanned) return@buildAnnotatedString
    for (span in text.getSpans(0, text.length, StyleSpan::class.java)) {
        val style = when (span.style) {
            Typeface.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
            Typeface.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
            Typeface.BOLD_ITALIC -> SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
            else -> continue
        }
        addStyle(style, text.getSpanStart(span), text.getSpanEnd(span))
    }
}
