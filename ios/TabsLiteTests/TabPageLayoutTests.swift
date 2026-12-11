import SharedStubs
import XCTest

/// `TabPageLayout` and `TabColumns`, as `TabPageLayoutTest.kt` tests the Kotlin ones
final class TabPageLayoutTests: XCTestCase {
    func testPhonesKeepTheSystemTextSize() {
        XCTAssertEqual(TabPageLayout.defaultFontSize(systemDefault: 16, smallestScreenWidth: 393), 16)
    }

    func testTabletsGetBiggerText() {
        let size = TabPageLayout.defaultFontSize(systemDefault: 16, smallestScreenWidth: 820)
        XCTAssertTrue((20...22).contains(size), "\(size) should be between 20 and 22")
    }

    func testAutoShowsTwoColumnsOnlyOnAWideLandscapeScreen() {
        XCTAssertEqual(TabColumns.auto.count(width: 393, height: 852), 1)  // phone
        XCTAssertEqual(TabColumns.auto.count(width: 852, height: 393), 1)  // phone in landscape
        XCTAssertEqual(TabColumns.auto.count(width: 820, height: 1180), 1)  // iPad in portrait
        XCTAssertEqual(TabColumns.auto.count(width: 1180, height: 820), 2)  // iPad in landscape
    }

    func testTwoColumnsNeedATabletWideScreen() {
        XCTAssertEqual(TabColumns.two.count(width: 393, height: 852), 1)
        XCTAssertEqual(TabColumns.two.count(width: 932, height: 430), 1)  // big phone in landscape
        XCTAssertEqual(TabColumns.two.count(width: 820, height: 1180), 2)
        XCTAssertEqual(TabColumns.one.count(width: 1180, height: 820), 1)
    }

    func testBlocksFillEachColumnInOrder() {
        let pages = TabPageLayout.paginate(heights: [40, 40, 40, 40, 40], columnHeight: 100, columns: 2)
        XCTAssertEqual(pages, [[0..<2, 2..<4], [4..<5]])
    }

    func testABlockIsNeverSplitBetweenColumns() {
        let heights: [Double] = [30, 50, 60, 10, 90]
        let columns = TabPageLayout.paginate(heights: heights, columnHeight: 100, columns: 2).flatMap { $0 }
        // every block is in exactly one column, in order
        XCTAssertEqual(columns.flatMap { Array($0) }, Array(heights.indices))
        // and no column is taller than the page unless it's a single block
        for column in columns {
            XCTAssertTrue(column.count == 1 || column.map { heights[$0] }.reduce(0, +) <= 100)
        }
    }

    func testABlockTallerThanAColumnGetsAColumnToItself() {
        let pages = TabPageLayout.paginate(heights: [20, 250, 20], columnHeight: 100, columns: 2)
        XCTAssertEqual(pages, [[0..<1, 1..<2], [2..<3]])
    }

    func testAHeadingMovesToTheNextColumnWithItsBlock() {
        // block 2 is a heading that fits, but the verse after it doesn't
        let pages = TabPageLayout.paginate(heights: [40, 40, 10, 40], columnHeight: 100, columns: 2, keepWithNext: { $0 == 2 })
        XCTAssertEqual(pages, [[0..<2, 2..<4]])
    }

    func testAHeadingAtTheTopOfAColumnStaysThere() {
        let pages = TabPageLayout.paginate(heights: [10, 150], columnHeight: 100, columns: 2, keepWithNext: { $0 == 0 })
        XCTAssertEqual(pages, [[0..<1, 1..<2]])
    }

    func testWithoutAKnownHeightEverythingIsOneColumn() {
        XCTAssertEqual(TabPageLayout.paginate(heights: [10, 10, 10], columnHeight: 0, columns: 2), [[0..<3]])
        XCTAssertEqual(TabPageLayout.paginate(heights: [], columnHeight: 100, columns: 2), [])
    }

    func testShortTextBlocksAreHeadings() {
        XCTAssertTrue(TabPageLayout.isHeading(TabContentBlock(text: "[Chorus]", spans: [], tab: false)))
        XCTAssertFalse(TabPageLayout.isHeading(TabContentBlock(text: "Hey there Delilah", spans: [], tab: true)))
        XCTAssertFalse(TabPageLayout.isHeading(TabContentBlock(text: "Some notes\nabout the song", spans: [], tab: false)))
    }

    func testPageTurnsGoToTheNextOrPreviousPage() {
        let tops: [Double] = [200, 1000, 1800]
        XCTAssertEqual(TabPageLayout.pageTurnTarget(pageTops: tops, scrollOffset: 0, forward: true), 200)
        XCTAssertEqual(TabPageLayout.pageTurnTarget(pageTops: tops, scrollOffset: 1000, forward: true), 1800)
        XCTAssertEqual(TabPageLayout.pageTurnTarget(pageTops: tops, scrollOffset: 1000, forward: false), 200)
        // a page a few points off counts as shown
        XCTAssertEqual(TabPageLayout.pageTurnTarget(pageTops: tops, scrollOffset: 998, forward: true, slop: 4), 1800)
        XCTAssertEqual(TabPageLayout.pageTurnTarget(pageTops: tops, scrollOffset: 1002, forward: false, slop: 4), 200)
        XCTAssertNil(TabPageLayout.pageTurnTarget(pageTops: tops, scrollOffset: 1800, forward: true))
        XCTAssertNil(TabPageLayout.pageTurnTarget(pageTops: tops, scrollOffset: 100, forward: false))
    }

    /// The fakes start an iPad's tabs with bigger text, and save a zoom as the size it'd be on a phone
    func testFakeTabsStartBiggerOnAnIPad() {
        let store = FakeStore()
        let phone = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        let iPad = FakeTabViewModel(store: store, tabId: "sample-amazing-grace", smallestScreenWidth: 820)
        XCTAssertEqual(iPad.state.fontSizeSp, phone.state.fontSizeSp * TabPageLayout.largeScreenTextScale, accuracy: 0.001)
    }

    func testTheColumnsSettingIsSavedAndShownInTabs() {
        let store = FakeStore()
        FakeAdvancedSettingsViewModel(store: store).setTabColumns(columns: .two)
        XCTAssertEqual(FakeAdvancedSettingsViewModel(store: store).state.tabColumns, .two)
        XCTAssertEqual(FakeTabViewModel(store: store, tabId: "sample-amazing-grace").state.tabColumns, .two)
    }
}
