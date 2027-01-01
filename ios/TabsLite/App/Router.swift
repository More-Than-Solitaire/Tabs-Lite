import SharedStubs
import SwiftUI

/// The app's destinations, one per Kotlin `@Serializable` route (`RootNavHost.kt`). The home screen's three
/// pages, the tuner and search are tabs (`AppTab`) instead, and the settings menu is a sheet (`showingSettings`).
enum Route: Hashable {
    /// `TabRoute(tabId, invite)`, also opened by `https://tabslite.com/tab/{tabId}`; `invite` is the secret of an
    /// invite to a private tab, from its invite link (`?invite={secret}`)
    case tab(tabId: String, invite: String? = nil)
    /// `PlaylistEntryRoute(entryId)`
    case playlistEntry(entryId: Int)
    /// `PlaylistRoute(playlistId)`
    case playlist(playlistId: Int)
    /// `SharedPlaylistRoute(shareId, invite)`, opened by `https://tabslite.com/playlist/{shareId}`, or with
    /// `?invite={secret}` by an invite link to a playlist shared with people
    case sharedPlaylist(shareId: String, invite: String? = nil)
    /// `SearchRoute(query, tagIds, recent)`: only of songs with all the tags `tagIds`, if there are any, and that were
    /// opened or played here if `recent` says so
    case search(query: String, tagIds: Set<Int> = [], recent: Recent? = nil)
    /// `SavedSearchRoute(id)`
    case savedSearch(id: Int)
    /// `ArtistSongsRoute(artistId, artistName)`: the search field starts with a search for `artistName`, which a link doesn't have
    case artistSongs(artistId: String, artistName: String = "")

    /// `SongVersionRoute(songId, type)`
    case songVersion(songId: String, type: TabType?)
    /// `CreateTabContentRoute(importUri, songQuery)` (`navigateToCreateTab`): a new tab whose song is picked in the
    /// editor, starting with a search for `songQuery`, or the `draft` of one
    case createTab(importUri: URL?, songQuery: String? = nil, draft: String? = nil)
    /// `CreateTabContentRoute(songId, tabId, editTabId, importUri, editOwn)`: `editOwn` changes the user's own private
    /// or pending tab `editTabId` in place (`navigateToEditOwnTab`) rather than suggesting a fix to it. `review` opens
    /// on the review sheet, going on from the one of a fix that became this new version (`navigateToVersionOfFix`).
    /// `draft` is the editor of the draft to go on with, whose `songId` is nil if the draft doesn't say.
    case createTabContent(songId: String?, tabId: String?, editTabId: String?, importUri: URL?, editOwn: Bool = false, review: Bool = false, draft: String? = nil)
    /// `AccountRoute`
    case account
    /// `AccountRoute(closeOnSignIn = true)`: the account screen, opened to sign in for something on the screen under
    /// it, which it goes back to afterwards
    case signIn
    /// `TvApprovalRoute(code)`, opened by `https://tabslite.com/tv`, whose `code` is nil if the link had none
    case tvApproval(code: String?)
    /// `AdvancedSettingsRoute`
    case advancedSettings
    /// `ReviewResponsesRoute`
    case reviewResponses
    /// `DraftsRoute`
    case drafts
    /// `TuningPickerRoute(instrument)`
    case tuningPicker(instrument: TunerInstrument?)

    /// The results of searching for `definition` with the user's usual kinds of tab
    static func results(of definition: SearchDefinition) -> Route {
        .search(query: definition.query, tagIds: definition.tagIds, recent: definition.recent)
    }
}

/// The tab editor open over the window, and the screens opened on top of it
@Observable
final class EditorStack: Identifiable {
    /// The editor (`Router.isEditorRoute`), which the one of a new version made from it takes the place of
    fileprivate(set) var root: Route
    /// The screens over it: the account to sign in, the drafts, or whatever a link opened
    var path: [Route] = []

    init(root: Route) { self.root = root }
}

/// The tab bar's sections
enum AppTab: String, CaseIterable, Hashable, Codable {
    case favorites, popular, playlists, tuner, search
}

