package com.gbros.tabslite.viewmodel

import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withAnnotation
import androidx.compose.ui.text.withStyle
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TablatureDetector
import com.gbros.tabslite.utilities.TAG

class TabContent(private val urlHandler: (String) -> Unit, content: String){
    val contentBlocks: List<TabContentBlock>
    val chords: Set<String>

    init {
        val processedResult = processTabContent(content)
        this.contentBlocks = processedResult.first
        this.chords = processedResult.second
    }

    //region Process Tab Content

    /**
     * Word wrap, style, and annotate a given tab.  Does not add click functionality, but adds an annotation around
     * every chord with tag "chord"
     */
    @OptIn(ExperimentalTextApi::class)
    private fun processTabContent(tabContent: String): Pair<List<TabContentBlock>, Set<String>> {
        val tagPattern = Regex("\\[tab](.*?)\\[/tab]", RegexOption.DOT_MATCHES_ALL)
        val chordsSet = mutableSetOf<String>()
        val contentBlocks = mutableListOf<TabContentBlock>()

        var lastIndex = 0
        tagPattern.findAll(tabContent).forEach { matchResult ->
            // Process text before the match (outside [tab] block)
            val beforeText = tabContent.substring(lastIndex, matchResult.range.first).trim()
            if (beforeText.isNotEmpty()) {
                val beforeBlock = buildContentBlock(beforeText, chordsSet, inline = true)
                contentBlocks.addAll(splitOutTablature(beforeBlock, tab = false))
            }

            // Process the content inside the [tab] block
            val tabBlockContent = matchResult.groupValues[1].trim()
            if (tabBlockContent.isNotEmpty()) {
                val tabBlock = buildContentBlock(tabBlockContent, chordsSet, inline = false)
                contentBlocks.addAll(splitOutTablature(tabBlock, tab = true))
            }

            lastIndex = matchResult.range.last + 1
        }

        // Process any remaining text after the last match (outside [tab] block)
        if (lastIndex < tabContent.length) {
            val remainingText = tabContent.substring(lastIndex).trim()
            if (remainingText.isNotEmpty()) {
                val remainingBlock = buildContentBlock(remainingText, chordsSet, inline = true)
                contentBlocks.addAll(splitOutTablature(remainingBlock, tab = false))
            }
        }

        return Pair(contentBlocks, chordsSet)
    }

    /**
     * Split any tablature (see [TablatureDetector]) out of a block into its own blocks so it can be
     * rendered in a monospace font. The pieces keep their annotations, and the line breaks between
     * them are dropped, the same as the trimmed breaks between other blocks.
     */
    private fun splitOutTablature(block: AnnotatedString, tab: Boolean): List<TabContentBlock> {
        val text = block.text

        // start (inclusive) and end (exclusive, before the line break) of each line
        val lineStarts = mutableListOf(0)
        text.forEachIndexed { index, c -> if (c == '\n') lineStarts.add(index + 1) }
        val lineEnds = lineStarts.mapIndexed { index, _ ->
            if (index + 1 < lineStarts.size) lineStarts[index + 1] - 1 else text.length
        }
        val lines = lineStarts.indices.map { text.substring(lineStarts[it], lineEnds[it]).trimEnd('\r') }

        val tablatureRuns = TablatureDetector.findTablatureRuns(lines) { lineIndex ->
            // lines with chords need the chord spacing of the surrounding content
            block.getStringAnnotations(CHORD_ANNOTATION_TAG, lineStarts[lineIndex], lineEnds[lineIndex]).isEmpty()
        }
        if (tablatureRuns.isEmpty()) return listOf(TabContentBlock(block, tab))

        val blocks = mutableListOf<TabContentBlock>()
        fun addLines(firstLine: Int, lastLine: Int, tablature: Boolean) {
            val piece = block.subSequence(lineStarts[firstLine], lineEnds[lastLine])
            val isEmpty = piece.text.isBlank() && piece.getStringAnnotations(CHORD_ANNOTATION_TAG, 0, piece.length).isEmpty()
            if (!isEmpty) blocks.add(TabContentBlock(piece, tab, tablature))
        }

        var nextLine = 0
        for (run in tablatureRuns) {
            if (run.first > nextLine) addLines(nextLine, run.first - 1, tablature = false)
            addLines(run.first, run.last, tablature = true)
            nextLine = run.last + 1
        }
        if (nextLine < lines.size) addLines(nextLine, lines.lastIndex, tablature = false)

        return blocks
    }

    /**
     * Build an AnnotatedString block with chord annotations and hyperlinks
     */
    @OptIn(ExperimentalTextApi::class)
    private fun buildContentBlock(content: String, chordsSet: MutableSet<String>, inline: Boolean): AnnotatedString {
        return buildAnnotatedString {
            appendChordContent(content, this, chordsSet, inline)

            // Add active hyperlinks
            val hyperlinks = getHyperLinks(this.toAnnotatedString().text)
            for (hyperlink in hyperlinks) {
                // group 1 is the link itself, without the non-word character the pattern may match before it
                val linkGroup = hyperlink.groups[1] ?: continue
                this.addLink(
                    LinkAnnotation.Url(normalizeUrl(linkGroup.value), linkInteractionListener = {
                        openUrl((it as LinkAnnotation.Url).url)
                    }),
                    linkGroup.range.first,
                    linkGroup.range.last + 1
                )
            }
        }
    }
    /**
     * Represents a found chord match, including its start and end indices in the original text,
     * and the extracted chord name.
     */
    private data class ChordMatch(val start: Int, val end: Int, val chordName: String)

