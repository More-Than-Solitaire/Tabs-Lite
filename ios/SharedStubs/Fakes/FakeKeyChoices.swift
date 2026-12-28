import Foundation

/// The fakes' copy of `KeyChoices.of`, without simplified chords or the limits tablature sets
public enum FakeKeyChoices {
    /// The most keys that are offered as easier
    private static let mostEasier = 3
    /// The roots (C = 0) with an easy open shape for each kind of chord the sample songs use
    private static let openShapes: [String: Set<Int>] = ["": [0, 9, 7, 4, 2], "m": [9, 4, 2], "7": [0, 9, 7, 4, 2, 11], "m7": [9, 4, 2]]

    /// The keys for a tab with this `content`, written in `key` with a capo on `capo`, now shown `transpose` half steps
    /// away; nil if it has no chords
    public static func of(content: String, key: String, capo: Int, transpose: Int, useFlats: Bool) -> KeyChoices? {
        let played = chords(in: content)
        if played.isEmpty { return nil }
        var counts: [String: Int] = [:]
        for chord in played { counts[chord, default: 0] += 1 }
        var seen = Set<String>()
        let distinct: [String] = played.filter { seen.insert($0).inserted }
        // chords played as often as each other keep the order they come in
        let mostPlayed: [String] = distinct.enumerated().sorted { first, second in
            let (firstCount, secondCount) = (counts[first.element, default: 0], counts[second.element, default: 0])
            return firstCount == secondCount ? first.offset < second.offset : firstCount > secondCount
        }.map(\.element)

        func shift(_ chord: String, _ steps: Int) -> String { ChordTransposer.transposeChord(chord, halfSteps: steps, useFlats: useFlats) }
        func choice(_ steps: Int) -> KeyChoice {
            let chords = mostPlayed.map { shift($0, steps) }
            let harder = chords.filter { cost($0) >= 0.5 }
            let soundingCapo = ((capo - steps) % 12 + 12) % 12
            return KeyChoice(transpose: steps, key: shift(key, steps), chords: chords, harderChords: harder, capo: soundingCapo)
        }
        func costOf(_ steps: Int) -> Double {
            var total = 0.0
            for chord in played { total += cost(shift(chord, steps)) }
            return total / Double(played.count)
        }

        var written = choice(0)
        written.capo = capo
        let mostCost = costOf(0) - 0.1
        var candidates: [(steps: Int, rank: Double)] = []
        for steps in -5...6 where steps != 0 {
            let cost = costOf(steps)
            if cost <= mostCost { candidates.append((steps: steps, rank: cost + Double(abs(steps)) * 0.02)) }
        }
        candidates.sort { first, second in first.rank == second.rank ? first.steps < second.steps : first.rank < second.rank }
        let easier: [KeyChoice] = candidates.prefix(mostEasier).map { choice($0.steps) }
        return KeyChoices(written: written, current: transpose % 12 == 0 ? written : choice(transpose), easier: easier)
    }

    /// The name of every chord in `content`, as many times as it's played
    private static func chords(in content: String) -> [String] {
        content.components(separatedBy: "{ch:").dropFirst().compactMap { part in part.firstIndex(of: "}").map { String(part[..<$0]) } }
    }

    /// How hard the easiest shape of `chord` is, from 0 for an open one to 1
    private static func cost(_ chord: String) -> Double {
        guard let root = ChordTransposer.note(at: Substring(chord)) else { return 0 }
        let kind = String(chord.dropFirst(root.length).prefix { $0 != "/" })
        if openShapes[kind]?.contains(root.pitch) == true { return 0 }
        return kind.isEmpty && root.pitch == 5 ? 0.75 : 1
    }
}
