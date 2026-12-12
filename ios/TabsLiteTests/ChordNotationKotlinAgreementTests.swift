import Shared
import SharedStubs
import XCTest
@testable import TabsLite

/// The tab, the chord rail and the PDF draw chord names with the Swift `ChordNotation.display`, which has to name
/// chords as the Kotlin `ChordNotation.display` does on Android
final class ChordNotationKotlinAgreementTests: XCTestCase {
    private let chords = [
        "C", "B", "B7", "Bb", "Bbm7", "A#", "A#m", "Cb", "B#", "F#m7b5", "G/B", "D/F#", "Bb/D", "Am/G#", "C/Bb",
        "N.C.", "", "x", "/", "G/", "Hm", "Asus4", "Ebmaj7", "B##",
    ]

    func testSwiftNamesChordsAsKotlinDoes() {
        for notation in SharedStubs.ChordNotation.allCases {
            let kotlin = notation.sameCase(in: Shared.ChordNotation.self)
            for chord in chords {
                XCTAssertEqual(notation.display(chord), kotlin.display(chord: chord), "\(notation) \(chord)")
            }
        }
    }
}
