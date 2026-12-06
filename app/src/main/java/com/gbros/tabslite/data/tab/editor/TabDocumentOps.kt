package com.gbros.tabslite.data.tab.editor

/*
 * Pure editing operations on a TabDocument, used by the visual tab editor. Each returns a new document; an invalid
 * address returns the document unchanged.
 */

/**
 * Remove characters that would break the chord markup from a chord name.
 */
fun sanitizeChordName(name: String): String = name.filterNot { it == '{' || it == '}' || it == '\n' || it == '\r' }.trim()

fun TabDocument.addChord(address: LineAddress, offset: Int, name: String): TabDocument {
    val cleanName = sanitizeChordName(name)
    if (cleanName.isEmpty()) return this
    return updateChordLine(address) { line ->
        line.copy(chords = (line.chords + PlacedChord(offset.coerceAtLeast(0), cleanName)).sortedBy { it.offset })
    }
}

fun TabDocument.renameChord(address: LineAddress, chordIndex: Int, name: String): TabDocument {
    val cleanName = sanitizeChordName(name)
    if (cleanName.isEmpty()) return this
    return updateChordLine(address) { line ->
        if (chordIndex !in line.chords.indices) return@updateChordLine line
        line.copy(chords = line.chords.mapIndexed { i, c -> if (i == chordIndex) c.copy(name = cleanName) else c })
    }
}

/**
 * Move a chord by [delta] characters (negative moves left). Offsets never go below zero.
 */
fun TabDocument.moveChord(address: LineAddress, chordIndex: Int, delta: Int): TabDocument {
    return updateChordLine(address) { line ->
        if (chordIndex !in line.chords.indices) return@updateChordLine line
        val moved = line.chords.mapIndexed { i, c ->
            if (i == chordIndex) c.copy(offset = (c.offset + delta).coerceAtLeast(0)) else c
        }
        line.copy(chords = moved.sortedBy { it.offset })
    }
}

fun TabDocument.removeChord(address: LineAddress, chordIndex: Int): TabDocument {
    return updateChordLine(address) { line ->
        if (chordIndex !in line.chords.indices) return@updateChordLine line
        line.copy(chords = line.chords.filterIndexed { i, _ -> i != chordIndex })
    }
}

/**
 * Replace a line's text, keeping each chord above the same character where possible.
 *
 * The edit is located by the common prefix and suffix of the old and new text. Chords before the edit stay put,
 * chords after it shift by the change in length, and chords inside a replaced range move to its start. Chords at or
 * past the end of the line stay put when the edit is at the end of the line, so typing after a chord placed at the
 * end of the text puts the new characters under it.
 */
fun TabDocument.editLineText(address: LineAddress, newText: String): TabDocument {
    return updateLine(address) { line ->
        when (line) {
            is RawLine -> line.copy(text = newText)
            is ChordLine -> line.copy(text = newText, chords = shiftChords(line.text, newText, line.chords))
        }
    }
}

internal fun shiftChords(oldText: String, newText: String, chords: List<PlacedChord>): List<PlacedChord> {
    if (oldText == newText) return chords
    val maxCommon = minOf(oldText.length, newText.length)
    var prefix = 0
    while (prefix < maxCommon && oldText[prefix] == newText[prefix]) prefix++
    var suffix = 0
    while (suffix < maxCommon - prefix && oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]) suffix++

    val oldRegionEnd = oldText.length - suffix
    val delta = newText.length - oldText.length
    return chords.map { chord ->
        val newOffset = when {
            chord.offset < prefix -> chord.offset
            suffix == 0 && chord.offset >= oldText.length -> chord.offset
            chord.offset >= oldRegionEnd -> chord.offset + delta
            else -> prefix
        }
        chord.copy(offset = newOffset.coerceAtLeast(0))
    }
}

/**
 * Split a line in two at [offset]. Chords at or after the split point move to the new line.
 */
fun TabDocument.splitLine(address: LineAddress, offset: Int): TabDocument {
    val block = blocks.getOrNull(address.block) ?: return this
    val line = block.lines.getOrNull(address.line) ?: return this
    val at = offset.coerceIn(0, line.text.length)
    val (first, second) = when (line) {
        is RawLine -> RawLine(line.text.substring(0, at)) to RawLine(line.text.substring(at))
        is ChordLine -> ChordLine(line.text.substring(0, at), line.chords.filter { it.offset < at }) to
            ChordLine(line.text.substring(at), line.chords.filter { it.offset >= at }.map { it.copy(offset = it.offset - at) })
    }
    val newLines = block.lines.toMutableList().apply {
        set(address.line, first)
        add(address.line + 1, second)
    }
    return replaceBlock(address.block, block.copy(lines = newLines))
}

