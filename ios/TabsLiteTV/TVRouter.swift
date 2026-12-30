import Observation
import SwiftUI

/// A screen opened from the home screen
enum TVRoute: Hashable {
    case song(songId: String, name: String)
    case artist(artistId: String, name: String)
    /// `fromPhone`: a phone opened it over Cast, so transposing it here isn't saved, and the phone may send it if this TV can't read it
    case tab(tabId: String, fromPhone: Bool = false)
    /// A song in a playlist or Favorites, with the transposition saved there
    case playlistEntry(entryId: Int)
    case playlist(playlistId: Int)
    /// Signing in, and the account
    case account
}

/// A page of the home screen's tab bar
enum TVPage: String, Hashable {
    case favorites
    case popular
    case playlists
    case search
    case settings
}

/// What's open in the app: the home page chosen, and the screens on top of each page
@MainActor
@Observable
final class TVRouter {
    var page = TVPage.favorites
    /// The screens on top of each page; none for a page that isn't in it
    var paths: [TVPage: [TVRoute]] = [:]

    /// The screens on top of the page shown
    private var path: [TVRoute] {
        get { paths[page] ?? [] }
        set { paths[page] = newValue }
    }

    init() {
        // `-page <name>` starts on another page and `-tab <id>` opens a tab, for tests and screenshots
        let arguments = ProcessInfo.processInfo.arguments
        func value(after name: String) -> String? {
            guard let index = arguments.firstIndex(of: name), index + 1 < arguments.count else { return nil }
            return arguments[index + 1]
        }
        if let page = value(after: "-page").flatMap(TVPage.init(rawValue:)) { self.page = page }
        if let tabId = value(after: "-tab") { path = [.tab(tabId: tabId)] }
    }

    /// Opens a screen on top of the one shown
    func open(_ route: TVRoute) { path.append(route) }

    /// Shows a screen in place of the one shown, so Back doesn't go through every song of a playlist
    func replaceTop(with route: TVRoute) {
        if path.isEmpty { path = [route] } else { path[path.count - 1] = route }
    }

    /// Closes the screen shown
    func back() { if !path.isEmpty { path.removeLast() } }

    /// Shows the tab a phone casts, in place of the tab shown if there's one, so Back doesn't go through them all
    func showCast(tabId: String) {
        switch path.last {
        case .tab(let shown, _) where shown == tabId: break
        case .tab, .playlistEntry: replaceTop(with: .tab(tabId: tabId, fromPhone: true))
        default: open(.tab(tabId: tabId, fromPhone: true))
        }
    }

    /// Closes every screen on top of the home page
    func goHome() { path = [] }
}
