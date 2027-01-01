import SharedStubs
import SwiftUI
import XCTest
@testable import TabsLite

final class TabContentMeasurerTests: XCTestCase {
    /// The size to fit a song on the page is worked out from an estimate, which is slow to correct when it's far off
    @MainActor func testMeasuringATabIsCloseToLayingItOut() async throws {
        let factory = SampleViewModelFactory(store: FakeStore())
        for tabId in ["sample-amazing-grace", "sample-greensleeves", "sample-susanna"] {
            for mode in [TabViewMode.default, .lyricsOnly] {
                let tab = factory.tab(tabId: tabId)
                tab.onViewModeChange(mode: mode)
                // it's shown whole in a mode that leaves nothing of it
                func isShown() -> Bool { !tab.state.content.isEmpty && (tab.state.viewMode == mode || !tab.state.availableViewModes.contains(mode)) }
                for _ in 0..<200 where !isShown() { try await Task.sleep(for: .milliseconds(50)) }
                XCTAssertTrue(isShown(), "\(tabId) never loaded")
                let blocks = tab.state.content
                for spacing in [TabSpacing.normal, .compact] {
                    for (size, width) in [(10.0, 360.0), (14, 360), (24, 500)] {
                        let measurer = TabContentMeasurer(blocks: blocks, fontStyle: .modern, notation: .english, spacing: spacing)
                        guard let estimate = measurer.height(textSize: TabContentView.pointSize(size), fontSize: size, width: width) else { continue }
                        let view = TabContentView(
                            blocks: blocks, fontSize: size, fontStyle: .modern, notation: .english, onChordClick: { _, _ in },
                            spacing: spacing, smallestTablature: TabContentMeasurer.smallestTablature, knownWidth: width
                        )
                        let height = UIHostingController(rootView: view.frame(width: width)).sizeThatFits(in: CGSize(width: width, height: .greatestFiniteMagnitude)).height
                        XCTAssertEqual(estimate, height, accuracy: height * 0.12, "\(tabId) \(mode) at \(size), \(width) wide")
                    }
                }
            }
        }
    }
}
