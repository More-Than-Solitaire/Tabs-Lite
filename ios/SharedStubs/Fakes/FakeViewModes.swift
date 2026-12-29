import Foundation

/// A rough stand-in for `TabViewMode.blocks` and `availableFor`, enough for the sample songs: as in Kotlin, there are as
/// many blocks in every mode
enum FakeViewModes {
    /// The modes that leave something of `blocks` to show
    static func available(for blocks: [TabContentBlock]) -> Set<TabViewMode> {
        var modes: Set<TabViewMode> = [.default]
        if blocks.contains(where: { !isHeader($0) && !lyrics(of: $0).isEmpty }) { modes.insert(.lyricsOnly) }
        if blocks.contains(where: { !chords(of: $0).isEmpty }) { modes.insert(.chordMap) }
        return modes
    }

    /// `blocks` as `mode` shows them, those with nothing left to show empty
    static func blocks(_ blocks: [TabContentBlock], in mode: TabViewMode) -> [TabContentBlock] {
        switch mode {
        case .default: blocks
        case .lyricsOnly: blocks.map { TabContentBlock(text: lyrics(of: $0), spans: [], tab: false, spaceBefore: $0.spaceBefore) }
        case .chordMap: chordMap(blocks)
        }
    }

    /// Whether `block` is only a section's name
    private static func isHeader(_ block: TabContentBlock) -> Bool {
        block.text.hasPrefix("[") && block.text.hasSuffix("]") && !block.text.contains("\n")
    }

    /// The names of the chords in `block`, in order
    private static func chords(of block: TabContentBlock) -> [String] {
        block.spans.compactMap { span in
            if case .chord(let name, _, _) = span.kind { return name }
            return nil
        }
    }

    /// The text of `block` without its chords, or empty for tablature and lines of only chords
    private static func lyrics(of block: TabContentBlock) -> String {
        let isStaff = block.text.contains("|-") || block.text.contains("-|")
        if isStaff { return "" }
        var text = Array(block.text.utf16)
        for span in block.spans.reversed() {
            if case .chord(_, true, _) = span.kind { text.removeSubrange(span.start..<span.end) }
        }
        return String(decoding: text, as: UTF16.self).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// Each section's name and chords in the block it starts in
    private static func chordMap(_ blocks: [TabContentBlock]) -> [TabContentBlock] {
        var shown = blocks.map { _ in TabContentBlock(text: "", spans: [], tab: false) }
        var section = 0
        for (index, block) in blocks.enumerated() {
            if isHeader(block) {
                section = index
                shown[section] = TabContentBlock(text: block.text, spans: [], tab: false, spaceBefore: true)
            }
            for chord in chords(of: block) {
                if !shown[section].text.contains("\n") { shown[section].text += "\n" }
                let start = shown[section].text.utf16.count
                shown[section].text += chord
                shown[section].spans.append(TabSpan(start: start, end: start + chord.utf16.count, kind: .chord(name: chord, inline: true)))
                shown[section].text += "\u{00A0} "
            }
        }
        return shown
    }
}
