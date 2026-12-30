// The ViewModels of `-fakes`, previews and unit tests. More and more of them are the real Kotlin ones, over fake servers and
// a database in memory (`SampleApp` in `:testing`), which only the debug `Shared` framework has.
#if DEBUG
import Foundation
import Observation
import Shared
import SharedStubs

/// Makes the Kotlin ViewModels of the tab editor, the lists of drafts, tags and moderators' answers, the advanced settings
/// and the tuner on what's in a `FakeStore`, and puts what they save there, for the other screens, whose ViewModels are still faked in Swift
final class SampleViewModelFactory: FakeViewModelFactory {
    static let shared = SampleViewModelFactory(store: .shared)

    /// Whether changes to the account are passed on to Kotlin yet
    private var followsAccount = false
    /// Kotlin's app, made when the first of its screens opens
    private lazy var app = CreateSampleAppKt.createSampleApp(
        edition: store.proAvailable ? .full : .free,
        onTabSaved: { [store] tab in store.tabs[tab.tabId] = SharedStubs.Tab(tab) },
        onDraftsChanged: { [store] drafts in
            let saved = drafts.map { SharedStubs.DraftSummary($0) }
            if saved != store.drafts { store.drafts = saved }
        },
        onTagsChanged: { [store] tags, tabsByTag in
            let saved = tags.map { SharedStubs.SongTag($0) }
            let tagged = Dictionary(uniqueKeysWithValues: tabsByTag.map { (Int($0.key.intValue), $0.value) })
            if saved != store.tags { store.tags = saved }
            if tagged != store.taggedTabs { store.taggedTabs = tagged }
        },
        onSettingsChanged: { [store] settings in
            let saved = store.settings.with(settings)
            if saved != store.settings { store.settings = saved }
            let tunings = settings.customTunings.map { SharedStubs.Tuning($0) }
            if tunings != store.customTunings { store.customTunings = tunings }
        },
        onPlayHistoryCleared: { [store] in
            if !store.visits.isEmpty { store.visits = [] }
        }
    )

    init(store: FakeStore) {
        #if os(iOS)
        super.init(store: store, services: FakeViewModelFactory.fakeServices(pdf: UIKitTabPdfRenderer()))
        #else
        super.init(store: store)
        #endif
    }

    #if os(iOS)
    /// Without `importFile`, which nothing opens on the fakes
    override func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling {
        editor(songId: songId, tabId: tabId, editTabId: editTabId, editOwn: editOwn, songQuery: songQuery, draft: draft)
    }

    /// The tab editor's ViewModel, as `IosViewModels.createTab` makes it
    func editor(songId: String?, tabId: String? = nil, editTabId: String? = nil, editOwn: Bool = false, songQuery: String? = nil, draft: String? = nil) -> any CreateTabViewModeling {
        updateApp()
        return CreateTabAdapter(app.viewModels.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: nil, editOwn: editOwn, songQuery: songQuery, draft: draft))
    }
    #endif

    override func drafts() -> any DraftsViewModeling {
        updateApp()
        return DraftsAdapter(app.viewModels.drafts())
    }

    override func manageTags() -> any ManageTagsViewModeling {
        updateApp()
        return ManageTagsAdapter(app.viewModels.manageTags())
    }

    override func advancedSettings() -> any AdvancedSettingsViewModeling {
        updateApp()
        return AdvancedSettingsAdapter(app.viewModels.advancedSettings())
    }

    override func tuner() -> any TunerViewModeling {
        updateApp()
        return TunerAdapter(app.viewModels.tuner())
    }

    override func tuningPicker(instrument: SharedStubs.TunerInstrument?) -> any TuningPickerViewModeling {
        updateApp()
        return TuningPickerAdapter(app.viewModels.tuningPicker(instrument: instrument?.sameCase(in: Shared.TunerInstrument.self)))
    }

    override func reviewResponses() -> any ReviewResponsesViewModeling {
        updateApp()
        return ReviewResponsesAdapter(app.viewModels.reviewResponses())
    }

    /// Gives Kotlin what's in the store, before each of its ViewModels is made
    private func updateApp() {
        app.update(
            tabs: store.tabs.values.map(\.kotlin),
            drafts: store.drafts.map(\.kotlin),
            tabsChangedSinceDrafts: store.tabsChangedSinceDrafts,
            songLoadFails: store.songLoadFails
        )
        app.updateTags(
            tags: store.tags.map(\.kotlin),
            tabsByTag: Dictionary(uniqueKeysWithValues: store.taggedTabs.map { (KotlinInt(int: Int32($0.key)), $0.value) })
        )
        let settings = store.settings
        app.updateSettings(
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
            customTunings: store.customTunings.map(\.kotlin)
        )
        app.updatePlayHistory(plays: store.visits.map(\.kotlin))
        if followsAccount {
            updateAccount()
        } else {
            followsAccount = true
            followAccount()
        }
    }

    /// Tells Kotlin about the account, now and whenever it changes: an open editor asks to sign in, and a screen still faked in
    /// Swift can take an answer out of an open list
    private func followAccount() {
        withObservationTracking { updateAccount() } onChange: { [weak self] in
            // it's called just before the change
            DispatchQueue.main.async { self?.followAccount() }
        }
    }

    /// Tells Kotlin who is signed in, what the account has, and what moderators answered it
    private func updateAccount() {
        app.updateReviewResponses(responses: store.reviewResponses.map(\.kotlin))
        app.updateAccount(uid: store.uid, hasPro: store.isPlus, isAdmin: store.hasAdminRole)
    }
}

private extension FakeSettings {
    /// These settings with those that Kotlin's screens can change as they are in `settings`
    func with(_ settings: Shared.Settings) -> FakeSettings {
        var changed = self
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
        return changed
    }
}

private extension FakeVisit {
    /// This visit in the play history
    var kotlin: Shared.Play {
        Shared.Play(id: 0, tabId: tabId, openedAt: Int64(openedAt.timeIntervalSince1970 * 1000), playedAt: playedAt.map { KotlinLong(longLong: Int64($0.timeIntervalSince1970 * 1000)) })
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
