// The ViewModels of `-fakes`, previews and unit tests: the real Kotlin ones, over fake servers and a database in memory
// (`SampleApp` in `:testing`), which only the debug `Shared` framework has.
#if DEBUG
import Foundation
import Shared
import SharedStubs

/// Makes every screen's Kotlin ViewModel in a `SampleApp`, which starts with what's in a `FakeStore`
final class SampleViewModelFactory: ViewModelFactory {
    static let shared = SampleViewModelFactory(store: .shared)

    /// What the app starts with; only `chordCalibration` can still change once there's a ViewModel
    private let store: FakeStore
    /// Kotlin's app, made when the first of its screens opens
    private lazy var app = makeApp()

    /// An app with everything in the store, and what's only online
    private func makeApp() -> SampleApp {
        let app = CreateSampleAppKt.createSampleApp(
            edition: store.proAvailable ? .full : .free,
            account: Shared.AccountUser(uid: SampleData.youUid, email: SampleData.youEmail, displayName: SampleData.youName),
            defaultFontSize: Self.defaultFontSize
        )
        app.putTabs(tabs: store.tabs.values.map(\.kotlin), drafts: store.drafts.map(\.kotlin), tabsChangedSinceDrafts: store.tabsChangedSinceDrafts, songLoadFails: store.songLoadFails)
        app.putTags(
            tags: store.tags.map(\.kotlin),
            tabsByTag: Dictionary(uniqueKeysWithValues: store.taggedTabs.map { (KotlinInt(int: Int32($0.key)), $0.value) })
        )
        app.put(settings: store.settings, customTunings: store.customTunings)
        app.putPlaylists(playlists: store.playlists.map(\.kotlin), entries: store.entries.map(\.kotlin))
        app.putReviewResponses(responses: store.reviewResponses.map(\.kotlin))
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
        app.start(isSignedIn: store.isSignedIn, hasPro: store.isPlus, isAdmin: store.hasAdminRole)
        // once there are tabs for the TV to show
        if store.isCasting { app.startCasting(tvTabId: store.tvTabId) }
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
        calibrated(app.viewModels.tab(tabId: tabId, openedWithInvite: openedWithInvite, openedFromLink: openedFromLink))
    }

    func playlistEntry(entryId: Int) -> any TabViewModeling {
        calibrated(app.viewModels.playlistEntry(entryId: Int32(entryId)))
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
        CastBarAdapter(app.viewModels.castBar())
    }

    func castPicker() -> any CastPickerViewModeling {
        CastPickerAdapter(app.viewModels.castPicker())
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
        CreateTabAdapter(app.viewModels.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: nil, editOwn: editOwn, songQuery: songQuery, draft: draft))
    }
    #endif

    func drafts() -> any DraftsViewModeling {
        DraftsAdapter(app.viewModels.drafts())
    }

    func manageTags() -> any ManageTagsViewModeling {
        ManageTagsAdapter(app.viewModels.manageTags())
    }

    func advancedSettings() -> any AdvancedSettingsViewModeling {
        AdvancedSettingsAdapter(app.viewModels.advancedSettings())
    }

    func tuner() -> any TunerViewModeling {
        TunerAdapter(app.viewModels.tuner())
    }

    func tuningPicker(instrument: SharedStubs.TunerInstrument?) -> any TuningPickerViewModeling {
        TuningPickerAdapter(app.viewModels.tuningPicker(instrument: instrument?.sameCase(in: Shared.TunerInstrument.self)))
    }

    func reviewResponses() -> any ReviewResponsesViewModeling {
        ReviewResponsesAdapter(app.viewModels.reviewResponses())
    }

    func home() -> any HomeViewModeling {
        HomeAdapter(app.viewModels.home(recentlyPlayedName: L.s("saved_search_recently_played")))
    }

    func search(definition: SharedStubs.SearchDefinition) -> any SearchViewModeling {
        SearchAdapter(app.viewModels.search(definition: definition.kotlin))
    }

    func savedSearch(id: Int) -> any SearchViewModeling {
        SearchAdapter(app.viewModels.savedSearch(id: Int32(id)))
    }

    func artistSongs(artistId: String, artistName: String) -> any SearchViewModeling {
        SearchAdapter(app.viewModels.artistSongs(artistId: artistId, artistName: artistName))
    }

    func songVersions(songId: String, type: SharedStubs.TabType?) -> any SongVersionViewModeling {
        SongVersionAdapter(app.viewModels.songVersions(songId: songId, type: type?.sameCase(in: Shared.TabType.self)))
    }

    func playlist(playlistId: Int) -> any PlaylistViewModeling {
        PlaylistAdapter(app.viewModels.playlist(playlistId: Int32(playlistId)))
    }

    func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling {
        SharedPlaylistAdapter(app.viewModels.sharedPlaylist(shareId: shareId))
    }

    func signInPrompt() -> any SignInPromptViewModeling {
        SignInPromptAdapter(app.viewModels.signInPrompt())
    }

    func tvApproval(linkCode: String?) -> any TvApprovalViewModeling {
        TvApprovalAdapter(app.viewModels.tvApproval(linkCode: linkCode))
    }

    func account() -> any AccountViewModeling {
        AccountAdapter(app.viewModels.account())
    }

    func join(target: SharedStubs.SharingRules.Target, id: String, secret: String) -> any JoinViewModeling {
        switch target {
        case .tab: return JoinAdapter(app.viewModels.joinTab(id: id, secret: secret), target: target)
        case .playlist: return JoinAdapter(app.viewModels.joinPlaylist(id: id, secret: secret), target: target)
        }
    }

    func tabSharing(tabId: String) -> any TabSharingViewModeling {
        TabSharingAdapter(app.viewModels.tabSharing(tabId: tabId))
    }

    func sponsorNotice() -> any SponsorNoticeViewModeling {
        SponsorNoticeAdapter(app.viewModels.sponsorNotice())
    }
}

private extension SampleApp {
    /// Saves the settings the app starts with
    func put(settings: FakeSettings, customTunings: [SharedStubs.Tuning]) {
        putSettings(
            autoscrollMode: settings.autoscrollMode.sameCase(in: Shared.AutoscrollMode.self),
            autoscrollButtonOpacity: Float(settings.autoscrollButtonOpacity),
            immersiveMode: settings.immersiveMode.sameCase(in: Shared.ImmersiveMode.self),
            adminMode: settings.adminMode,
            customTunings: customTunings.map(\.kotlin),
            pinChords: settings.pinChords,
            songColumns: settings.songColumns.sameCase(in: Shared.SongColumns.self),
            fitSongOnPage: settings.fitSongOnPage,
            compactSpacing: settings.compactSpacing,
            starredTuningId: settings.starredTuningId
        )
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
    /// This tag, with an ID of its own for syncing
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
