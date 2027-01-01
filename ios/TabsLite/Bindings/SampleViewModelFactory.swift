// The ViewModels of `-fakes`, previews and unit tests: the real Kotlin ones, over fake servers and a database in memory
// (`SampleApp` in `:testing`), which only the debug `Shared` framework has.
#if DEBUG
import Foundation
import Observation
import Shared
import SharedStubs

/// Makes every screen's Kotlin ViewModel in a `SampleApp` filled with what's in a `FakeStore`. From then on each side is told what the
/// other changes.
final class SampleViewModelFactory: ViewModelFactory {
    static let shared = SampleViewModelFactory(store: .shared)

    /// What the app starts with
    private let store: FakeStore
    /// What Kotlin has of each part of the store, or nil until it's first given it. Only a part that differs from this is sent, so
    /// that what Kotlin changed is never undone with an older copy.
    private var known = Known()
    /// Whether changes to the store are passed on to Kotlin yet
    private var followsStore = false
    /// Kotlin's app, made when the first of its screens opens
    private lazy var app = makeApp()

    /// An app with what only Kotlin's screens show; the rest is sent from the store
    private func makeApp() -> SampleApp {
        let app = CreateSampleAppKt.createSampleApp(
            edition: store.proAvailable ? .full : .free,
            account: Shared.AccountUser(uid: SampleData.youUid, email: SampleData.youEmail, displayName: SampleData.youName),
            onTabSaved: { [weak self] tab in self?.take(\.tabs) { $0.tabs[tab.tabId] = SharedStubs.Tab(tab) } },
            onDraftsChanged: { [weak self] drafts in self?.take(\.tabs) { $0.drafts = drafts.map { SharedStubs.DraftSummary($0) } } },
            onTagsChanged: { [weak self] tags, tabsByTag in
                self?.take(\.tags) {
                    $0.tags = tags.map { SharedStubs.SongTag($0) }
                    $0.taggedTabs = Dictionary(uniqueKeysWithValues: tabsByTag.map { (Int($0.key.intValue), $0.value) })
                }
            },
            onSettingsChanged: { [weak self] settings in
                self?.take(\.settings) {
                    $0.settings = $0.settings.with(settings)
                    $0.customTunings = settings.customTunings.map { SharedStubs.Tuning($0) }
                }
            },
            onPlaylistsChanged: { [weak self] playlists, entries in
                self?.take(\.playlists) {
                    $0.playlists = playlists.map { SharedStubs.Playlist($0) }
                    $0.entries = entries.map { SharedStubs.PlaylistEntry($0).unlinked }
                }
            },
            onAccountChanged: { [weak self] isSignedIn, hasPro in
                self?.take(\.account) {
                    $0.isSignedIn = isSignedIn.boolValue
                    $0.isPlus = hasPro.boolValue
                }
            },
            defaultFontSize: Self.defaultFontSize
        )
        app.seed(
            plays: SampleData.visits.map { visit in
                let at = Int64((Date().timeIntervalSince1970 - visit.hoursAgo * 3600) * 1000)
                return Shared.Play(id: 0, tabId: visit.tabId, openedAt: at, playedAt: visit.played ? KotlinLong(longLong: at) : nil)
            },
            topTabIds: SampleData.entries.filter { $0.0 == SharedStubs.Playlist.topTabsPlaylistId }.map { $0.1 },
            newlyAddedTabIds: SampleData.newlyAddedTabIds,
            searches: SampleData.searches,
            notes: SampleData.notes,
            chords: SampleChords.all.map(\.kotlin)
        )
        putPlaylistsOnline(in: app)
        app.putTabAccessOnline(tabId: SampleData.myPrivateTabId, people: SampleData.myPrivateTabReaders.map(\.kotlin))
        app.putInviteOnline(target: .tab, id: SampleData.invitedTabId, secret: SampleData.inviteSecret, by: "uid-ada")
        app.putInviteOnline(target: .playlist, id: SampleData.choirPracticeId, secret: SampleData.inviteSecret, by: "uid-grace")
        return app
    }

