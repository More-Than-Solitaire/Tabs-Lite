/// `data.tab.MusicalKey`: a major or minor key
public struct MusicalKey: Hashable, Sendable {
    /// Its note in English, with a flat or sharp as the tab has them
    public var note: String
    public var isMinor: Bool

    public init(note: String, isMinor: Bool) {
        self.note = note
        self.isMinor = isMinor
    }
}

/// `data.tab.KeyCalculator`: which key a tab is played and heard in, with any capo
public struct KeyCalculator: Hashable, Sendable {
    /// The key the tab says it's in, or nil if it doesn't
    public var written: MusicalKey?
    /// The tab's own capo fret, or 0
    public var tabCapo: Int
    /// Half steps the tab is transposed by
    public var transpose: Int
    /// The tab's chords as transposed, each once, the most played first; empty if it has none
    public var chords: [String]
    /// The key the chords fit best as the tab is written, or nil if it has none
    public var writtenChordsKey: MusicalKey?
    /// The key heard when `writtenChordsKey` is played with the tab's capo
    public var writtenChordsKeyWithCapo: MusicalKey?
    /// The keys the transposed chords fit, the best first; empty if the tab has none
    public var chordsKeys: [MusicalKey]
    /// Whether there are too few different chords to be sure of `chordsKeys`
    public var isGuess: Bool
    /// Whether the chords clearly aren't in `written`, which the results then ignore
    public var isWrittenKeyWrong: Bool
    /// The key of the chord shapes to play, transposed
    public var shapes: MusicalKey
    /// Whether the chords fit best the key with the same notes as `shapes`, such as E minor for G major
    public var fitsRelativeOfShapes: Bool
    /// The fret from 0 (no capo) to 11 where a capo makes the tab sound as it's written
    public var capoForOriginalKey: Int
    /// The key heard with a capo on each fret from 0 (no capo) to 11
    public var keysByCapo: [MusicalKey]

    public init(
        written: MusicalKey?, tabCapo: Int, transpose: Int, chords: [String], writtenChordsKey: MusicalKey?, writtenChordsKeyWithCapo: MusicalKey?,
        chordsKeys: [MusicalKey], isGuess: Bool, isWrittenKeyWrong: Bool, shapes: MusicalKey, fitsRelativeOfShapes: Bool, capoForOriginalKey: Int,
        keysByCapo: [MusicalKey]
    ) {
        self.written = written
        self.tabCapo = tabCapo
        self.transpose = transpose
        self.chords = chords
        self.writtenChordsKey = writtenChordsKey
        self.writtenChordsKeyWithCapo = writtenChordsKeyWithCapo
        self.chordsKeys = chordsKeys
        self.isGuess = isGuess
        self.isWrittenKeyWrong = isWrittenKeyWrong
        self.shapes = shapes
        self.fitsRelativeOfShapes = fitsRelativeOfShapes
        self.capoForOriginalKey = capoForOriginalKey
        self.keysByCapo = keysByCapo
    }

    /// The key heard with a capo on fret `capo`
    public func sounding(capo: Int) -> MusicalKey { keysByCapo[capo % 12] }

    /// Whether a capo on fret `capo` makes the tab sound as it's written
    public func soundsOriginal(capo: Int) -> Bool { (capo - capoForOriginalKey) % 12 == 0 }
}
