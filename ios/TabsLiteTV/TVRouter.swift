import Observation
import SwiftUI

/// A screen opened from the home screen
enum TVRoute: Hashable {
    case song(songId: String, name: String)
    case tab(tabId: String)
}

/// A page of the home screen's tab bar
enum TVPage: Hashable {
    case popular
    case search
}

/// What's open in the app: the home page chosen, and the screens on top of each page
@MainActor
@Observable
final class TVRouter {
    var page = TVPage.popular
    var popularPath: [TVRoute] = []
    var searchPath: [TVRoute] = []

    /// The screens on top of the page shown
    private var path: [TVRoute] {
        get { page == .popular ? popularPath : searchPath }
        set { if page == .popular { popularPath = newValue } else { searchPath = newValue } }
    }

    init() {
        // `-tab <id>` opens a tab at launch, for screenshots
        let arguments = ProcessInfo.processInfo.arguments
        if let index = arguments.firstIndex(of: "-tab"), index + 1 < arguments.count { popularPath = [.tab(tabId: arguments[index + 1])] }
        if arguments.contains("-search") { page = .search }
    }

    /// Shows the tab a phone casts, in place of the tab shown if there's one, so Back doesn't go through them all
    func showCast(tabId: String) {
        if case .tab(let shown) = path.last {
            if shown == tabId { return }
            path[path.count - 1] = .tab(tabId: tabId)
        } else {
            path.append(.tab(tabId: tabId))
        }
    }

    /// Closes every screen on top of the home page
    func goHome() { path = [] }
}
