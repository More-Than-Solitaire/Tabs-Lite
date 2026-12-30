// The in-memory data behind the fakes, standing in for the Room database, Firestore and settings. Every fake
// ViewModel reads it, so a change on one screen (a new favorite) shows on the others, as with the real app.
import Foundation
import Observation

/// The settings the fakes use (`com.gbros.tabslite.data.Settings`)
public struct FakeSettings: Hashable {
    public var favoritesSort: SortBy = .dateAdded
    public var popularSort: SortBy = .popularity
    public var playlistSort: PlaylistsSortBy = .dateModified
    public var appTheme: ThemeSelection = .system
    public var fontStyle: FontStyle = .modern
    public var songColumns = SongColumns.one
    public var fitSongOnPage = false
    public var compactSpacing = false
    public var viewMode = TabViewMode.default
    public var autoscrollMode: AutoscrollMode = .timed
    public var autoscrollButtonOpacity: Double = 1
    public var immersiveMode: ImmersiveMode = .whileAutoscrolling

    /// The immersive mode that applies: the default in place of one that needs Pro without it, as Kotlin's `Settings.immersiveMode(isPlus)`
    public func immersiveMode(isPlus: Bool) -> ImmersiveMode { immersiveMode.needsPro && !isPlus ? .whileAutoscrolling : immersiveMode }

    public var pageTurnerMode: PageTurnerMode = .autoscroll
    public var chordNotation: ChordNotation = .english
    public var instrument: Instrument = .guitar
    public var chordTuning: ChordTuning? = ChordTuning.standard(.guitar)
    public var useFlats = false
    public var pinChords = false
    public var pinChordsInLandscape = true
    public var pinnedChordColumns: Int?
    public var pinnedChordRows: Int?
    /// Whether the tip about tapping a chord while following was shown
    public var chordFollowTapTipShown = false
    public var chordSimplifyLevel = 4
    public var chordSimplifyCustom = false
    public var chordCustomization = ChordCustomization()
    public var searchTabTypes: Set<TabType> = TabType.defaultSearchTypes
    public var tunerMode: TunerMode = .auto
    public var tunerHaptics = true
    public var tunerA4Hz = Note.defaultA4Hz
    public var tuningId = TuningPresets.guitarStandard.id
    public var fontSizeSp: Double = 14
    public var adminMode = false
    public var keepPlayHistory = true
    public init() {}
}

/// Where a tab the fakes open starts with calibrating chord following, for screenshots and UI tests
public enum FakeChordCalibration: String, Sendable {
    /// Following chords (paused), with the message offering to calibrate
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
    /// The searches the user saved, last changed first
    public var savedSearches = [SavedSearchDetails(id: 1, name: nil, definition: SearchDefinition(recent: .played))]
    /// The saved search deleted last, while deleting it can be undone
    public var deletedSearch: SavedSearchDetails?
    /// Whether what saved searches are was explained; true so that screenshots of one don't start with it
    public var savedSearchesExplained = true
    /// The tabs opened on this device
    public var visits = FakeStore.sampleVisits()
    public var settings = FakeSettings()
    /// Whether the signed in account has Tabs Lite Pro. Off by default; the app's `-pro` launch argument turns it on.
    public var isPlus = false
    /// The signed in account is an admin
    public var hasAdminRole = false
    /// The TV the fakes pretend to be connected to, for screenshots of the remote (`-casting`)
    public var castingTo: String? = nil
    /// The tab that TV shows, if it isn't the one open on the phone (`-tvTab`)
    public var tvTabId: String? = nil
    /// The tab screens in front, each a remote while casting
    var tabScreens: Set<ObjectIdentifier> = []
    /// Whether the edition has Pro (`Edition.proAvailable`); the `TabsLiteFree` target turns it off, so its screens
    /// on the fakes look as they do on the shared code
    public var proAvailable = true
    /// Whether Pro works: the account has it, and so does the edition (`AccountRepository.isPlus`)
    public var hasPro: Bool { isPlus && proAvailable }
    public var signedInEmail: String? = "you@example.com"
    /// What a signed out user asked for, done once they sign in from the popup (`AccountActions`)
    public var onSignedIn: (() -> Void)?
    /// Whether notes written signed out are saved without offering to sign in
    public var savesNotesOnDevice = false
    public var sharedSyncIds: Set<String> = ["sync-campfire"]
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
    /// The answers the user hasn't seen
    public var newResponses: [ReviewResponse] { isSignedIn ? reviewResponses.filter { !$0.isRead } : [] }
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
    public var ratings: [String: Int] = [:]
    public var notes: [String: String] = ["sample-amazing-grace": "Slow down on the last line."]
    public var customTunings: [Tuning] = [
        Tuning(id: "custom-1", instrument: .guitar, strings: [38, 45, 50, 55, 59, 62], isPlus: true, customName: "Double drop D"),
    ]
    private var nextEntryId = 1
    private var nextPlaylistId = 100

