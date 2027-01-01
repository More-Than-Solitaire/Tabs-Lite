// What `-fakes`, previews and tests start with. `SampleViewModelFactory` gives it to Kotlin's `SampleApp` and keeps it the same as what that has.
import Foundation
import Observation

/// The settings a launch argument or test sets, or reads after Kotlin's screens changed them (`com.gbros.tabslite.data.Settings`)
public struct FakeSettings: Hashable {
    public var appTheme: ThemeSelection = .system
    public var fontStyle: FontStyle = .modern
    public var songColumns = SongColumns.one
    public var fitSongOnPage = false
    public var compactSpacing = false
    public var autoscrollMode: AutoscrollMode = .timed
    public var autoscrollButtonOpacity: Double = 1
    public var immersiveMode: ImmersiveMode = .whileAutoscrolling
    public var pageTurnerMode: PageTurnerMode = .autoscroll
    public var chordNotation: ChordNotation = .english
    public var useFlats = false
    public var pinChords = false
    public var tunerMode: TunerMode = .auto
    public var tunerHaptics = true
    public var tunerA4Hz = Note.defaultA4Hz
    public var tuningId = TuningPresets.guitarStandard.id
    public var adminMode = false
    public var keepPlayHistory = true
    public init() {}
}

/// Where a tab the fakes open starts with calibrating chord following, for screenshots and UI tests
public enum FakeChordCalibration: String, Sendable {
    /// Hearing only noise, so with the message offering to calibrate
    case offered
    /// Calibrating, a couple of chord changes in
    case calibrating
}

@Observable
public final class FakeStore {
    /// Where tabs opened from now on start with calibrating chord following; nil to start without it
    public var chordCalibration: FakeChordCalibration? = nil
    public var tabs: [String: Tab]
    public var playlists: [Playlist]
    /// Every playlist entry, in playlist order
    public var entries: [PlaylistEntry]
    /// The user's tags, by name
    public var tags = [SongTag(tagId: 1, name: "Easy", color: TagColor.green.rawValue), SongTag(tagId: 2, name: "Needs work", color: TagColor.orange.rawValue)]
    /// The IDs of the tabs with each tag, by the tag's ID
    public var taggedTabs: [Int: Set<String>] = [1: ["sample-amazing-grace", "sample-susanna"], 2: ["sample-amazing-grace", "sample-greensleeves"]]
    public var settings = FakeSettings()
    /// Whether the user's account has Tabs Lite Pro, signed in or not. Off by default; the app's `-pro` launch argument turns it on.
    public var isPlus = false
    /// The signed in account is an admin
    public var hasAdminRole = false
    /// Starts connected to a TV, for screenshots of the remote (`-casting`)
    public var isCasting = false
    /// The tab somebody picked on that TV, if it isn't the one open on the phone (`-tvTab`)
    public var tvTabId: String? = nil
    /// Whether the edition has Pro (`Edition.proAvailable`); the `TabsLiteFree` target turns it off, so its screens
    /// on the fakes look as they do on the shared code
    public var proAvailable = true
    /// Whether Pro works: the signed in account has it, and so does the edition (`AccountRepository.isPlus`)
    public var hasPro: Bool { isSignedIn && isPlus && proAvailable }
    /// Whether the user is signed in to the sample account
    public var isSignedIn = true
    /// What moderators answered about the user's tabs and fixes; none by default (`-responses` adds some)
    public var reviewResponses: [ReviewResponse] = []
    /// Moderators decline the user's own tab and approve a fix the user suggested to another
    public func answerSubmissions() {
        guard var own = tabs[SampleData.myPrivateTabId], let fixed = tabs["sample-amazing-grace"] else { return }
        own.status = "rejected"
        tabs[own.tabId] = own
        reviewResponses = [
            ReviewResponse(tabId: own.tabId, outcome: .tabDeclined, reason: "Please move the notes at the top into the description and submit again.", songName: own.songName, artistName: own.artistName),
            ReviewResponse(tabId: fixed.tabId, outcome: .fixApproved, songName: fixed.songName, artistName: fixed.artistName),
        ]
    }
    /// The user's unfinished tabs, last edited first; none by default (`-drafts` adds some)
    public var drafts: [DraftSummary] = []
    /// A new tab without a song, a new version and a fix
    public func addDrafts() {
        guard let tab = tabs["sample-amazing-grace"] else { return }
        let now = Date()
        drafts = [
            DraftSummary(editor: "new", kind: .newTab, firstLine: "Woke up this morning with a tune in my head", editedAt: now.addingTimeInterval(-300)),
            DraftSummary(editor: "version:\(tab.tabId)", kind: .newVersion, startedFrom: tab.tabId, songId: tab.songId, songName: tab.songName, artistName: tab.artistName, editedAt: now.addingTimeInterval(-3 * 3600)),
            DraftSummary(editor: "fix:\(tab.tabId)", kind: .fix, startedFrom: tab.tabId, songId: tab.songId, songName: tab.songName, artistName: tab.artistName, firstLine: "Amazing grace, how sweet the sound"),
        ]
    }
    /// The tabs that drafts change were edited after the drafts were saved (`-tabChangedSinceDraft`)
    public var tabsChangedSinceDrafts = false
    /// The tab editor can't load its song's details until it tries again (`-songLoadFails`)
    public var songLoadFails = false
    public var customTunings: [Tuning] = [
        Tuning(id: "custom-1", instrument: .guitar, strings: [38, 45, 50, 55, 59, 62], isPlus: true, customName: "Double drop D"),
    ]

    public init() {
        tabs = Dictionary(uniqueKeysWithValues: SampleData.tabs.map { ($0.tabId, $0) })
        playlists = SampleData.playlists
        entries = []
        for (index, (playlistId, tabId, transpose)) in SampleData.entries.enumerated() {
            entries.append(PlaylistEntry(entryId: index + 1, playlistId: playlistId, tabId: tabId, dateAdded: SampleData.now - Int64(index) * SampleData.day, transpose: transpose))
        }
    }

    public static let shared = FakeStore()

    // MARK: playlists

    /// The playlist's entries with their tabs, in order, with their links filled in
    public func playlistTabs(_ playlistId: Int) -> [PlaylistTab] {
        let list = entries.filter { $0.playlistId == playlistId }
        return list.enumerated().compactMap { index, entry in
            guard let tab = tabs[entry.tabId] else { return nil }
            var linked = entry
            linked.prevEntryId = index > 0 ? list[index - 1].entryId : nil
            linked.nextEntryId = index + 1 < list.count ? list[index + 1].entryId : nil
            return PlaylistTab(tab: tab, entry: linked)
        }
    }

    // MARK: favorites

    public func isFavorite(_ tabId: String) -> Bool {
        entries.contains { $0.playlistId == Playlist.favoritesPlaylistId && $0.tabId == tabId }
    }
}