    /// The signed-in account, as the owner of the playlist it joined sees it
    private static let you = SharedStubs.SharingRules.Access(uid: SampleData.youUid, name: SampleData.youName, joinedAtMs: 1).kotlin

    /// The sample playlists that are shared: two of the user's, and three that others share
    private func putPlaylistsOnline(in app: SampleApp) {
        func own(_ syncId: String) -> SharedStubs.SharedPlaylist.Snapshot {
            let playlist = SampleData.playlists.first { $0.syncId == syncId }!
            return SharedStubs.SharedPlaylist.Snapshot(
                title: playlist.title, description: playlist.description,
                entries: SampleData.entries.filter { $0.0 == playlist.playlistId }.map { _, tabId, transpose in
                    let tab = SampleData.tab(tabId)
                    return .init(tabId: tabId, transpose: transpose, songName: tab?.songName ?? "", artistName: tab?.artistName ?? "")
                }
            )
        }
        app.putPlaylistOnline(id: SampleData.campfireId, ownerUid: SampleData.youUid, playlist: own(SampleData.campfireId).kotlin, people: nil)
        app.putPlaylistOnline(
            id: SampleData.sundayPracticeId, ownerUid: SampleData.youUid, playlist: own(SampleData.sundayPracticeId).kotlin,
            people: SampleData.sundayPracticeMembers.map(\.kotlin)
        )
        app.putPlaylistOnline(id: SampleData.folkNightId, ownerUid: "uid-ada", playlist: SampleData.folkNight.kotlin, people: nil)
        app.putPlaylistOnline(id: SampleData.bandSetlistId, ownerUid: "uid-ben", playlist: SampleData.bandSetlist.kotlin, people: [Self.you])
        app.putPlaylistOnline(id: SampleData.choirPracticeId, ownerUid: "uid-grace", playlist: SampleData.choirPractice.kotlin, people: [])
    }

    /// The size tabs start at, in points; nil for the iPhone app's
    private static var defaultFontSize: KotlinFloat? {
        #if os(tvOS)
        KotlinFloat(float: TVSharedApp.defaultFontSize)
        #else
        nil
        #endif
    }

    init(store: FakeStore) { self.store = store }

    func tab(tabId: String, openedWithInvite: Bool, openedFromLink: Bool) -> any TabViewModeling {
        updateApp()
        return calibrated(app.viewModels.tab(tabId: tabId, openedWithInvite: openedWithInvite, openedFromLink: openedFromLink))
    }

    func playlistEntry(entryId: Int) -> any TabViewModeling {
        updateApp()
        return calibrated(app.viewModels.playlistEntry(entryId: Int32(entryId)))
    }

    /// The adapter of `tab`, which starts with calibrating chord following as the store says
    private func calibrated(_ tab: Shared.TabViewModel) -> TabAdapter {
        switch store.chordCalibration {
        case .offered: app.offerToCalibrate(tab: tab)
        case .calibrating: app.startCalibrating(tab: tab)
        case nil: break
        }
        return TabAdapter(tab)
    }

    func castBar() -> any CastBarViewModeling {
        updateApp()
        return CastBarAdapter(app.viewModels.castBar())
    }

    func castPicker() -> any CastPickerViewModeling {
        updateApp()
        return CastPickerAdapter(app.viewModels.castPicker())
    }

    #if os(tvOS)
    func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling {
        preconditionFailure("The Apple TV app has no tab editor")
    }
    #else
    /// Without `importFile`, which nothing opens on the fakes
    func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling {
        editor(songId: songId, tabId: tabId, editTabId: editTabId, editOwn: editOwn, songQuery: songQuery, draft: draft)
    }

