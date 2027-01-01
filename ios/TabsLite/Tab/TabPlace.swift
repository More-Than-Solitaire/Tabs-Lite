import SharedStubs
import SwiftUI

/// Where the user is in a tab, for the screen that takes its place when the tab was just added to a playlist (`TabPlace` in
/// `ListDetail.kt`)
struct TabPlace {
    /// The playlist entry it goes on as
    let entryId: Int
    let tabId: String
    /// The content position at the top of the screen (`ContentPosition`), or nil if it wasn't laid out
    let position: Double?
    let isAutoscrolling: Bool

    /// The place for the next screen to take, or nil once it has
    private static var handedOver: TabPlace?

    /// Keeps `place` for the screen that opens next
    static func handOver(_ place: TabPlace) { handedOver = place }

    /// The place handed over for `entryId`, if the screen for it is still to open
    static func isHandedOver(to entryId: Int) -> Bool { handedOver?.entryId == entryId }

    /// The place to start the tab `tabId` at, or nil for the top; only the first call gets it
    static func take(tabId: String) -> TabPlace? {
        guard let place = handedOver else { return nil }
        handedOver = nil
        return place.tabId == tabId ? place : nil
    }
}

extension Router {
    /// The tab on the screen was added to a playlist: goes on with it as that playlist's entry, in the same `place`, with its
    /// previous and next songs (`swapToPlaylistEntry`)
    func goOnAsPlaylistEntry(_ place: TabPlace) {
        TabPlace.handOver(place)
        // it looks like the same screen, so it mustn't slide in
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            if let editor {
                // opened over the tab editor, which covers the other tabs
                if case .tab = editor.path.last { editor.path.removeLast() }
            } else {
                let path = self.path(selectedTab)
                if case .tab = path.wrappedValue.last { path.wrappedValue.removeLast() }
            }
            openPlaylistEntry(entryId: place.entryId)
        }
    }
}