/// Where the user is: the selected tab and each tab's navigation stack. Screens navigate through it, as
/// Android screens call the navigation lambdas `RootNavHost.kt` passes them.
@Observable
final class Router {
    var selectedTab: AppTab = .favorites
    var paths: [AppTab: [Route]] = [:]

    /// `launchArguments` can open a screen at launch (`-tab`, `-route`), for CI screenshots
    init(launchArguments: LaunchArguments? = nil) {
        if let tab = launchArguments?.tab { selectedTab = tab }
        if launchArguments?.opensSettings == true { showingSettings = true }
        if let url = launchArguments?.route { open(url) }
    }

    /// The tabs that show the tab picked beside their list on a wide (regular width) window, as
    /// `TabListDetail` does on Android
    static let splitTabs: Set<AppTab> = [.favorites, .popular, .playlists, .search]

    /// Whether the window is wide enough to show a tab beside the list (set by `RootView` from the horizontal
    /// size class). Tabs opened from the lists of `splitTabs` then go to `details` instead of their stack.
    private(set) var isSplit = false

    /// The tab shown beside each of `splitTabs`' lists on a wide window
    var details: [AppTab: Route] = [:]

    /// Whether the user hid the list beside the tab, to play
    var listHidden = false

    /// Whether the settings are open, in a sheet over the tabs
    var showingSettings = false

    /// The screens opened on top of the settings, in their sheet
    var settingsPath: [Route] = []

    /// The tab editor, while it covers the window (`RootView` shows it). Every screen opened meanwhile opens over it, so what's being
    /// written stays.
    private(set) var editor: EditorStack?

    func setSplit(_ split: Bool) {
        guard split != isSplit else { return }
        isSplit = split
        for tab in Router.splitTabs {
            if split {
                // the tab open on top of a list moves beside it
                if let last = paths[tab]?.last, Router.isTabRoute(last) {
                    paths[tab]?.removeLast()
                    details[tab] = last
                }
            } else if let detail = details.removeValue(forKey: tab) {
                // and back on top of it when the window gets narrow
                paths[tab, default: []].append(detail)
            }
        }
        // a window that gets wide may have just been restored with its list hidden
        if !split { listHidden = false }
    }

    /// The screens to open again after iOS ends the app (`restore`). The tab editor isn't one of them, nor what's open over it: its
    /// text may not be saved. What's under it is.
    var savedScreens: SavedScreens {
        var saved: [AppTab: [SavedRoute]] = [:]
        for tab in AppTab.allCases {
            let routes = SavedScreens.kept(of: paths[tab] ?? []) + SavedScreens.kept(of: details[tab].map { [$0] } ?? [])
            if !routes.isEmpty { saved[tab] = routes }
        }
        return SavedScreens(
            selectedTab: selectedTab, paths: saved, listHidden: listHidden && details[selectedTab] != nil,
            settingsPath: showingSettings ? SavedScreens.kept(of: settingsPath) : nil
        )
    }

    /// Opens the screens the window had when `saved` was taken, in place of the ones it has
    func restore(_ saved: SavedScreens) {
        closeEverything()
        linkRoute = nil
        selectedTab = saved.selectedTab
        paths = saved.paths.mapValues { $0.map(\.route) }
        listHidden = saved.listHidden
        if let settings = saved.settingsPath {
            settingsPath = settings.map(\.route)
            showingSettings = true
        }
        if isSplit {
            // the tabs on top of their lists go beside them
            isSplit = false
            setSplit(true)
        }
    }

    /// Whether a window has already taken the launch arguments, which only open a screen in the first one
    @MainActor private static var launchArgumentsTaken = false

    /// The router of a new window: each window (scene) has its own, so iPad windows navigate independently.
    /// The first window opens the launch arguments' screen; a window opened with a link (`openWindow`) opens it.
    @MainActor
    static func forNewWindow(opening link: URL?) -> Router {
        let router = launchArgumentsTaken ? Router() : Router(launchArguments: LaunchArguments.current)
        launchArgumentsTaken = true
        if let link { router.open(link) }
        // only Open in new window opens windows with a link, and that's of a tab in a list; links from outside come in `open`
        router.linkRoute = nil
        return router
    }

