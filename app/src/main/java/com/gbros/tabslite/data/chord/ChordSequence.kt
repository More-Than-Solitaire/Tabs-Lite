package com.gbros.tabslite.data.chord

import androidx.compose.ui.text.AnnotatedString
import com.gbros.tabslite.data.tab.TabContentBlock

/**
 * One chord in a tab, in the order it's played
 *
 * @param index This chord's position in [ChordSequence.events]
 * @param blockIndex The index of the [TabContentBlock] the chord is in
 * @param charOffset The offset in that block's text of the character the chord is attached to
 * @param name The chord name as shown (already transposed)
 * @param root The pitch class of the chord's root (C = 0)
 * @param bass The pitch class of the bass note for slash chords (the B in G/B), or null
 * @param pitchClasses Every pitch class in the chord, including the bass note
 */
data class ChordEvent(
    val index: Int,
    val blockIndex: Int,
    val charOffset: Int,
    val name: String,
    val root: Int,
    val bass: Int?,
    val pitchClasses: Set<Int>,
)

/**
 * The chords of a tab in playing order, for following along while someone plays. Chords whose
 * names can't be understood (e.g. N.C.) are left out.
 *
 * @param events The chords in order
 * @param sectionStarts Indexes into [events] of the first chord after each section header (e.g.
 * `[Chorus]`), where a player is likely to jump back to for a repeat
 */
class ChordSequence(
    val events: List<ChordEvent>,
    val sectionStarts: List<Int>,
) {
    /**
     * The distinct chords in the sequence, by name
     */
    val distinctChords: List<ChordEvent> = events.distinctBy { it.name }

    companion object {
        private const val CHORD_TAG = "chord"
        private const val INLINE_PREFIX = "{il}"
        private val SECTION_HEADER = Regex("^\\s*\\[[^\\]\\[]+]\\s*$")

        val EMPTY = ChordSequence(emptyList(), emptyList())

        /**
         * Build the chord sequence from a tab's content blocks
         */
        fun from(blocks: List<TabContentBlock>): ChordSequence = fromText(blocks.map { it.content })

        /**
         * Build the chord sequence from each block's annotated text
         */
        fun fromText(blocks: List<AnnotatedString>): ChordSequence {
            val events = mutableListOf<ChordEvent>()
            val sectionStarts = mutableListOf<Int>()
            var sectionPending = false

            blocks.forEachIndexed { blockIndex, content ->
                val annotations = content.getStringAnnotations(CHORD_TAG, 0, content.length).sortedBy { it.start }
                val text = content.text
                var lineStart = 0
                var annotationIndex = 0
                // walk the block line by line, so section headers between chords are noticed in order
                while (lineStart <= text.length) {
                    val newline = text.indexOf('\n', lineStart)
                    val lineEnd = if (newline < 0) text.length else newline
                    val lineAnnotations = mutableListOf<AnnotatedString.Range<String>>()
                    // a chord at the end of a line can be attached to the line break itself
                    while (annotationIndex < annotations.size && annotations[annotationIndex].start <= lineEnd) {
                        lineAnnotations.add(annotations[annotationIndex])
                        annotationIndex++
                    }

                    if (lineAnnotations.isEmpty() && SECTION_HEADER.matches(text.substring(lineStart, lineEnd))) {
                        sectionPending = true
                    }

                    for (annotation in lineAnnotations) {
                        val name = annotation.item.removePrefix(INLINE_PREFIX).trim()
                        val notes = notesOf(name) ?: continue
                        if (sectionPending) {
                            sectionStarts.add(events.size)
                            sectionPending = false
                        }
                        events.add(
                            ChordEvent(
                                index = events.size,
                                blockIndex = blockIndex,
                                charOffset = annotation.start,
                                name = name,
                                root = notes.root,
                                bass = notes.bass,
                                pitchClasses = notes.pitchClasses,
                            )
                        )
                    }

                    if (newline < 0) break
                    lineStart = newline + 1
                }
            }

            return ChordSequence(events, sectionStarts)
        }

        private data class ChordNotes(val root: Int, val bass: Int?, val pitchClasses: Set<Int>)

        private fun notesOf(chordName: String): ChordNotes? {
            val voicings = PianoChord.voicings(chordName) ?: return null
            // the root position voicing has the root as its lowest key
            val rootPosition = voicings.firstOrNull { it.inversion == 0 } ?: return null
            val root = rootPosition.keys.first() % 12
            val bass = rootPosition.bassKey?.let { it % 12 }
            return ChordNotes(root, bass, rootPosition.allKeys.map { it % 12 }.toSet())
        }
    }
}
