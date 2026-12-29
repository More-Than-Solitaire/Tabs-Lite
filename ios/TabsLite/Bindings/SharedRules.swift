// Rules of the shared Kotlin code that the screens and the router ask for directly, rather than through a UI state.
// Each only converts between Swift and Kotlin types, so the screens don't import `Shared`.
import Foundation
import Shared
import SharedStubs

/// Links to tabs on tabslite.com
enum TabLink {
    /// The link to the tab with this ID
    static func link(tabId: String) -> String { Shared.TabLink.shared.link(tabId: tabId) }

    /// The ID to load for one from a link, since old links have Ultimate Guitar's bare numbers
    static func normalizeTabId(_ tabId: String) -> String { Shared.TabLink.shared.normalizeTabId(tabId: tabId) }
}

extension SharedStubs.SharingRules {
    /// The `invite` secret in a tab or playlist link's query, or nil if it has none that looks right
    static func inviteSecret(in url: URL) -> String? {
        URLComponents(url: url, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first { $0.name == "invite" }?
            .value
            .flatMap { Shared.SharingRules.shared.isSecret(text: $0) ? $0 : nil }
    }
}

extension SharedStubs.ChordQuality {
    /// The Kotlin quality this mirrors
    private var kotlin: Shared.ChordQuality { sameCase(in: Shared.ChordQuality.self) }

    /// What follows the root in the chord's name, such as `m7`; empty for a major chord
    var suffix: String { kotlin.suffix }

    /// How often this kind of chord shows up in songs
    var commonness: SharedStubs.ChordCommonness { kotlin.commonness.sameCase(in: SharedStubs.ChordCommonness.self) }
}

extension SharedStubs.ChordCustomization {
    /// Whether this customization keeps `quality` at a simplify level
    func keeps(_ quality: SharedStubs.ChordQuality, level: Int) -> Bool {
        let levelKeeps = Shared.ChordProfile.companion.forLevel(level: Int32(level)).kept
            .contains(quality.sameCase(in: Shared.ChordQuality.self))
        return quality == .major || added.contains(quality) || (levelKeeps && !removed.contains(quality))
    }
}
