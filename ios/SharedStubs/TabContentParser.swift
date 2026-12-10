// A Swift stand-in for the Kotlin `TabContent` and `Chord.transposeChord`, so the fakes can show real tab
// content. Once `:shared` exists the Kotlin versions produce `TabUiState.content` and this goes away.
import Foundation

public enum TabContentParser {
    /// Split content with `[tab]` sections and `{ch:...}` chord tags into blocks of text with spans
    public static func parse(_ content: String) -> [TabContentBlock] {
        var blocks: [TabContentBlock] = []
        var blankLineBefore = false
        let ns = content as NSString
        let tabPattern = try! NSRegularExpression(pattern: "\\[tab\\](.*?)\\[/tab\\]", options: [.dotMatchesLineSeparators])

        func addOutside(_ raw: String) {
            let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if text.isEmpty {
                blankLineBefore = blankLineBefore || hasBlankLine(raw)
                return
            }
            let leading = String(raw.prefix { $0.isWhitespace })
            blankLineBefore = blankLineBefore || hasBlankLine(leading)
            let (plain, spans) = annotate(text, inline: true)
            blocks.append(TabContentBlock(text: plain, spans: spans, tab: false, spaceBefore: blankLineBefore && !blocks.isEmpty))
            let trailing = String(String(raw.reversed()).prefix { $0.isWhitespace }.reversed())
            blankLineBefore = hasBlankLine(trailing)
        }

        var lastIndex = 0
        for match in tabPattern.matches(in: content, range: NSRange(location: 0, length: ns.length)) {
            addOutside(ns.substring(with: NSRange(location: lastIndex, length: match.range.location - lastIndex)))
            let inner = ns.substring(with: match.range(at: 1))
            let trimmed = trimTabBlock(inner)
            if !trimmed.isEmpty {
                let (plain, spans) = annotate(trimmed, inline: false)
                blocks.append(TabContentBlock(text: plain, spans: spans, tab: true, monospace: plain.contains("\n"), spaceBefore: blankLineBefore && !blocks.isEmpty))
                blankLineBefore = false
            } else {
                blankLineBefore = blankLineBefore || hasBlankLine(inner)
            }
            lastIndex = match.range.location + match.range.length
        }
        if lastIndex < ns.length {
            addOutside(ns.substring(from: lastIndex))
        }
        return blocks
    }

    /// The chords in content, in the order they first appear
    public static func chordNames(_ content: String) -> [String] {
        var seen = Set<String>()
        return chordTag.matches(in: content, range: NSRange(location: 0, length: (content as NSString).length)).compactMap {
            let name = (content as NSString).substring(with: $0.range(at: 1))
            return seen.insert(name).inserted ? name : nil
        }
    }

    /// Transpose every `{ch:...}` tag in content by `halfSteps`
    public static func transpose(_ content: String, halfSteps: Int, useFlats: Bool) -> String {
        guard halfSteps != 0 else { return content }
        let ns = content as NSString
        var result = ""
        var last = 0
        for match in chordTag.matches(in: content, range: NSRange(location: 0, length: ns.length)) {
            result += ns.substring(with: NSRange(location: last, length: match.range.location - last))
            let chord = ns.substring(with: match.range(at: 1))
            result += "{ch:" + ChordTransposer.transposeChord(chord, halfSteps: halfSteps, useFlats: useFlats) + "}"
            last = match.range.location + match.range.length
        }
        result += ns.substring(from: last)
        return result
    }

    // MARK: private

    private static let chordTag = try! NSRegularExpression(pattern: "\\{ch:([^}]+?)\\}")
    private static let blankLine = try! NSRegularExpression(pattern: "\\n[ \\t\\r]*\\n")
    private static let urlPattern = try! NSRegularExpression(pattern: "(?:^|\\W)(((ht|f)tp(s?)://|www\\.)(([\\w\\-]+\\.)+([\\w\\-.~]+/?)*[\\p{Alnum}.,%_=?&#\\-+()\\[\\]*$~@!:/{};']*))", options: [.caseInsensitive, .anchorsMatchLines])

