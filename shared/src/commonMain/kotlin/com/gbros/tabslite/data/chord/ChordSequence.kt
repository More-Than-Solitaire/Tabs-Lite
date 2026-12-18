package com.gbros.tabslite.data.chord

import com.gbros.tabslite.data.tab.ChordSpan
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabMarkupSyntax
import com.gbros.tabslite.data.tab.TabText

/**
 * [name] is as shown (already transposed); [root], [bass] (null unless a slash chord) and
 * [pitchClasses] (which include the bass) are pitch classes, C = 0.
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
 * Chords whose names can't be understood (e.g. N.C.) are left out. [sectionStarts] index [events]
 * at the first chord after each section header, where a player is likely to jump back to for a repeat.
 */
class ChordSequence(
    val events: List<ChordEvent>,
    val sectionStarts: List<Int>,
) {
    val distinctChords: List<ChordEvent> = events.distinctBy { it.name }

    /** The last chord at or before [charOffset] in the block, or else the next one in the tab; null if there are no more. */
    fun eventAt(blockIndex: Int, charOffset: Int): ChordEvent? =
        events.lastOrNull { it.blockIndex == blockIndex && it.charOffset <= charOffset }
            ?: events.firstOrNull { it.blockIndex >= blockIndex }

    companion object {

        val EMPTY = ChordSequence(emptyList(), emptyList())

        fun from(blocks: List<TabContentBlock>): ChordSequence = fromText(blocks.map { it.content })

        fun fromText(blocks: List<TabText>): ChordSequence {
            val events = mutableListOf<ChordEvent>()
            val sectionStarts = mutableListOf<Int>()
            var sectionPending = false

            blocks.forEachIndexed { blockIndex, content ->
                val annotations = content.chords.sortedBy { it.start }
                val text = content.text
                var lineStart = 0
                var annotationIndex = 0
                // walk the block line by line, so section headers between chords are noticed in order
                while (lineStart <= text.length) {
                    val newline = text.indexOf('\n', lineStart)
                    val lineEnd = if (newline < 0) text.length else newline
                    val lineAnnotations = mutableListOf<ChordSpan>()
                    // a chord at the end of a line can be attached to the line break itself
                    while (annotationIndex < annotations.size && annotations[annotationIndex].start <= lineEnd) {
                        lineAnnotations.add(annotations[annotationIndex])
                        annotationIndex++
                    }

                    if (lineAnnotations.isEmpty() && TabMarkupSyntax.sectionName(text.substring(lineStart, lineEnd)) != null) {
                        sectionPending = true
                    }

                    for (annotation in lineAnnotations) {
                        val name = annotation.chord.trim()
                        val notes = PianoChord.notes(name) ?: continue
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
    }
}