    /// Whether `route` shows a tab (the routes `TabListDetail` shows beside a list)
    static func isTabRoute(_ route: Route) -> Bool {
        switch route {
        case .tab, .playlistEntry: return true
        case .playlist, .sharedPlaylist, .search, .savedSearch, .artistSongs, .songVersion, .createTab, .createTabContent, .account, .signIn, .tvApproval,
             .advancedSettings, .reviewResponses, .drafts, .tuningPicker:
            return false
        }
    }

    /// Whether `route` is the tab editor, which covers the window rather than opening in a tab's stack
    static func isEditorRoute(_ route: Route) -> Bool {
        switch route {
        case .createTab, .createTabContent: true
        default: false
        }
    }

    /// Whether `route` opens beside the list of the selected tab rather than on top of it
    private func opensBeside(_ route: Route, in tab: AppTab) -> Bool {
        editor == nil && isSplit && Router.splitTabs.contains(tab) && Router.isTabRoute(route)
    }

    /// The route the last link opened (`open`), or nil once another screen was opened: so a tab's screen knows it came from a link
    @ObservationIgnored private(set) var linkRoute: Route?

    func path(_ tab: AppTab) -> Binding<[Route]> {
        // NavigationLinks append here rather than through `push`, so a tab they open on a wide window goes beside
        // the list
        Binding(get: { self.paths[tab] ?? [] }, set: { newValue in
            if newValue != self.paths[tab] ?? [] { self.linkRoute = nil }
            var routes = newValue
            if let last = routes.last, self.opensBeside(last, in: tab) {
                routes.removeLast()
                self.details[tab] = last
            }
            self.paths[tab] = routes
        })
    }

    /// The tab beside the list of `tab`, on a wide window
    func detail(_ tab: AppTab) -> Route? { details[tab] }

    /// The screens over the first one: the editor's while it's open, or else the selected tab's
    private var current: [Route] {
        get { editor?.path ?? paths[selectedTab] ?? [] }
        set { if let editor { editor.path = newValue } else { paths[selectedTab] = newValue } }
    }

    func push(_ route: Route) {
        linkRoute = nil
        if editor == nil && Router.isEditorRoute(route) {
            showingSettings = false
            editor = EditorStack(root: route)
            return
        }
        if showingSettings {
            switch route {
            case .account, .signIn, .advancedSettings, .reviewResponses, .drafts:
                settingsPath.append(route)
                return
            default:
                // the others belong to a tab, which the settings cover
                showingSettings = false
            }
        }
        if opensBeside(route, in: selectedTab) {
            details[selectedTab] = route
            return
        }
        current.append(route)
    }

    func pop() {
        if showingSettings {
            if !settingsPath.isEmpty { settingsPath.removeLast() }
            return
        }
        if !current.isEmpty { current.removeLast() } else { editor = nil }
    }

    func popToRoot() { current = [] }

    /// Goes back to the first screen of every tab, with the settings closed, as after launching
    func closeEverything() {
        editor = nil
        showingSettings = false
        settingsPath = []
        paths = [:]
        details = [:]
        listHidden = false
    }

    /// Closes the screen of `route` wherever it's open: what it showed was deleted
    func close(_ route: Route) {
        editor?.path.removeAll { $0 == route }
        for tab in AppTab.allCases {
            if paths[tab]?.contains(route) == true { paths[tab]?.removeAll { $0 == route } }
            if details[tab] == route {
                details[tab] = nil
                // there's nothing beside the list any more
                listHidden = false
            }
        }
    }

    /// What's on the screen, which changes when another screen opens or this one closes
    var shownScreen: [AnyHashable] { [selectedTab, current, details[selectedTab], listHidden, editor.map(ObjectIdentifier.init)] }

    /// Whether a tab is on the screen, on its own or beside a list
    var showsTab: Bool { details[selectedTab] != nil || current.last.map(Router.isTabRoute) == true }

    /// What Esc does instead of going back, by what asked for it; the last one in front goes first (`onEscape`)
    @ObservationIgnored private var escapeActions: [(id: UUID, inEditor: Bool, action: () -> Void)] = []

