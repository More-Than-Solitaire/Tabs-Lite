import SharedStubs
import XCTest

/// `TabPageLayout`, as `TabPageLayoutTest.kt` tests the Kotlin one
final class TabPageLayoutTests: XCTestCase {
    func testPhonesKeepTheSystemTextSize() {
        XCTAssertEqual(TabPageLayout.defaultFontSize(systemDefault: 16, smallestScreenWidth: 393), 16)
    }

    func testTabletsGetBiggerText() {
        let size = TabPageLayout.defaultFontSize(systemDefault: 16, smallestScreenWidth: 820)
        XCTAssertTrue((20...22).contains(size), "\(size) should be between 20 and 22")
    }

    func testPinnedChordsGoDownTheSideInLandscape() {
        XCTAssertFalse(TabPageLayout.chordsInRail(width: 393, height: 852))  // phone
        XCTAssertTrue(TabPageLayout.chordsInRail(width: 852, height: 393))  // phone in landscape
        XCTAssertFalse(TabPageLayout.chordsInRail(width: 820, height: 1180))  // iPad in portrait
        XCTAssertTrue(TabPageLayout.chordsInRail(width: 1180, height: 820))  // iPad in landscape
    }

    func testTheRailIsTwoChordsWideOnATablet() {
        XCTAssertEqual(TabPageLayout.chordRailColumns(smallestScreenWidth: 393), 1)
        XCTAssertEqual(TabPageLayout.chordRailColumns(smallestScreenWidth: 820), 2)
    }

    /// The fakes start an iPad's tabs with bigger text, and save a zoom as the size it'd be on a phone
    func testFakeTabsStartBiggerOnAnIPad() {
        let store = FakeStore()
        let phone = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        let iPad = FakeTabViewModel(store: store, tabId: "sample-amazing-grace", smallestScreenWidth: 820)
        XCTAssertEqual(iPad.state.fontSizeSp, phone.state.fontSizeSp * TabPageLayout.largeScreenTextScale, accuracy: 0.001)
    }
}
