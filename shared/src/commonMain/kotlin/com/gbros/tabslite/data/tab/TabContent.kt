package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordSimplifier
import com.gbros.tabslite.utilities.withPlainLineBreaks

/**
 * Chord spans and [chords] always hold English names; [notation] only sets the width kept for
 * inline chords, so it matches the name drawn over it. [originals] are [SimplifiedContent.originals].
 */
class TabContent(content: String, private val notation: ChordNotation = ChordNotation.English, originals: List<String?> = emptyList()) {
    /** The content split into blocks to show, each with its chords and links marked */
    val contentBlocks: List<TabContentBlock>
    /** The name of every chord in the content */
    val chords: Set<String>

    init {
        val chordNames = mutableSetOf<String>()
        val remainingOriginals = originals.iterator()
        contentBlocks = TabMarkupSyntax.segments(content.withPlainLineBreaks()).map { segment ->
            val text = buildContentBlock(segment.text, chordNames, remainingOriginals, inline = !segment.inTab)
            TabContentBlock(
                text,
                tab = segment.inTab,
                // several lines in one [tab] block (tablature, chord charts) only line up in a monospace font
                monospace = segment.inTab && text.text.contains('\n'),
                spaceBefore = segment.blankLineBefore,
            )
        }
        chords = chordNames
    }

    /** A block's text with its chords and links marked, adding each chord's name to [chordNames] and taking its original from [originals] */
    private fun buildContentBlock(content: String, chordNames: MutableSet<String>, originals: Iterator<String?>, inline: Boolean): TabText = TabText.build {
        appendChordContent(content, chordNames, originals, inline)

        for (hyperlink in URL_PATTERN.findAll(currentText)) {
            // group 1 is the link itself, without the non-word character the pattern may match
            // before it. It ends where the match does (MatchGroup.range is only on the JVM).
            val linkGroup = hyperlink.groups[1] ?: continue
            val start = hyperlink.range.last + 1 - linkGroup.value.length
            val url = trimUrlEnd(linkGroup.value)
            link(normalizeUrl(url), start, start + url.length)
        }
    }

    /**
     * Appends [content] without its chord tags, marking each chord: an [inline] one where its tag
     * was, the others on the character after their tag
     */
    private fun TabText.Builder.appendChordContent(content: String, chordNames: MutableSet<String>, originals: Iterator<String?>, inline: Boolean) {
        var index = 0
        for (tag in TabMarkupSyntax.CHORD_TAG.findAll(content)) {
            append(content.substring(index, tag.range.first))
            index = tag.range.last + 1

            val name = tag.groupValues[1]
            val original = if (originals.hasNext()) originals.next() else null
            chordNames.add(name)
            if (inline) {
                chord(name, inline = true, original) {
                    // room for the chord's button, so the text around it isn't under it
                    mark(TextMark.Hidden) { append(notation.display(name)) }
                    append("  ") // the button's padding
                }
            } else {
                // a chord with no character after its tag goes on a space that doesn't break, or the room made
                // for it would hang off the end of a wrapped line rather than wrap along with the word before it
                val next = content.getOrNull(index)
                val under = if (next == null || next == '{') CHORD_PLACEHOLDER else next.also { index++ }
                chord(name, inline = false, original) { append(under) }
            }
        }
        append(content.substring(index))
    }

    companion object {
        /** The character under a chord that has no character of its own: a space that doesn't break */
        const val CHORD_PLACEHOLDER = '\u00A0'

        /** Transposes [content]'s chords by [halfSteps] (with flats if [useFlats], else sharps) and its tablature's frets */
        fun transpose(content: String, halfSteps: Int, useFlats: Boolean): String =
            TabMarkupSyntax.CHORD_TAG.replace(TablatureTranspose.transpose(content, halfSteps)) {
                TabMarkupSyntax.chordTag(Chord.transposeChord(it.groupValues[1], halfSteps, useFlats))
            }

        /**
         * If the profile removes repeats, a chord that's the same as the chord before it on its line is removed
         * (A Am → A).
         */
        fun simplify(content: String, profile: ChordProfile): SimplifiedContent {
            val originals = mutableListOf<String?>()
            var previous: String? = null
            var previousEnd = 0
            val text = TabMarkupSyntax.CHORD_TAG.replace(content) {
                if ('\n' in content.substring(previousEnd, it.range.first)) previous = null
                previousEnd = it.range.last + 1
                val original = it.groupValues[1]
                val chord = ChordSimplifier.simplify(original, profile)
                if (profile.removeRepeats && chord == previous) {
                    ""
                } else {
                    previous = chord
                    originals += original.takeIf { chord != original }
                    TabMarkupSyntax.chordTag(chord)
                }
            }
            return SimplifiedContent(text, originals)
        }

        /** Finds links (http, https, ftp or www.) in text; group 1 is the link itself */
        private val URL_PATTERN = Regex(
            "(?:^|\\W)(((ht|f)tp(s?)://|www\\.)"
                    + "(([\\w\\-]+\\.)+([\\w\\-.~]+/?)*"
                    + "[\\p{Alnum}.,%_=?&#\\-+()\\[\\]*$~@!:/{};']*))",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
        )

        /** Punctuation that ends the sentence a link is in, rather than the link */
        private const val SENTENCE_PUNCTUATION = ".,:;!?'*"
        /** The brackets that can be around a link or in it, each closing one with its opening one */
        private val BRACKETS = mapOf(')' to '(', ']' to '[', '}' to '{')

        /** [url] without the punctuation after it, or a closing bracket that was opened before it */
        internal fun trimUrlEnd(url: String): String {
            var end = url.length
            while (end > 0) {
                val last = url[end - 1]
                val opening = BRACKETS[last]
                val unbalanced = opening != null && url.take(end).let { shown -> shown.count { it == last } > shown.count { it == opening } }
                if (last !in SENTENCE_PUNCTUATION && !unbalanced) break
                end--
            }
            return url.take(end)
        }

        /** Matches a URL that starts with a scheme */
        private val SCHEME_PATTERN = Regex("^[a-z][a-z0-9+.\\-]*://", RegexOption.IGNORE_CASE)

        /** [url] trimmed, with https:// added if it has no scheme (e.g. www.example.com) */
        internal fun normalizeUrl(url: String): String {
            val trimmed = url.trim()
            return if (SCHEME_PATTERN.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        }
    }
}

/** A tab's content with simpler chords */
class SimplifiedContent(
    /** The content, in the same markup */
    val text: String,
    /** For each chord in [text] in order, the chord it's shown in place of, or null if it's as written */
    val originals: List<String?>,
)