    /// Has Esc do `action` until `removeEscapeAction` is called with the same `id`
    func setEscapeAction(_ id: UUID, _ action: @escaping () -> Void) {
        // a screen the editor covers can set its action again, which still isn't the editor's
        let inEditor = escapeActions.first { $0.id == id }?.inEditor ?? (editor != nil)
        removeEscapeAction(id)
        escapeActions.append((id, inEditor, action))
    }

    func removeEscapeAction(_ id: UUID) { escapeActions.removeAll { $0.id == id } }

    /// Esc was pressed on a keyboard: closes what's open, or goes back a screen
    func escape() {
        if showingSettings {
            if settingsPath.isEmpty { showingSettings = false } else { settingsPath.removeLast() }
        } else if let action = escapeActions.last(where: { $0.inEditor == (editor != nil) })?.action {
            action()
        } else if editor == nil && listHidden && details[selectedTab] != nil {
            listHidden = false
        } else {
            pop()
        }
    }

    /// `swapToTab`: open another version of the tab in place of this one, so Back skips it
    func swapToTab(tabId: String) {
        // beside a list, `push` replaces the tab there
        if !opensBeside(.tab(tabId: tabId), in: selectedTab), case .tab = current.last { current.removeLast() }
        push(.tab(tabId: tabId))
    }

    /// Opens a link in a tab: another tab in place of this one, and anything else of Tabs Lite as a link from outside. Returns false for
    /// any other link. Left to the system, one to tabslite.com opens in Safari, as it comes from this app.
    func openFromTab(_ url: URL) -> Bool {
        guard let route = Router.route(for: url) else { return false }
        if case .tab(let tabId, nil) = route {
            swapToTab(tabId: tabId)
            linkRoute = route
        } else {
            open(url)
        }
        return true
    }

    /// `navigateToPlaylistEntry`: the next or previous song in a playlist replaces the current one
    func openPlaylistEntry(entryId: Int) {
        if !opensBeside(.playlistEntry(entryId: entryId), in: selectedTab), case .playlistEntry = current.last { current.removeLast() }
        push(.playlistEntry(entryId: entryId))
    }

    /// A shared playlist's saved copy replaces the shared playlist, and the tab or new version made in the editor replaces the editor
    func replaceTop(with route: Route) {
        if !current.isEmpty {
            current.removeLast()
        } else if let editor, Router.isEditorRoute(route) {
            editor.root = route
            return
        } else {
            editor = nil
        }
        push(route)
    }

    /// `navigateToDraft`: go on with a draft where the user left off
    func openDraft(_ draft: DraftSummary) {
        let subject = draft.opensFor
        // a new tab whose song is still to be picked
        if subject.songId == nil && subject.editTabId == nil && subject.startingTabId == nil {
            push(.createTab(importUri: nil, draft: draft.editor))
        } else {
            push(.createTabContent(
                songId: subject.songId, tabId: subject.startingTabId, editTabId: subject.editTabId, importUri: nil,
                editOwn: subject.editOwn, draft: draft.editor
            ))
        }
    }

    func showTab(_ tab: AppTab) { selectedTab = tab }

    /// The cast bar asked for the remote, which the tab screen showing next pulls up (and clears)
    var openRemote = false

    /// Whether the picker of TVs is open, which the Cast button asks for and `RootView` shows
    var castPickerOpen = false

    /// ⌘F asked for the search field, which the search field showing next takes (and clears)
    var searchRequested = false

    /// ⌘F: open the search field of the screen showing, or the Search tab's when this one has none. Does nothing in the tab editor, where it
    /// would interrupt writing.
    func requestSearch() {
        if editor != nil { return }
        showingSettings = false
        switch current.last {
        case .search, .savedSearch, .artistSongs, .songVersion: break
        case nil, .tab, .playlistEntry, .playlist, .sharedPlaylist, .createTab, .createTabContent, .account, .signIn, .tvApproval,
             .advancedSettings, .reviewResponses, .drafts, .tuningPicker:
            selectedTab = .search
            popToRoot()
        }
        searchRequested = true
    }