    private static func hasBlankLine(_ s: String) -> Bool {
        blankLine.firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) != nil
    }

    /// Kotlin trims a `[tab]` block; keep leading spaces on the first line, which line chords up
    private static func trimTabBlock(_ s: String) -> String {
        var lines = s.components(separatedBy: "\n")
        while let first = lines.first, first.trimmingCharacters(in: .whitespaces).isEmpty { lines.removeFirst() }
        while let last = lines.last, last.trimmingCharacters(in: .whitespaces).isEmpty { lines.removeLast() }
        return lines.map { line in
            var l = line
            while l.last == " " || l.last == "\r" { l.removeLast() }
            return l
        }.joined(separator: "\n")
    }

    /// Remove the chord tags from text, recording each chord as a span: inline chords cover their name
    /// (written into the text), others the character after the tag. Then find links.
    static func annotate(_ text: String, inline: Bool) -> (String, [TabSpan]) {
        let ns = text as NSString
        var out = ""
        var outLength = 0 // UTF-16 length of out
        var spans: [TabSpan] = []
        var current = 0
        let matches = chordTag.matches(in: text, range: NSRange(location: 0, length: ns.length))
        for (i, match) in matches.enumerated() {
            if match.range.location < current { continue }
            let before = ns.substring(with: NSRange(location: current, length: match.range.location - current))
            out += before
            outLength += (before as NSString).length
            let name = ns.substring(with: match.range(at: 1))
            current = match.range.location + match.range.length
            if inline {
                out += name
                spans.append(TabSpan(start: outLength, end: outLength + (name as NSString).length, kind: .chord(name: name, inline: true)))
                outLength += (name as NSString).length
                out += "\u{00A0}"
                outLength += 1
            } else {
                let nextIsTag = i + 1 < matches.count && matches[i + 1].range.location == current
                let atLineEnd = current >= ns.length || ns.substring(with: NSRange(location: current, length: 1)) == "\n"
                if nextIsTag || atLineEnd {
                    out += " "
                } else {
                    let ch = ns.rangeOfComposedCharacterSequence(at: current)
                    out += ns.substring(with: ch)
                    current = ch.location + ch.length
                }
                let added = (out as NSString).length - outLength
                spans.append(TabSpan(start: outLength, end: outLength + added, kind: .chord(name: name, inline: false)))
                outLength += added
            }
        }
        let rest = ns.substring(from: current)
        out += rest
        let outNs = out as NSString
        for match in urlPattern.matches(in: out, range: NSRange(location: 0, length: outNs.length)) {
            let r = match.range(at: 1)
            let link = outNs.substring(with: r).trimmingCharacters(in: .whitespaces)
            let url = link.range(of: "^[a-z][a-z0-9+.\\-]*://", options: [.regularExpression, .caseInsensitive]) != nil ? link : "https://" + link
            spans.append(TabSpan(start: r.location, end: r.location + r.length, kind: .link(url: url)))
        }
        return (out, spans)
    }
}

/// `Chord.transposeChord`: move a chord's root and bass note by half steps
public enum ChordTransposer {
    static let sharps = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    static let flats = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]

    /// The pitch class (C = 0) of the note at the start of `s`, and how many characters it takes
    static func note(at s: Substring) -> (pitch: Int, length: Int)? {
        guard let first = s.first, let natural = ["C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11][String(first)] else { return nil }
        let second = s.dropFirst().first
        if second == "#" { return ((natural + 1) % 12, 2) }
        if second == "b" { return ((natural + 11) % 12, 2) }
        return (natural, 1)
    }

    public static func transposeChord(_ chord: String, halfSteps: Int, useFlats: Bool) -> String {
        let names = useFlats ? flats : sharps
        func shift(_ pitch: Int) -> String { names[((pitch + halfSteps) % 12 + 12) % 12] }
        let s = Substring(chord)
        guard let root = note(at: s) else { return chord }
        var rest = String(s.dropFirst(root.length))
        if let slash = rest.lastIndex(of: "/") {
            let after = rest[rest.index(after: slash)...]
            if let bass = note(at: after), bass.length == after.count {
                rest = String(rest[..<slash]) + "/" + shift(bass.pitch)
            }
        }
        return shift(root.pitch) + rest
    }

    /// The root's pitch class (C = 0) and whether the chord is minor, for simple piano voicings
    public static func rootAndMinor(_ chord: String) -> (root: Int, minor: Bool)? {
        let s = Substring(chord)
        guard let root = note(at: s) else { return nil }
        let rest = s.dropFirst(root.length)
        return (root.pitch, rest.hasPrefix("m") && !rest.hasPrefix("maj"))
    }
}