    /**
     * Finds the next occurrence of a chord tag (either [ch]...[/ch] or {ch:...}) starting from
     * a given index.
     * @param text The text to search within.
     * @param startIndex The index to start the search from.
     * @return A [ChordMatch] object if a chord is found, or null otherwise.
     */
    private fun findNextChordMatch(text: CharSequence, startIndex: Int): ChordMatch? {
        val newStartTag = "{ch:"
        val newEndTag = "}"

        val nextNewStart = text.indexOf(newStartTag, startIndex)

        // If no chords found at all
        if (nextNewStart == -1) {
            return null
        }

        // New format is first or only one
        val firstIndex = nextNewStart
        val endIndex = text.indexOf(newEndTag, firstIndex + newStartTag.length)
        if (endIndex == -1) {
            Log.w(TAG, "Couldn't find closing $newEndTag tag for chord starting at position $firstIndex")
            return null // Malformed tag, skip this one
        }
        val chordName = text.subSequence(firstIndex + newStartTag.length, endIndex).toString()
        return ChordMatch(firstIndex, endIndex + newEndTag.length, chordName)
    }

    /**
     * Annotate, style, and append a line with chords to the given annotated string builder
     */
    @OptIn(ExperimentalTextApi::class)
    private fun appendChordContent(content: CharSequence, builder: AnnotatedString.Builder, chords: MutableSet<String>, inline: Boolean = false) {
        var currentIndex = 0 // the index of the last already-consumed character in text

        while (true) {
            val chordMatch = findNextChordMatch(content, currentIndex) ?: break // No more chords found in the line

            // Append any non-chord text before the current chord
            builder.append(content.subSequence(currentIndex, chordMatch.start))

            currentIndex = chordMatch.end
            chords.add(chordMatch.chordName)

            // get the next character after the chord tag. This is what we will attach the chord annotation to
            var nextContentCharacter = content.elementAtOrNull(currentIndex)
            if (inline || nextContentCharacter == null || nextContentCharacter == '{') {
                nextContentCharacter = ' ' // chord tags should be ignored; use a space as the character to put the chord annotation on
            } else {
                currentIndex++ // consume the next character
            }

            // Append the next character, annotated with the chord
            val annotationPrefix = if (inline) ("{il}") else ""
            builder.withAnnotation(CHORD_ANNOTATION_TAG, annotationPrefix + chordMatch.chordName) {
                if (inline) {
                    // leave content for the button to cover so the spacing isn't weird
                    withStyle(SpanStyle().copy(color = Color.Transparent)) {
                        append(chordMatch.chordName)
                    }
                    append('\u00A0')  // non-breaking space to give room for button padding
                } else {
                    append(nextContentCharacter)
                }
            }
        }

        // Append any remaining non-chords after the last chord (or the entire line if no chords were found)
        builder.append(content.substring(currentIndex))
    }

    private fun getHyperLinks(s: String): Sequence<MatchResult> {
        return URL_PATTERN.findAll(s)
    }

    /**
     * Open a link from the tab content. Links without a scheme (e.g. www.example.com) can't be
     * resolved by any activity, and the device may have no app for the link at all, so failures
     * are logged instead of crashing.
     */
    private fun openUrl(url: String) {
        try {
            urlHandler(normalizeUrl(url))
        } catch (ex: IllegalArgumentException) {
            // AndroidUriHandler wraps ActivityNotFoundException in an IllegalArgumentException
            Log.w(TAG, "Couldn't open link '$url'", ex)
        } catch (ex: SecurityException) {
            // the default handler for this link is an activity that isn't exported
            Log.w(TAG, "Not allowed to open link '$url'", ex)
        }
    }

    //endregion Process Tab Content

    companion object {
        private const val CHORD_ANNOTATION_TAG = "chord"

        private val URL_PATTERN = Regex(
            "(?:^|\\W)(((ht|f)tp(s?)://|www\\.)"
                    + "(([\\w\\-]+\\.)+([\\w\\-.~]+/?)*"
                    + "[\\p{Alnum}.,%_=?&#\\-+()\\[\\]*$~@!:/{};']*))",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL)
        )

        private val SCHEME_PATTERN = Regex("^[a-z][a-z0-9+.\\-]*://", RegexOption.IGNORE_CASE)

        /**
         * Trim the link and add an https:// scheme if it has none (e.g. www.example.com)
         */
        internal fun normalizeUrl(url: String): String {
            val trimmed = url.trim()
            return if (SCHEME_PATTERN.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        }
    }
}