    public init() {
        tabs = Dictionary(uniqueKeysWithValues: SampleData.tabs.map { ($0.tabId, $0) })
        playlists = SampleData.playlists
        entries = []
        for (index, (playlistId, tabId, transpose)) in SampleData.entries.enumerated() {
            entries.append(PlaylistEntry(entryId: nextEntryId, playlistId: playlistId, tabId: tabId, dateAdded: SampleData.now - Int64(index) * SampleData.day, transpose: transpose))
            nextEntryId += 1
        }
    }

    public static let shared = FakeStore()

    public var isSignedIn: Bool { signedInEmail != nil }

    // MARK: sharing with people

    /// The account's display name, which joining with an invite suggests
    public var displayName: String? = "Sam"
    /// Who each of the account's private tabs is shared with, by tab ID
    public var tabAccess: [String: [SharingRules.Access]] = SampleData.tabAccess
    /// Who each of the account's playlists is shared with, by sync ID
    public var playlistMembers: [String: [SharingRules.Access]] = SampleData.playlistMembers
    /// The share IDs of the playlists other people shared with the account that it joined
    public var joinedPlaylists: Set<String> = ["band-setlist"]

    public var uid: String? { isSignedIn ? SampleData.youUid : nil }

    /// Whether the account can see `tab`: it isn't private, or the account is one of its readers
    public func canRead(_ tab: Tab) -> Bool {
        guard tab.isPrivate else { return true }
        guard let uid else { return false }
        return tab.readers.contains(uid)
    }

    /// Become one of a private tab's readers
    public func joinTab(_ tabId: String) {
        guard let uid, var tab = tabs[tabId], !tab.readers.contains(uid) else { return }
        tab.readers.append(uid)
        tabs[tabId] = tab
    }

    /// Stop sharing the account's private tab with `uid`, or stop having access to someone else's
    public func removeReader(tabId: String, uid: String) {
        guard var tab = tabs[tabId] else { return }
        tab.readers.removeAll { $0 == uid }
        tabs[tabId] = tab
        tabAccess[tabId]?.removeAll { $0.uid == uid }
    }

    /// The private tabs in a playlist shared with the account that it can't open
    public func lockedTabIds(_ snapshot: SharedPlaylist.Snapshot) -> Set<String> {
        guard snapshot.isMember else { return [] }
        return Set(snapshot.entries.compactMap { entry in tabs[entry.tabId].flatMap { canRead($0) ? nil : $0.tabId } })
    }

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

    public func entry(_ entryId: Int) -> PlaylistTab? {
        guard let entry = entries.first(where: { $0.entryId == entryId }) else { return nil }
        return playlistTabs(entry.playlistId).first { $0.entry.entryId == entryId }
    }

    public func playlist(_ playlistId: Int) -> Playlist? {
        switch playlistId {
        case Playlist.favoritesPlaylistId: Playlist(playlistId: playlistId, userCreated: false, title: "Favorites", dateCreated: 0, dateModified: 0, description: "")
        case Playlist.topTabsPlaylistId: Playlist(playlistId: playlistId, userCreated: false, title: "Popular", dateCreated: 0, dateModified: 0, description: "")
        default: playlists.first { $0.playlistId == playlistId }
        }
    }

    @discardableResult
    public func createPlaylist(title: String, description: String) -> Playlist {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let playlist = Playlist(playlistId: nextPlaylistId, title: title, dateCreated: now, dateModified: now, description: description)
        nextPlaylistId += 1
        playlists.append(playlist)
        return playlist
    }

    public func addEntry(playlistId: Int, tabId: String, transpose: Int = 0) {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        entries.append(PlaylistEntry(entryId: nextEntryId, playlistId: playlistId, tabId: tabId, dateAdded: now, transpose: transpose))
        nextEntryId += 1
        touch(playlistId)
    }

    /// The checklist of `offered` for the songs with `tabIds`, as `PlaylistChecklistUiState.of` makes it
    func checklist(_ offered: [Playlist], tabIds: Set<String>) -> PlaylistChecklistUiState {
        var checklist = PlaylistChecklistUiState(playlists: offered.sorted { $0.dateModified > $1.dateModified })
        for playlist in offered {
            let count = tabIds.intersection(entries.filter { $0.playlistId == playlist.playlistId }.map(\.tabId)).count
            if count == 0 { continue }
            if count == tabIds.count { checklist.withAll.insert(playlist.playlistId) } else { checklist.withSome.insert(playlist.playlistId) }
        }
        return checklist
    }