    /// The tab editor's ViewModel, as `IosViewModels.createTab` makes it
    func editor(songId: String?, tabId: String? = nil, editTabId: String? = nil, editOwn: Bool = false, songQuery: String? = nil, draft: String? = nil) -> any CreateTabViewModeling {
        updateApp()
        return CreateTabAdapter(app.viewModels.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: nil, editOwn: editOwn, songQuery: songQuery, draft: draft))
    }
    #endif

    func drafts() -> any DraftsViewModeling {
        updateApp()
        return DraftsAdapter(app.viewModels.drafts())
    }

    func manageTags() -> any ManageTagsViewModeling {
        updateApp()
        return ManageTagsAdapter(app.viewModels.manageTags())
    }

    func advancedSettings() -> any AdvancedSettingsViewModeling {
        updateApp()
        return AdvancedSettingsAdapter(app.viewModels.advancedSettings())
    }

    func tuner() -> any TunerViewModeling {
        updateApp()
        return TunerAdapter(app.viewModels.tuner())
    }

    func tuningPicker(instrument: SharedStubs.TunerInstrument?) -> any TuningPickerViewModeling {
        updateApp()
        return TuningPickerAdapter(app.viewModels.tuningPicker(instrument: instrument?.sameCase(in: Shared.TunerInstrument.self)))
    }

    func reviewResponses() -> any ReviewResponsesViewModeling {
        updateApp()
        return ReviewResponsesAdapter(app.viewModels.reviewResponses())
    }

    func home() -> any HomeViewModeling {
        updateApp()
        return HomeAdapter(app.viewModels.home(recentlyPlayedName: L.s("saved_search_recently_played")))
    }

    func search(definition: SharedStubs.SearchDefinition) -> any SearchViewModeling {
        updateApp()
        return SearchAdapter(app.viewModels.search(definition: definition.kotlin))
    }

    func savedSearch(id: Int) -> any SearchViewModeling {
        updateApp()
        return SearchAdapter(app.viewModels.savedSearch(id: Int32(id)))
    }

    func artistSongs(artistId: String, artistName: String) -> any SearchViewModeling {
        updateApp()
        return SearchAdapter(app.viewModels.artistSongs(artistId: artistId, artistName: artistName))
    }

    func songVersions(songId: String, type: SharedStubs.TabType?) -> any SongVersionViewModeling {
        updateApp()
        return SongVersionAdapter(app.viewModels.songVersions(songId: songId, type: type?.sameCase(in: Shared.TabType.self)))
    }

    func playlist(playlistId: Int) -> any PlaylistViewModeling {
        updateApp()
        return PlaylistAdapter(app.viewModels.playlist(playlistId: Int32(playlistId)))
    }

    func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling {
        updateApp()
        return SharedPlaylistAdapter(app.viewModels.sharedPlaylist(shareId: shareId))
    }

    func signInPrompt() -> any SignInPromptViewModeling {
        updateApp()
        return SignInPromptAdapter(app.viewModels.signInPrompt())
    }

    func account() -> any AccountViewModeling {
        updateApp()
        return AccountAdapter(app.viewModels.account())
    }

    func join(target: SharedStubs.SharingRules.Target, id: String, secret: String) -> any JoinViewModeling {
        updateApp()
        switch target {
        case .tab: return JoinAdapter(app.viewModels.joinTab(id: id, secret: secret), target: target)
        case .playlist: return JoinAdapter(app.viewModels.joinPlaylist(id: id, secret: secret), target: target)
        }
    }

    func tabSharing(tabId: String) -> any TabSharingViewModeling {
        updateApp()
        return TabSharingAdapter(app.viewModels.tabSharing(tabId: tabId))
    }

    func sponsorNotice() -> any SponsorNoticeViewModeling {
        updateApp()
        return SponsorNoticeAdapter(app.viewModels.sponsorNotice())
    }

    /// Gives Kotlin what changed in the store, before each of its ViewModels is made
    private func updateApp() {
        if followsStore {
            sendChanges()
        } else {
            followsStore = true
            followStore()
            // once there are tabs for the TV to show
            if store.isCasting { app.startCasting(tvTabId: store.tvTabId) }
        }
    }

    /// Tells Kotlin what's in the store, now and whenever something else than Kotlin's screens changes it
    private func followStore() {
        withObservationTracking { sendChanges() } onChange: { [weak self] in
            // it's called just before the change
            DispatchQueue.main.async { self?.followStore() }
        }
    }

    /// Sends Kotlin the parts of the store that aren't as it knows them
    private func sendChanges() {
        send(\.tabs) { app, part in
            app.update(tabs: part.tabs.values.map(\.kotlin), drafts: part.drafts.map(\.kotlin), tabsChangedSinceDrafts: part.tabsChangedSinceDrafts, songLoadFails: part.songLoadFails)
        }
        send(\.tags) { app, part in
            app.updateTags(
                tags: part.tags.map(\.kotlin),
                tabsByTag: Dictionary(uniqueKeysWithValues: part.taggedTabs.map { (KotlinInt(int: Int32($0.key)), $0.value) })
            )
        }
        send(\.settings) { app, part in app.update(settings: part.settings, customTunings: part.customTunings) }
        send(\.playlists) { app, part in app.updatePlaylists(playlists: part.playlists.map(\.kotlin), entries: part.entries.map(\.kotlin)) }
        // last, as signing in with Pro syncs the playlists
        send(\.account) { app, part in
            app.updateReviewResponses(responses: part.reviewResponses.map(\.kotlin))
            app.updateAccount(isSignedIn: part.isSignedIn, hasPro: part.isPlus, isAdmin: part.isAdmin)
        }
    }

    /// Sends a part of the store with `update`, unless it's as Kotlin knows it
    private func send<Part: StorePart>(_ path: WritableKeyPath<Known, Part?>, update: (SampleApp, Part) -> Void) {
        let part = Part(store)
        guard part != known[keyPath: path] else { return }
        known[keyPath: path] = part
        update(app, part)
    }

    /// Puts a part that Kotlin changed in the store
    private func take<Part: SavedStorePart>(_ path: WritableKeyPath<Known, Part?>, change: (inout Part) -> Void) {
        // not all of the store's part, which can have a change that's still to be sent
        if let sent = known[keyPath: path] {
            var changed = sent
            change(&changed)
            // it can also be told of what the store sent, which mustn't undo what the store changed since
            if changed == sent { return }
            known[keyPath: path] = changed
        }
        let old = Part(store)
        var part = old
        change(&part)
        if part != old { part.save(in: store) }
    }
}