/**
 * Append a line to the end of the line before it (in the same block, or the last line of the previous block) and
 * remove it. Returns the document unchanged for the first line.
 */
fun TabDocument.mergeWithPrevious(address: LineAddress): TabDocument {
    val previous = previousAddress(address) ?: return this
    val line = blocks.getOrNull(address.block)?.lines?.getOrNull(address.line) ?: return this
    val previousLine = blocks[previous.block].lines[previous.line]
    // round-trip through markup so the merged line is re-classified (e.g. tablature) and chords are re-positioned
    val merged = TabMarkup.parseLine(TabMarkup.serializeLine(previousLine) + TabMarkup.serializeLine(line))
    return updateLine(previous) { merged }.deleteLine(address)
}

fun TabDocument.previousAddress(address: LineAddress): LineAddress? {
    if (address.line > 0) return address.copy(line = address.line - 1)
    for (b in address.block - 1 downTo 0) {
        if (blocks[b].lines.isNotEmpty()) return LineAddress(b, blocks[b].lines.size - 1)
    }
    return null
}

/**
 * Insert [newLine] directly after [address], in the same block.
 */
fun TabDocument.insertLineAfter(address: LineAddress, newLine: EditorLine): TabDocument {
    val block = blocks.getOrNull(address.block) ?: return this
    val insertAt = (address.line + 1).coerceAtMost(block.lines.size)
    return replaceBlock(address.block, block.copy(lines = block.lines.toMutableList().apply { add(insertAt, newLine) }))
}

/**
 * Insert a section header (e.g. `[Chorus]`) followed by an empty line after [address].
 */
fun TabDocument.insertSectionAfter(address: LineAddress, sectionName: String): TabDocument {
    return insertLineAfter(address, ChordLine("")).insertLineAfter(address, ChordLine("[$sectionName]"))
}

fun TabDocument.deleteLine(address: LineAddress): TabDocument {
    val block = blocks.getOrNull(address.block) ?: return this
    if (address.line !in block.lines.indices) return this
    val newLines = block.lines.filterIndexed { i, _ -> i != address.line }
    val newBlocks = if (newLines.isEmpty()) {
        blocks.filterIndexed { i, _ -> i != address.block }
    } else {
        blocks.toMutableList().apply { set(address.block, block.copy(lines = newLines)) }
    }
    return if (newBlocks.isEmpty()) TabDocument.empty() else TabDocument(newBlocks)
}

/**
 * Append a new block at the end of the document.
 */
fun TabDocument.appendBlock(block: EditorBlock): TabDocument = TabDocument(blocks + block)

/**
 * Append an empty line to the end of the last block (or a new chords-above block if the document has none).
 */
fun TabDocument.appendEmptyLine(): TabDocument {
    if (blocks.isEmpty()) return TabDocument.empty()
    val last = blocks.last()
    return replaceBlock(blocks.lastIndex, last.copy(lines = last.lines + ChordLine("")))
}

/**
 * A block of empty standard-tuning tablature staff lines.
 */
fun emptyTablatureBlock(): EditorBlock {
    val staff = "|" + "-".repeat(24) + "|"
    return EditorBlock(inTab = true, lines = listOf("e", "B", "G", "D", "A", "E").map { RawLine(it + staff) })
}

private fun TabDocument.updateLine(address: LineAddress, transform: (EditorLine) -> EditorLine): TabDocument {
    val block = blocks.getOrNull(address.block) ?: return this
    val line = block.lines.getOrNull(address.line) ?: return this
    val newLines = block.lines.toMutableList().apply { set(address.line, transform(line)) }
    return replaceBlock(address.block, block.copy(lines = newLines))
}

private fun TabDocument.updateChordLine(address: LineAddress, transform: (ChordLine) -> ChordLine): TabDocument {
    return updateLine(address) { line -> if (line is ChordLine) transform(line) else line }
}

private fun TabDocument.replaceBlock(index: Int, block: EditorBlock): TabDocument {
    return TabDocument(blocks.toMutableList().apply { set(index, block) })
}
