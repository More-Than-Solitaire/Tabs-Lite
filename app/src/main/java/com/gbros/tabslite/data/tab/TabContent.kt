package com.gbros.tabslite.data.tab

import com.gbros.tabslite.utilities.AppLog
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withAnnotation
import androidx.compose.ui.text.withStyle
import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordSimplifier
import com.gbros.tabslite.utilities.TAG

/**
 * Tab content (with `{ch:...}` chord tags) split into blocks to show, with each chord annotated
 * and links added. Links have no click handler of their own, so they open with the screen's
 * `LocalUriHandler`.
 *
 * Chord annotations and [chords] always hold English names; [notation] only sets the width kept
 * for inline chords, so it matches the name drawn over it.
 */
class TabContent(content: String, private val notation: ChordNotation = ChordNotation.English) {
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

        // whether a blank line has been skipped since the last block: songs without [Verse] headings only mark
        // where one verse ends with a blank line between their [tab] lines
        var blankLineBefore = false

        fun addOutsideText(raw: String) {
            val text = raw.trim()
            if (text.isEmpty()) {
                blankLineBefore = blankLineBefore || hasBlankLine(raw)
                return
            }
            blankLineBefore = blankLineBefore || hasBlankLine(raw.takeWhile { it.isWhitespace() })
            val block = buildContentBlock(text, chordsSet, inline = true)
            contentBlocks.add(TabContentBlock(block, tab = false, spaceBefore = blankLineBefore && contentBlocks.isNotEmpty()))
            blankLineBefore = hasBlankLine(raw.takeLastWhile { it.isWhitespace() })
        }

        var lastIndex = 0
        tagPattern.findAll(tabContent).forEach { matchResult ->
            // Process text before the match (outside [tab] block)
            addOutsideText(tabContent.substring(lastIndex, matchResult.range.first))

            // Process the content inside the [tab] block
            val tabBlockContent = matchResult.groupValues[1].trim()
            if (tabBlockContent.isNotEmpty()) {
                val tabBlock = buildContentBlock(tabBlockContent, chordsSet, inline = false)
                // several lines in one [tab] block (tablature, chord charts) only line up in a monospace font
                contentBlocks.add(
                    TabContentBlock(
                        tabBlock,
                        tab = true,
                        monospace = tabBlock.text.contains('\n'),
                        spaceBefore = blankLineBefore && contentBlocks.isNotEmpty()
                    )
                )
                blankLineBefore = false
            } else {
                blankLineBefore = blankLineBefore || hasBlankLine(matchResult.groupValues[1])
            }

            lastIndex = matchResult.range.last + 1
        }

        // Process any remaining text after the last match (outside [tab] block)
        if (lastIndex < tabContent.length) {
            addOutsideText(tabContent.substring(lastIndex))
        }

        return Pair(contentBlocks, chordsSet)
    }

    /** Whether [whitespace] holds an empty line, that is two line breaks with only spaces between them. */
    private fun hasBlankLine(whitespace: String): Boolean = BLANK_LINE_PATTERN.containsMatchIn(whitespace)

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
                    LinkAnnotation.Url(normalizeUrl(linkGroup.value)),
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
            AppLog.w(TAG, "Couldn't find closing $newEndTag tag for chord starting at position $firstIndex")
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
            builder.withAnnotation("chord", annotationPrefix + chordMatch.chordName) {
                if (inline) {
                    // leave content for the button to cover so the spacing isn't weird
                    withStyle(SpanStyle().copy(color = Color.Transparent)) {
                        append(notation.display(chordMatch.chordName))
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

    //endregion Process Tab Content

    companion object {
        private val CHORD_TAG = Regex("\\{ch:([^}]+?)\\}")
        private val BLANK_LINE_PATTERN = Regex("\\n[ \\t\\r]*\\n")

        /**
         * Transpose [content] by [halfSteps]: its chords, and the fret numbers in its tablature.
         * Chords are written with flats if [useFlats], otherwise with sharps.
         */
        fun transpose(content: String, halfSteps: Int, useFlats: Boolean): String =
            CHORD_TAG.replace(TablatureTranspose.transpose(content, halfSteps)) {
                "{ch:" + Chord.transposeChord(it.groupValues[1], halfSteps, useFlats) + "}"
            }

        /**
         * Simplify the chords in [content] to what [profile] keeps. If the profile removes repeats,
         * a chord that's the same as the chord before it on its line is removed (A Am → A). Chords
         * take up no space in the text (they're drawn above the character after them), so nothing
         * else moves.
         */
        fun simplify(content: String, profile: ChordProfile): String =
            content.split('\n').joinToString("\n") { line ->
                var previous: String? = null
                CHORD_TAG.replace(line) {
                    val chord = ChordSimplifier.simplify(it.groupValues[1], profile)
                    if (profile.removeRepeats && chord == previous) {
                        ""
                    } else {
                        previous = chord
                        "{ch:$chord}"
                    }
                }
            }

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