/// Some of what's in a `FakeStore`, which is sent to Kotlin together
private protocol StorePart: Equatable {
    init(_ store: FakeStore)
}

/// A part that Kotlin's screens change too
private protocol SavedStorePart: StorePart {
    /// Puts what Kotlin can change in `store`
    func save(in store: FakeStore)
}

/// The parts as Kotlin has them
private struct Known {
    var tabs: TabsPart?
    var tags: TagsPart?
    var settings: SettingsPart?
    var playlists: PlaylistsPart?
    var account: AccountPart?
}

/// The tabs, and the drafts, some of which are of those
private struct TabsPart: SavedStorePart {
    var tabs: [String: SharedStubs.Tab]
    var drafts: [SharedStubs.DraftSummary]
    let tabsChangedSinceDrafts: Bool
    let songLoadFails: Bool

    init(_ store: FakeStore) {
        tabs = store.tabs
        drafts = store.drafts
        tabsChangedSinceDrafts = store.tabsChangedSinceDrafts
        songLoadFails = store.songLoadFails
    }

    func save(in store: FakeStore) {
        if tabs != store.tabs { store.tabs = tabs }
        if drafts != store.drafts { store.drafts = drafts }
    }
}

/// The user's tags, and the tabs with each
private struct TagsPart: SavedStorePart {
    var tags: [SharedStubs.SongTag]
    var taggedTabs: [Int: Set<String>]

    init(_ store: FakeStore) {
        tags = store.tags
        taggedTabs = store.taggedTabs
    }

    func save(in store: FakeStore) {
        store.tags = tags
        store.taggedTabs = taggedTabs
    }
}

/// The settings, and the custom tunings, which Kotlin has among them
private struct SettingsPart: SavedStorePart {
    var settings: FakeSettings
    var customTunings: [SharedStubs.Tuning]

    init(_ store: FakeStore) {
        settings = store.settings
        customTunings = store.customTunings
    }

    func save(in store: FakeStore) {
        store.settings = settings
        store.customTunings = customTunings
    }
}