    /// Adds `songs` to the playlists `add` they aren't in yet and removes them from `remove`, and returns what to say, as
    /// `playlistsChangedMessage` does
    func changePlaylists(songs: [(tabId: String, transpose: Int)], add: [Playlist], remove: [Playlist]) -> UserMessage {
        for playlist in remove {
            for song in songs { entries.removeAll { $0.playlistId == playlist.playlistId && $0.tabId == song.tabId } }
            touch(playlist.playlistId)
        }
        for playlist in add {
            for song in songs where !entries.contains(where: { $0.playlistId == playlist.playlistId && $0.tabId == song.tabId }) {
                addEntry(playlistId: playlist.playlistId, tabId: song.tabId, transpose: song.transpose)
            }
        }
        if let only = add.first, add.count == 1, remove.isEmpty { return UserMessage(.messageSongsAddedToPlaylist, formatArgs: [only.title]) }
        if let only = remove.first, remove.count == 1, add.isEmpty { return UserMessage(.messageSongsRemovedFromPlaylist, formatArgs: [only.title]) }
        return UserMessage(.messagePlaylistsChanged)
    }

    /// Deletes a tab, taking it out of the playlists it's in
    func deleteTab(_ tabId: String) {
        for entry in entries where entry.tabId == tabId { removeEntry(entry.entryId) }
        tabs[tabId] = nil
    }

    public func removeEntry(_ entryId: Int) {
        let playlistId = entries.first { $0.entryId == entryId }?.playlistId
        entries.removeAll { $0.entryId == entryId }
        if let playlistId { touch(playlistId) }
    }

    /// Move entry `entryId` to just after entry `targetEntryId` if `after`, otherwise just before it
    public func moveEntry(playlistId: Int, entryId: Int, targetEntryId: Int, after: Bool) {
        var list = entries.filter { $0.playlistId == playlistId }
        guard entryId != targetEntryId, let from = list.firstIndex(where: { $0.entryId == entryId }) else { return }
        let moved = list.remove(at: from)
        guard let target = list.firstIndex(where: { $0.entryId == targetEntryId }) else { return }
        list.insert(moved, at: after ? target + 1 : target)
        entries = entries.filter { $0.playlistId != playlistId } + list
        touch(playlistId)
    }

    public func deletePlaylist(_ playlistId: Int) {
        playlists.removeAll { $0.playlistId == playlistId }
        entries.removeAll { $0.playlistId == playlistId }
    }

    public func updatePlaylist(_ playlistId: Int, title: String? = nil, description: String? = nil) {
        guard let index = playlists.firstIndex(where: { $0.playlistId == playlistId }) else { return }
        if let title { playlists[index].title = title }
        if let description { playlists[index].description = description }
        playlists[index].dateModified = Int64(Date().timeIntervalSince1970 * 1000)
    }

    private func touch(_ playlistId: Int) {
        guard let index = playlists.firstIndex(where: { $0.playlistId == playlistId }) else { return }
        playlists[index].dateModified = Int64(Date().timeIntervalSince1970 * 1000)
    }

    // MARK: favorites

    public func isFavorite(_ tabId: String) -> Bool {
        entries.contains { $0.playlistId == Playlist.favoritesPlaylistId && $0.tabId == tabId }
    }

    public func toggleFavorite(_ tabId: String, transpose: Int) {
        if let entry = entries.first(where: { $0.playlistId == Playlist.favoritesPlaylistId && $0.tabId == tabId }) {
            removeEntry(entry.entryId)
        } else {
            addEntry(playlistId: Playlist.favoritesPlaylistId, tabId: tabId, transpose: transpose)
        }
    }

    // MARK: sorting (HomeViewModel.sortSongs / sortPlaylists)

    public static func sortSongs(_ songs: [PlaylistTab], by sortBy: SortBy) -> [PlaylistTab] {
        switch sortBy {
        case .name: songs.sorted { $0.tab.songName.localizedCaseInsensitiveCompare($1.tab.songName) == .orderedAscending }
        case .popularity: songs.sorted { $0.tab.votes > $1.tab.votes }
        case .artistName: songs.sorted { $0.tab.artistName.localizedCaseInsensitiveCompare($1.tab.artistName) == .orderedAscending }
        // the last two need the visits, so `favorites` sorts by them
        case .dateAdded, .notPlayedRecently, .mostPlayed: songs.sorted { $0.entry.dateAdded > $1.entry.dateAdded }
        // another list from the server, which the fakes don't have, so just another order
        case .newlyAdded: songs.reversed()
        case .playlistOrder: songs
        }
    }

