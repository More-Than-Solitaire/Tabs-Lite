package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordSimplifier

/**
 * Chord spans and [chords] always hold English names; [notation] only sets the width kept for
 * inline chords, so it matches the name drawn over it.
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

    private fun TabText.Builder.appendChordContent(content: String, chordNames: MutableSet<String>, inline: Boolean) {
        var index = 0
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
                val next = content.getOrNull(index)
                val under = if (next == null || next == '{') ' ' else next.also { index++ }
                chord(name, inline = false) { append(under) }
            }
        }
        append(content.substring(index))
    }

    companion object {
        /** Transposes the fret numbers in its tablature too */
        fun transpose(content: String, halfSteps: Int, useFlats: Boolean): String =
            TabMarkupSyntax.CHORD_TAG.replace(TablatureTranspose.transpose(content, halfSteps)) {
                TabMarkupSyntax.chordTag(Chord.transposeChord(it.groupValues[1], halfSteps, useFlats))
            }

        /**
         * If the profile removes repeats, a chord that's the same as the chord before it on its line is removed
         * (A Am → A).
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

        internal fun normalizeUrl(url: String): String {
            val trimmed = url.trim()
            return if (SCHEME_PATTERN.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        }
    }
}