    /// Open a Universal Link (`https://tabslite.com/...`) or `tabslite://` link: a search on the Search tab, the
    /// account and settings in the settings, and anything else on the current tab. All of them open over the tab editor while it's open.
    func open(_ url: URL) {
        guard let route = Router.route(for: url) else { return }
        switch route {
        case .account, .signIn: openAccount()
        case _ where editor != nil:
            push(route)
            linkRoute = route
        case .advancedSettings, .reviewResponses, .drafts:
            settingsPath = [route]
            showingSettings = true
        case .search:
            showingSettings = false
            selectedTab = .search
            push(route)
        default:
            push(route)
            linkRoute = route
        }
    }

    /// Open the account screen in the settings (or over the tab editor, which covers them), unless it's showing already
    func openAccount() {
        switch showingSettings ? settingsPath.last : current.last {
        case .account, .signIn: return
        default: break
        }
        if editor != nil {
            push(.account)
            return
        }
        settingsPath = [.account]
        showingSettings = true
    }

    /// Whether the account screen is open to sign in for something under it (`Route.signIn`)
    var isSigningIn: Bool { settingsPath.contains(.signIn) || editor?.path.contains(.signIn) == true || paths.values.contains { $0.contains(.signIn) } }

    /// Someone signed in: goes back to what they signed in for, and says so
    func finishSignIn() {
        guard isSigningIn else { return }
        settingsPath.removeAll { $0 == .signIn }
        editor?.path.removeAll { $0 == .signIn }
        for tab in paths.keys { paths[tab]?.removeAll { $0 == .signIn } }
        signInNotice = .signedIn
    }

    /// How an email sign-in link went, shown over the window (`SignInLinks`)
    var signInNotice: SignInNotice?

    /// The route a link opens: the deep links Android registers, plus the launch routes CI uses
    static func route(for url: URL) -> Route? {
        let parts = url.pathComponents.filter { $0 != "/" }
        let host = url.host?.lowercased() ?? ""
        // https://tabslite.com/tab/{id} -> ["tab", id]; tabslite://tab/{id} -> host "tab", [id]
        let segments = url.scheme == "tabslite" ? [host] + parts : parts
        guard url.scheme == "tabslite" || host == "tabslite.com" || host == "www.tabslite.com", let first = segments.first else { return nil }
        let arg = segments.count > 1 ? segments[1] : nil
        // the secret of an invite to a private tab or playlist (SharingRules.inviteToJoin)
        let invite = SharingRules.inviteSecret(in: url)
        switch (first, arg) {
        case ("tab", let id?): return .tab(tabId: TabLink.normalizeTabId(id), invite: invite)
        case ("playlist", let id?): return .sharedPlaylist(shareId: id, invite: invite)
        case ("entry", let id?): return Int(id).map { .playlistEntry(entryId: $0) }
        case ("myplaylist", let id?): return Int(id).map { .playlist(playlistId: $0) }
        case ("search", let q?): return .search(query: q)
        case ("savedsearch", let id?): return Int(id).map { .savedSearch(id: $0) }
        case ("song", let id?): return .songVersion(songId: id, type: nil)
        case ("artist", let id?): return .artistSongs(artistId: id)
        case ("create", nil): return .createTab(importUri: nil, songQuery: URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "q" }?.value)
        case ("create", let songId?): return .createTabContent(songId: songId, tabId: segments.count > 2 ? segments[2] : nil, editTabId: nil, importUri: nil)
        case ("createsong", _): return .createTab(importUri: nil, songQuery: arg)
        // only this address: tabslite.com/tv/cast is the page a TV's browser shows
        case ("tv", nil): return .tvApproval(code: URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "code" }?.value)
        case ("account", _): return .account
        case ("settings", "advanced"): return .advancedSettings
        case ("settings", "responses"): return .reviewResponses
        case ("settings", "drafts"): return .drafts
        case ("tunings", _): return .tuningPicker(instrument: arg.flatMap(TunerInstrument.init(rawValue:)))
        default: return nil
        }
    }
}