/// The user's playlists, and the entries of those, Favorites and Popular
private struct PlaylistsPart: SavedStorePart {
    var playlists: [SharedStubs.Playlist]
    var entries: [SharedStubs.PlaylistEntry]

    init(_ store: FakeStore) {
        playlists = store.playlists
        entries = store.entries
    }

    func save(in store: FakeStore) {
        store.playlists = playlists
        store.entries = entries
    }
}

/// Who is signed in, what the account has, and what moderators answered it
private struct AccountPart: SavedStorePart {
    var isSignedIn: Bool
    var isPlus: Bool
    let isAdmin: Bool
    let reviewResponses: [SharedStubs.ReviewResponse]

    init(_ store: FakeStore) {
        isSignedIn = store.isSignedIn
        isPlus = store.isPlus
        isAdmin = store.hasAdminRole
        reviewResponses = store.reviewResponses
    }

    func save(in store: FakeStore) {
        store.isPlus = isPlus
        store.isSignedIn = isSignedIn
    }
}

private extension SampleApp {
    /// Saves the settings that Kotlin's screens show
    func update(settings: FakeSettings, customTunings: [SharedStubs.Tuning]) {
        updateSettings(
            fontStyle: settings.fontStyle.sameCase(in: Shared.FontStyle.self),
            useFlats: settings.useFlats,
            appTheme: settings.appTheme.sameCase(in: Shared.ThemeSelection.self),
            autoscrollMode: settings.autoscrollMode.sameCase(in: Shared.AutoscrollMode.self),
            autoscrollButtonOpacity: Float(settings.autoscrollButtonOpacity),
            immersiveMode: settings.immersiveMode.sameCase(in: Shared.ImmersiveMode.self),
            pageTurnerMode: settings.pageTurnerMode.sameCase(in: Shared.PageTurnerMode.self),
            chordNotation: settings.chordNotation.sameCase(in: Shared.ChordNotation.self),
            adminMode: settings.adminMode,
            keepPlayHistory: settings.keepPlayHistory,
            tunerTuningId: settings.tuningId,
            tunerMode: settings.tunerMode.sameCase(in: Shared.TunerMode.self),
            tunerA4Hz: settings.tunerA4Hz,
            tunerHaptics: settings.tunerHaptics,
            customTunings: customTunings.map(\.kotlin),
            pinChords: settings.pinChords,
            songColumns: settings.songColumns.sameCase(in: Shared.SongColumns.self),
            fitSongOnPage: settings.fitSongOnPage,
            compactSpacing: settings.compactSpacing
        )
    }
}

private extension FakeSettings {
    /// These settings with those that Kotlin's screens can change as they are in `settings`
    func with(_ settings: Shared.Settings) -> FakeSettings {
        var changed = self
        changed.fontStyle = settings.fontStyle.sameCase(in: SharedStubs.FontStyle.self)
        changed.appTheme = settings.appTheme.sameCase(in: SharedStubs.ThemeSelection.self)
        changed.autoscrollMode = settings.autoscrollMode.sameCase(in: SharedStubs.AutoscrollMode.self)
        // Kotlin's has fewer digits, so an opacity that wasn't changed would come back as another number
        if Float(autoscrollButtonOpacity) != settings.autoscrollButtonOpacity { changed.autoscrollButtonOpacity = Double(settings.autoscrollButtonOpacity) }
        changed.immersiveMode = settings.immersiveMode.sameCase(in: SharedStubs.ImmersiveMode.self)
        changed.pageTurnerMode = settings.pageTurnerMode.sameCase(in: SharedStubs.PageTurnerMode.self)
        changed.chordNotation = settings.chordNotation.sameCase(in: SharedStubs.ChordNotation.self)
        changed.adminMode = settings.adminMode
        changed.keepPlayHistory = settings.keepPlayHistory
        if let id = settings.tunerTuningId { changed.tuningId = id }
        changed.tunerMode = settings.tunerMode.sameCase(in: SharedStubs.TunerMode.self)
        changed.tunerA4Hz = settings.tunerA4Hz
        changed.tunerHaptics = settings.tunerHaptics
        changed.useFlats = settings.useFlats
        changed.pinChords = settings.pinChords
        changed.songColumns = settings.songColumns.sameCase(in: SharedStubs.SongColumns.self)
        changed.fitSongOnPage = settings.fitSongOnPage
        changed.compactSpacing = settings.compactSpacing
        return changed
    }
}

