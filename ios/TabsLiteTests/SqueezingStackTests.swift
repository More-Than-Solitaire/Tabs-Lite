import SwiftUI
import XCTest
@testable import TabsLite

final class SqueezingStackTests: XCTestCase {
    /// The height of a gauge and a row of strings in a stack that has to fit in `height`
    @MainActor private func stackHeight(in height: CGFloat?) -> CGFloat {
        let stack = SqueezingStack(spacing: 20, minSpacing: 10, height: height) {
            Color.red.squeezes(100...160)
            Color.blue.frame(height: 50)
        }
        return UIHostingController(rootView: stack.frame(width: 300)).sizeThatFits(in: CGSize(width: 300, height: 1000)).height
    }

    /// It only gets smaller when it has to, and no smaller than it can
    @MainActor func testFitsInTheHeightItHas() {
        XCTAssertEqual(stackHeight(in: nil), 230, accuracy: 1)
        XCTAssertEqual(stackHeight(in: 400), 230, accuracy: 1)
        XCTAssertEqual(stackHeight(in: 200), 200, accuracy: 1)
        XCTAssertEqual(stackHeight(in: 100), 160, accuracy: 1)
    }
}
