// The ViewModels of `-fakes`, previews and unit tests. More and more of them are the real Kotlin ones, over fake servers and
// a database in memory (`SampleApp` in `:testing`), which only the debug `Shared` framework has.
#if DEBUG
import Foundation
import Observation
import Shared
import SharedStubs

/// Makes the Kotlin ViewModels of the tab editor, the drafts and the list of tags on what's in a `FakeStore`, and puts what they
/// save there, for the other screens, whose ViewModels are still faked in Swift
final class SampleViewModelFactory: FakeViewModelFactory {
    static let shared = SampleViewModelFactory(store: .shared)

    /// Whether signing in and out is passed on to Kotlin yet
    private var followsSignIn = false
    /// Kotlin's app, made when the first of its screens opens
    private lazy var app = CreateSampleAppKt.createSampleApp(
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
        }
    )

    init(store: FakeStore) {
        super.init(store: store, services: FakeViewModelFactory.fakeServices(pdf: UIKitTabPdfRenderer()))
    }

    /// Without `importFile`, which nothing opens on the fakes
    override func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling {
        editor(songId: songId, tabId: tabId, editTabId: editTabId, editOwn: editOwn, songQuery: songQuery, draft: draft)
    }

    override func drafts() -> any DraftsViewModeling {
        updateApp()
        return DraftsAdapter(app.viewModels.drafts())
    }

    override func manageTags() -> any ManageTagsViewModeling {
        updateApp()
        return ManageTagsAdapter(app.viewModels.manageTags())
    }

    /// The tab editor's ViewModel, as `IosViewModels.createTab` makes it
    func editor(songId: String?, tabId: String? = nil, editTabId: String? = nil, editOwn: Bool = false, songQuery: String? = nil, draft: String? = nil) -> any CreateTabViewModeling {
        updateApp()
        return CreateTabAdapter(app.viewModels.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: nil, editOwn: editOwn, songQuery: songQuery, draft: draft))
    }

    /// Gives Kotlin what's in the store, before each of its ViewModels is made
    private func updateApp() {
        app.update(
            tabs: store.tabs.values.map(\.kotlin),
            drafts: store.drafts.map(\.kotlin),
            signedInUid: store.uid,
            fontStyle: store.settings.fontStyle.sameCase(in: Shared.FontStyle.self),
            tabsChangedSinceDrafts: store.tabsChangedSinceDrafts,
            songLoadFails: store.songLoadFails
        )
        app.updateTags(
            tags: store.tags.map(\.kotlin),
            tabsByTag: Dictionary(uniqueKeysWithValues: store.taggedTabs.map { (KotlinInt(int: Int32($0.key)), $0.value) })
        )
        if !followsSignIn {
            followsSignIn = true
            followSignIn()
        }
    }

    /// Tells Kotlin who is signed in, now and whenever it changes: an open editor asks to sign in
    private func followSignIn() {
        let uid = withObservationTracking { store.uid } onChange: { [weak self] in
            // it's called just before the change
            DispatchQueue.main.async { self?.followSignIn() }
        }
        app.signIn(uid: uid)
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
