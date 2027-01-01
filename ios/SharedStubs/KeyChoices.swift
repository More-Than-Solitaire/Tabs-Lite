/// `data.tab.KeyChoice`: a key a tab can be transposed to. Chord and key names are English.
public struct KeyChoice: Hashable, Sendable {
    /// Half steps from how the tab is written
    public var transpose: Int
    /// The key's name, or empty if the tab doesn't say its key
    public var key: String
    /// The tab's chords in this key, each once, most played first
    public var chords: [String]
    /// Those of `chords` without an easy open shape on a guitar in standard tuning
    public var harderChords: [String]
    /// The fret from 0 (no capo) to 11 where a capo makes this sound in the tab's original key
    public var capo: Int

    public init(transpose: Int, key: String, chords: [String], harderChords: [String], capo: Int) {
        self.transpose = transpose
        self.key = key
        self.chords = chords
        self.harderChords = harderChords
        self.capo = capo
    }

    /// Whether this and `other` are the same number of half steps from the written key, or whole octaves apart
    public func isSameKey(as other: KeyChoice) -> Bool { (transpose - other.transpose) % 12 == 0 }
}

/// `data.tab.KeyChoices`: the key a tab is shown in, and the keys that are easier to play it in
public struct KeyChoices: Hashable, Sendable {
    /// The key the tab is written in; its capo is the tab's own
    public var written: KeyChoice
    /// The key the tab is shown in
    public var current: KeyChoice
    /// Keys clearly easier than `written` on a guitar in standard tuning, the easiest first; can be empty
    public var easier: [KeyChoice]
    /// All twelve keys, from the lowest transposition to the highest
    public var every: [KeyChoice]

    public init(written: KeyChoice, current: KeyChoice, easier: [KeyChoice], every: [KeyChoice]) {
        self.written = written
        self.current = current
        self.easier = easier
        self.every = every
    }

    /// Whether the tab is shown in another key than it's written in
    public var isTransposed: Bool { !current.isSameKey(as: written) }
}