    public static func sortPlaylists(_ playlists: [Playlist], by sortBy: PlaylistsSortBy) -> [Playlist] {
        switch sortBy {
        case .name: playlists.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .dateAdded: playlists.sorted { $0.dateCreated > $1.dateCreated }
        case .dateModified: playlists.sorted { $0.dateModified > $1.dateModified }
        }
    }

    /// A stand-in for Kotlin's `filterSongs`: finds the words in names and artists, needs every picked value, and only offers
    /// tags, other playlists than the one listed (`playlistId`) and kinds
    func filtered(_ list: SongListUiState, of playlistId: Int = Playlist.favoritesPlaylistId, by filter: (text: String, picked: Set<FilterValue>)) -> SongListUiState {
        let playlists = self.playlists.filter { $0.playlistId != playlistId }
        func values(_ song: PlaylistTab) -> Set<FilterValue> {
            var values = Set(playlists.filter { playlist in playlistTabs(playlist.playlistId).contains { $0.tab.tabId == song.tab.tabId } }
                .map { FilterValue.inPlaylist($0.playlistId) })
            if let type = song.tab.tabType { values.insert(.ofKind(type)) }
            for (tagId, tabIds) in taggedTabs where tabIds.contains(song.tab.tabId) { values.insert(.withTag(tagId)) }
            return values
        }
        let words = filter.text.lowercased().split(separator: " ")
        let shown = list.songs.filter { song in
            let names = (song.tab.songName + " " + song.tab.artistName).lowercased()
            return words.allSatisfy { names.contains($0) } && filter.picked.isSubset(of: values(song))
        }
        var state = SongFilterUiState()
        state.text = filter.text
        state.playlistTitles = Dictionary(uniqueKeysWithValues: playlists.map { ($0.playlistId, $0.title) })
        state.tags = Dictionary(uniqueKeysWithValues: tags.map { ($0.tagId, $0) })
        state.shownCount = shown.count
        state.totalCount = list.songs.count
        let candidates: [(FilterGroup, [FilterValue])] = [
            (.tags, tags.map { .withTag($0.tagId) }), (.playlists, playlists.map { .inPlaylist($0.playlistId) }), (.kind, TabType.allCases.map { .ofKind($0) }),
        ]
        for (group, groupValues) in candidates {
            let options = groupValues.map { value in
                FilterOption(value: value, count: shown.filter { values($0).contains(value) }.count, picked: filter.picked.contains(value))
            }.filter { $0.count > 0 || $0.picked }
            if !options.isEmpty { state.options[group] = options }
        }
        if words.isEmpty, filter.picked.count == 1, playlistId == Playlist.favoritesPlaylistId, case .inPlaylist(let pickedId)? = filter.picked.first {
            let more = playlistTabs(pickedId).count - shown.count
            if more > 0 { state.moreInPlaylist = .init(playlistId: pickedId, title: state.playlistTitles[pickedId] ?? "", count: more) }
        }
        var result = list
        result.songs = shown
        result.filter = state
        return result
    }

    // MARK: search

    public func search(query: String, types: Set<TabType>) -> [Tab] {
        let words = query.lowercased().split(separator: " ").map(String.init).filter { !["chords", "tab", "tabs"].contains($0) }
        return tabs.values
            .filter { tab in
                // private tabs are never in search
                guard let type = tab.tabType, types.contains(type), !tab.isPrivate else { return false }
                let haystack = (tab.songName + " " + tab.artistName).lowercased()
                return words.allSatisfy { haystack.contains($0) }
            }
            .sorted { $0.votes > $1.votes }
    }

    public func suggestions(query: String) -> SearchSuggestionsUiState {
        let q = query.lowercased().trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return SearchSuggestionsUiState() }
        var seenSongs = Set<String>()
        let tabSuggestions = tabs.values
            .filter { $0.songName.lowercased().contains(q) || $0.artistName.lowercased().contains(q) }
            .sorted { $0.votes > $1.votes }
            .filter { seenSongs.insert($0.songId).inserted }
            .prefix(7)
            .map { tab in
                let entry = entries.first { $0.tabId == tab.tabId }
                return TabSuggestion(tab: tab, entryId: entry?.entryId, playlistId: entry?.playlistId)
            }
        return SearchSuggestionsUiState(tabs: Array(tabSuggestions), searches: SampleData.searches.filter { $0.contains(q) && $0 != q }.map { SuggestedSearch(query: $0) })
    }

    // MARK: tuner

    public var allTunings: [Tuning] { TuningPresets.all + customTunings }

    /// The tuner's tuning: a free one in place of the saved one when that needs Pro the account doesn't have
    public var selectedTuning: Tuning { TuningPresets.current(savedId: settings.tuningId, customTunings: customTunings, isPlus: hasPro) }
}
