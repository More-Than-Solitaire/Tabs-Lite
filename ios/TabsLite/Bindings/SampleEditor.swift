// The tab editor of `-fakes`, previews and unit tests: the real Kotlin ViewModel over fake servers and a database in
// memory (`SampleApp` in `:testing`). Only the debug `Shared` framework has those.
#if DEBUG
import Foundation
import Observation
import Shared
import SharedStubs

/// Opens the Kotlin tab editor on what's in a `FakeStore`, and puts the tabs and drafts it saves there, for the screens
/// whose ViewModels are still faked in Swift
final class SampleEditor {
    static let shared = SampleEditor(store: .shared)

    private let store: FakeStore
    /// Whether signing in and out is passed on to Kotlin yet
    private var followsSignIn = false
    /// Kotlin's app, made when the editor first opens
    private lazy var app = CreateSampleAppKt.createSampleApp(
        onTabSaved: { [store] tab in store.tabs[tab.tabId] = SharedStubs.Tab(tab) },
        onDraftsChanged: { [store] drafts in
            let saved = drafts.map { SharedStubs.DraftSummary($0) }
            if saved != store.drafts { store.drafts = saved }
        }
    )

    init(store: FakeStore) { self.store = store }

    /// The editor's ViewModel, as `IosViewModels.createTab` makes it
    func open(songId: String?, tabId: String? = nil, editTabId: String? = nil, editOwn: Bool = false, songQuery: String? = nil, draft: String? = nil) -> any CreateTabViewModeling {
        app.update(
            tabs: store.tabs.values.map(\.kotlin),
            drafts: store.drafts.map(\.kotlin),
            signedInUid: store.uid,
            fontStyle: store.settings.fontStyle.sameCase(in: Shared.FontStyle.self),
            tabsChangedSinceDrafts: store.tabsChangedSinceDrafts,
            songLoadFails: store.songLoadFails
        )
        if !followsSignIn {
            followsSignIn = true
            followSignIn()
        }
        return CreateTabAdapter(app.viewModels.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: nil, editOwn: editOwn, songQuery: songQuery, draft: draft))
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

private extension SharedStubs.DraftSummary {
    var kotlin: Shared.DraftSummary {
        Shared.DraftSummary(
            editor: editor, songId: songId, songName: songName, artistName: artistName, firstLine: firstLine,
            editedAt: editedAt.map { KotlinLong(longLong: Int64($0.timeIntervalSince1970 * 1000)) }
        )
    }
}
#endif