private extension SharedStubs.PlaylistEntry {
    /// This entry as the store has it, which works out the links when they're needed
    var unlinked: SharedStubs.PlaylistEntry {
        var entry = self
        entry.prevEntryId = nil
        entry.nextEntryId = nil
        return entry
    }
}

private extension SharedStubs.ChordVariation {
    var kotlin: Shared.ChordVariation {
        Shared.ChordVariation(
            varId: varId,
            chordId: chordId,
            noteChordMarkers: NSMutableArray(array: noteChordMarkers.map {
                Shared.ChordMarkerNote(fret: Int32($0.fret), string: Int32($0.string), finger: $0.finger.sameCase(in: Shared.Finger.self))
            }),
            openChordMarkers: NSMutableArray(array: openChordMarkers.map { Shared.ChordMarkerOpen(string: Int32($0.string)) }),
            mutedChordMarkers: NSMutableArray(array: mutedChordMarkers.map { Shared.ChordMarkerMuted(string: Int32($0.string)) }),
            barChordMarkers: NSMutableArray(array: barChordMarkers.map {
                Shared.ChordMarkerBar(
                    fret: Int32($0.fret), startString: Int32($0.startString), endString: Int32($0.endString), finger: $0.finger.sameCase(in: Shared.Finger.self)
                )
            }),
            instrument: instrument.sameCase(in: Shared.Instrument.self),
            tuning: tuning
        )
    }
}

private extension SharedStubs.SharingRules.Access {
    var kotlin: Shared.SharingRules.Access { Shared.SharingRules.Access(uid: uid, name: name, joinedAtMs: joinedAtMs, playlist: playlist) }
}

private extension SharedStubs.SharedPlaylist.Snapshot {
    var kotlin: Shared.SharedPlaylist.Snapshot {
        Shared.SharedPlaylist.Snapshot(
            title: title, description: description,
            entries: entries.map { Shared.SharedPlaylist.Entry(tabId: $0.tabId, transpose: Int32($0.transpose), songName: $0.songName, artistName: $0.artistName, dateAdded: 0) },
            isMember: isMember
        )
    }
}

private extension SharedStubs.ReviewResponse {
    /// This answer, to the sample account; Kotlin's `SampleApp` dates it
    var kotlin: Shared.ReviewResponse {
        Shared.ReviewResponse(
            tabId: tabId, accountUid: SampleData.youUid, isFix: outcome == .fixApproved || outcome == .fixDeclined, isApproved: outcome.isApproved,
            isEscalated: false, reason: reason, reviewedAt: 0, isRead: isRead, songName: songName, artistName: artistName, fix: nil
        )
    }
}

private extension SharedStubs.SongTag {
    /// This tag, with an ID for syncing that's only used if Kotlin doesn't have the tag yet
    var kotlin: Shared.SongTag { Shared.SongTag(tagId: Int32(tagId), name: name, color: color, syncId: UUID().uuidString, dateCreated: 0) }
}

private extension SharedStubs.Tab {
    /// This tab as it is online, where the sample tabs without a status are approved
    var kotlin: Shared.Tab {
        Shared.Tab(
            tabId: tabId, songId: songId, songName: songName, songGenre: songGenre, artistName: artistName, artistId: artistId,
            type: type, instrument: instrument, part: part, version: Int32(version), votes: Int32(votes), rating: rating, date: date,
            status: status.isEmpty ? "approved" : status, tabAccessType: tabAccessType, tonalityName: tonalityName,
            versionDescription: versionDescription, isVerified: isVerified, isTabMl: isTabMl, versionsCount: Int32(versionsCount),
            recommended: NSMutableArray(array: recommended), difficulty: difficulty, tuning: tuning, capo: Int32(capo),
            contributorUserId: contributorUserId, contributorUserName: contributorUserName, content: content, readers: readers, sharedVia: []
        )
    }
}
#endif
