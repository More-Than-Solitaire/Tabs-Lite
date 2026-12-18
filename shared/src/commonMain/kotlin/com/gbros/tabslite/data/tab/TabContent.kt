package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordSimplifier

/**
 * Tab content (with `{ch:...}` chord tags) split into blocks to show, each a [TabText] with its
 * chords and links marked. Links have no click handler of their own, so they open with the
 * screen's `LocalUriHandler`.
 *
 * Chord spans and [chords] always hold English names; [notation] only sets the width kept
 * for inline chords, so it matches the name drawn over it.
 */
class TabContent(content: String, private val notation: ChordNotation = ChordNotation.English) {
    val contentBlocks: List<TabContentBlock>
    val chords: Set<String>

    init {
        val chordNames = mutableSetOf<String>()
        contentBlocks = TabMarkupSyntax.segments(content).map { segment ->
            val text = buildContentBlock(segment.text, chordNames, inline = !segment.inTab)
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

    /**
     * Build a block's text with its chords and links marked, adding each chord's name to [chordNames]
     */
    private fun buildContentBlock(content: String, chordNames: MutableSet<String>, inline: Boolean): TabText = TabText.build {
        appendChordContent(content, chordNames, inline)

        for (hyperlink in URL_PATTERN.findAll(currentText)) {
            // group 1 is the link itself, without the non-word character the pattern may match
            // before it. It ends where the match does (MatchGroup.range is only on the JVM).
            val linkGroup = hyperlink.groups[1] ?: continue
            val end = hyperlink.range.last + 1
            link(normalizeUrl(linkGroup.value), end - linkGroup.value.length, end)
        }
    }

    /**
     * Append [content] without its chord tags, marking each chord: an [inline] one where its tag
     * was, the others on the character after their tag
     */
    private fun TabText.Builder.appendChordContent(content: String, chordNames: MutableSet<String>, inline: Boolean) {
        var index = 0 // how much of the content has been appended
        for (tag in TabMarkupSyntax.CHORD_TAG.findAll(content)) {
            append(content.substring(index, tag.range.first))
            index = tag.range.last + 1

            val name = tag.groupValues[1]
            chordNames.add(name)
            if (inline) {
                chord(name, inline = true) {
                    // room for the chord's button, so the text around it isn't under it
                    mark(TextMark.Hidden) { append(notation.display(name)) }
                    append("  ") // the button's padding
                }
            } else {
                // the chord goes on the character after its tag, or on a space if another tag or
                // nothing follows it. That space doesn't break: the room made for the chord over it
                // would otherwise hang off the end of a wrapped line (pulling every chord on the line
                // left to stay on screen), rather than wrap along with the word before it.
                val next = content.getOrNull(index)
                val under = if (next == null || next == '{') CHORD_PLACEHOLDER else next.also { index++ }
                chord(name, inline = false) { append(under) }
            }
        }
        append(content.substring(index))
    }

    companion object {
        /** The character under a chord that has no character of its own: a space that doesn't break */
        const val CHORD_PLACEHOLDER = '\u00A0'

        /**
         * Transpose [content] by [halfSteps]: its chords, and the fret numbers in its tablature.
         * Chords are written with flats if [useFlats], otherwise with sharps.
         */
        fun transpose(content: String, halfSteps: Int, useFlats: Boolean): String =
            TabMarkupSyntax.CHORD_TAG.replace(TablatureTranspose.transpose(content, halfSteps)) {
                TabMarkupSyntax.chordTag(Chord.transposeChord(it.groupValues[1], halfSteps, useFlats))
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
                TabMarkupSyntax.CHORD_TAG.replace(line) {
                    val chord = ChordSimplifier.simplify(it.groupValues[1], profile)
                    if (profile.removeRepeats && chord == previous) {
                        ""
                    } else {
                        previous = chord
                        TabMarkupSyntax.chordTag(chord)
                    }
                }
            }

        private val URL_PATTERN = Regex(
            "(?:^|\\W)(((ht|f)tp(s?)://|www\\.)"
                    + "(([\\w\\-]+\\.)+([\\w\\-.~]+/?)*"
                    + "[\\p{Alnum}.,%_=?&#\\-+()\\[\\]*$~@!:/{};']*))",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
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