import SharedStubs
import SwiftUI

/// The tab bar: Favorites, Popular and Playlists (the Android home screen's three pages), the tuner, and search, each
/// with its own navigation stack of `Route`s. The settings (the Android home menu) open in a sheet from the gear on
/// each tab's first screen, and the tab editor over the whole window (`EditorCover`).
struct RootView: View {
    let factory: any ViewModelFactory
    @Environment(Router.self) private var router
    @State private var homeBox = LazyBox<any HomeViewModeling>()
    @State private var castBarBox = LazyBox<any CastBarViewModeling>()
    @State private var sponsorNoticeBox = LazyBox<any SponsorNoticeViewModeling>()
    /// The editor on the screen: the router's, once what it was opened from has closed (`showEditor`)
    @State private var shownEditor: EditorStack?

    var body: some View {
        let home = homeBox.get { factory.home() }
        let castBar = castBarBox.get { factory.castBar() }
        let selection = Binding(get: { router.selectedTab }, set: { router.selectedTab = $0 })
        Group {
            if #available(iOS 18.0, *) {
                // not `.sidebarAdaptable`: its sidebar would have a second, identical button beside the one that
                // hides the list of songs, for the same five tabs
                TabView(selection: selection) {
                    ForEach(AppTab.allCases.filter { $0 != .search }, id: \.self) { tab in
                        // SwiftUI's Tab: the app's `Tab` is the tab model (Strings.swift)
                        SwiftUI.Tab(Self.title(tab), systemImage: Self.icon(tab), value: tab) {
                            screen(tab, home: home)
                        }
                    }
                    SwiftUI.Tab(Self.title(.search), systemImage: Self.icon(.search), value: AppTab.search, role: .search) {
                        screen(.search, home: home)
                    }
                }
                .castBarAccessory(isVisible: castBar.state.isVisible) { castBarView(castBar, inAccessory: true) }
            } else {
                TabView(selection: selection) {
                    ForEach(AppTab.allCases, id: \.self) { tab in
                        screen(tab, home: home)
                            .tabItem { Label(Self.title(tab), systemImage: Self.icon(tab)) }
                            .tag(tab)
                    }
                }
            }
        }
        // ⌘K searches too, as in many apps; ⌘F is the one listed (`AppCommands`)
        .background {
            Button(L.s("app_action_description_search")) { router.requestSearch() }
                .keyboardShortcut("k", modifiers: .command)
                .opacity(0)
                .accessibilityHidden(true)
        }
        .background {
            KeyHolder(trigger: router.shownScreen, yields: true, isActive: !router.showsTab) { key in
                // a sheet or menu over the screen closes by itself, and what's under it stays
                guard key == .escape, KeyWindow.current?.rootViewController?.presentedViewController == nil else { return false }
                router.escape()
                return true
            }
            .accessibilityHidden(true)
        }
        .fullScreenCover(item: $shownEditor) { EditorCover(editor: $0, home: home, factory: factory) }
        .onChange(of: router.editor.map(ObjectIdentifier.init), initial: true) { showEditor() }
        .environment(\.hasNewReviewResponse, !home.state.newResponses.isEmpty)
        .environment(\.makeManageTags, { factory.manageTags() })
        .sheet(isPresented: Binding(get: { router.showingSettings }, set: { router.showingSettings = $0 }), onDismiss: { router.settingsPath = [] }) {
            SettingsSheet(home: home, factory: factory)
        }
        .modifier(SponsorNoticeModifier(viewModel: sponsorNoticeBox.get { factory.sponsorNotice() }))
        .preferredColorScheme(home.state.appTheme.colorScheme)
        .onChange(of: isWide, initial: true) { _, isWide in
            router.setSplit(isWide)
        }
        // here rather than on the Cast button, whose toolbar changes as casting starts
        .castPicker(isOpen: Binding(get: { router.castPickerOpen && router.editor == nil }, set: { router.castPickerOpen = $0 }), factory: factory)
        // after the sheets, since one only gets what's set outside it
        .environment(\.accountEmail, home.state.accountEmail)
        .onAppear {
            if LaunchArguments.current.sheet == .cast { router.castPickerOpen = true }
            #if DEBUG
            if LaunchArguments.current.landscape {
                KeyWindow.current?.windowScene?.requestGeometryUpdate(.iOS(interfaceOrientations: .landscapeRight))
            }
            if let file = LaunchArguments.current.readyFile {
                DispatchQueue.main.async { _ = FileManager.default.createFile(atPath: file, contents: nil) }
            }
            #endif
        }
        // last, so the settings sheet has it too
        .environment(\.makeSignInPrompt, { factory.signInPrompt() })
    }

    /// Opens the router's editor in place of the one on the screen, or closes that if the router has none
    private func showEditor() {
        shownEditor = nil
        guard let editor = router.editor else { return }
        Task { @MainActor in
            // iOS can't open it while the sheet or dialog it was opened from (the settings, Make it your own) is still closing
            let deadline = Date().addingTimeInterval(3)
            while KeyWindow.current?.rootViewController?.presentedViewController != nil && Date() < deadline {
                try? await Task.sleep(for: .milliseconds(50))
            }
            if router.editor === editor { shownEditor = editor }
        }
    }

    /// Each tab's root screen, with what the TV shows under it while casting on an iOS whose tab bar has no accessory
    @ViewBuilder
    private func screen(_ tab: AppTab, home: any HomeViewModeling) -> some View {
        if #available(iOS 26.1, *) {
            rootScreen(tab, home: home)
        } else {
            let castBar = castBarBox.get { factory.castBar() }
            rootScreen(tab, home: home)
                .safeAreaInset(edge: .bottom, spacing: 0) {
                    if castBar.state.isVisible { castBarView(castBar, inAccessory: false) }
                }
        }
    }

    private func castBarView(_ castBar: any CastBarViewModeling, inAccessory: Bool) -> some View {
        CastBar(state: castBar.state, inAccessory: inAccessory) {
            router.openRemote = true
            if let entryId = castBar.state.entryId {
                router.openPlaylistEntry(entryId: entryId)
            } else if let tabId = castBar.state.tabId {
                router.push(.tab(tabId: tabId))
            }
        }
    }

    /// Each tab's root screen, in its own navigation stack
    @ViewBuilder
    private func rootScreen(_ tab: AppTab, home: any HomeViewModeling) -> some View {
        switch tab {
        case .favorites: stack(.favorites) { SongListScreen(list: .favorites, viewModel: home) }
        case .popular: stack(.popular) { SongListScreen(list: .popular, viewModel: home) }
        case .playlists: stack(.playlists) { PlaylistsScreen(viewModel: home) }
        case .tuner: stack(.tuner) { WithViewModel(make: { factory.tuner() }) { TunerScreen(viewModel: $0) } }
        case .search: stack(.search) { SearchHomeScreen(viewModel: home) }
        }
    }

    /// What a tab is called
    static func title(_ tab: AppTab) -> String {
        switch tab {
        case .favorites: L.s("title_favorites_playlist")
        case .popular: L.s("title_popular_playlist")
        case .playlists: L.s("title_playlists_page")
        case .tuner: L.s("tuner_title")
        case .search: L.s("app_action_description_search")
        }
    }

    private static func icon(_ tab: AppTab) -> String {
        switch tab {
        case .favorites: "heart"
        case .popular: "flame"
        case .playlists: "music.note.list"
        case .tuner: "tuningfork"
        case .search: "magnifyingglass"
        }
    }

    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    /// Wide enough for a tab beside the list: an iPad (not a large iPhone in landscape, which is too short)
    private var isWide: Bool { horizontalSizeClass == .regular && verticalSizeClass == .regular }

    /// How wide the list beside the tab is
    private static let listWidth: CGFloat = 340

    /// The tab beside the list, or what to do to see one, with the button that hides the list
    private func detail(_ tab: AppTab) -> some View {
        Group {
            if let route = router.detail(tab) {
                // a new identity for each tab, so it gets its own ViewModel
                RouteDestination(route: route, factory: factory).id(route)
            } else {
                ContentUnavailableView(L.s("list_detail_no_tab_picked"), systemImage: "music.note.list")
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button { withAnimation { router.listHidden.toggle() } } label: {
                    Label(L.s(router.listHidden ? "ios_show_list" : "ios_hide_list"), systemImage: "sidebar.leading")
                }
            }
        }
    }

    @ViewBuilder
    private func stack<Content: View>(_ tab: AppTab, @ViewBuilder root: () -> Content) -> some View {
        let list = NavigationStack(path: router.path(tab)) {
            root().navigationDestination(for: Route.self) { route in
                // a new identity for each route, so one that replaces another at the same depth (the next song in
                // a playlist, another version of a tab) gets its own ViewModel
                RouteDestination(route: route, factory: factory).id(route)
            }
        }
        if Router.splitTabs.contains(tab) && isWide {
            // a wide window (iPad): the tab picked from the list shows beside it, and a button on it hides the list for
            // playing (TabListDetail on Android). Not a NavigationSplitView: inside a tab view, iPadOS starts its
            // sidebar below an empty band as high as the tab bar.
            HStack(spacing: 0) {
                HStack(spacing: 0) {
                    list.frame(width: Self.listWidth)
                    Divider().ignoresSafeArea(edges: .bottom)
                }
                // moved off the edge rather than removed, so the list keeps its place while it's hidden
                .padding(.leading, router.listHidden ? -(Self.listWidth + 1) : 0)
                .disabled(router.listHidden)
                .accessibilityHidden(router.listHidden)
                NavigationStack { detail(tab) }
            }
        } else {
            list
        }
    }
}

/// The settings in their own navigation stack, over the tabs
private struct SettingsSheet: View {
    let home: any HomeViewModeling
    let factory: any ViewModelFactory
    @Environment(Router.self) private var router

    var body: some View {
        NavigationStack(path: Binding(get: { router.settingsPath }, set: { router.settingsPath = $0 })) {
            SettingsScreen(viewModel: home)
                .navigationDestination(for: Route.self) { route in
                    RouteDestination(route: route, factory: factory).id(route)
                }
        }
        .background {
            KeyHolder(trigger: router.settingsPath) { key in
                guard key == .escape else { return false }
                router.escape()
                return true
            }
            .accessibilityHidden(true)
        }
        .modifier(SignInNoticeModifier(inSettings: true))
        // a sheet doesn't follow the window when the theme changes while it's open
        .preferredColorScheme(home.state.appTheme.colorScheme)
    }
}

extension View {
    /// Opens the picker of TVs over this
    func castPicker(isOpen: Binding<Bool>, factory: any ViewModelFactory) -> some View {
        sheet(isPresented: isOpen) {
            WithViewModel(make: { factory.castPicker() }) { CastPickerSheet(viewModel: $0) }
        }
    }
}

private extension View {
    /// Shows `bar` above the tab bar, where Music has its player, on an iOS that has a place for it (26.1)
    @ViewBuilder
    func castBarAccessory(isVisible: Bool, @ViewBuilder bar: () -> some View) -> some View {
        if #available(iOS 26.1, *) {
            tabViewBottomAccessory(isEnabled: isVisible, content: bar)
        } else {
            self
        }
    }
}

/// Builds each route's screen with its ViewModel, as `RootNavHost.kt` registers each destination
struct RouteDestination: View {
    let route: Route
    let factory: any ViewModelFactory
    @Environment(Router.self) private var router

    var body: some View {
        switch route {
        case .tab(let tabId, let invite):
            // a private tab opened from an invite link also gets the ViewModel to join it
            WithViewModel(make: { (factory.tab(tabId: tabId, openedWithInvite: invite != nil, openedFromLink: router.linkRoute == route), invite.map { factory.join(target: .tab, id: tabId, secret: $0) }) }) { viewModels in
                TabScreen(viewModel: viewModels.0, join: viewModels.1, makeSharing: { factory.tabSharing(tabId: $0) }, onDeleted: { router.close(route) })
            }
        case .playlistEntry(let entryId):
            WithViewModel(make: { factory.playlistEntry(entryId: entryId) }) { viewModel in
                TabScreen(viewModel: viewModel, makeSharing: { factory.tabSharing(tabId: $0) }, onDeleted: { router.close(route) })
            }
        case .playlist(let playlistId):
            WithViewModel(make: { factory.playlist(playlistId: playlistId) }) { PlaylistScreen(viewModel: $0) }
        case .sharedPlaylist(let shareId, let invite):
            WithViewModel(make: { (factory.sharedPlaylist(shareId: shareId), invite.map { factory.join(target: .playlist, id: shareId, secret: $0) }) }) { viewModels in
                SharedPlaylistScreen(viewModel: viewModels.0, join: viewModels.1)
            }
        case .search(let query, let tagIds, let recent):
            WithViewModel(make: { factory.search(definition: SearchDefinition(query: query, tagIds: tagIds, recent: recent)) }) {
                SearchResultsScreen(viewModel: $0, purpose: .search)
            }
        case .savedSearch(let id):
            WithViewModel(make: { factory.savedSearch(id: id) }) { SearchResultsScreen(viewModel: $0, purpose: .search) }
        case .artistSongs(let artistId, let artistName):
            WithViewModel(make: { factory.artistSongs(artistId: artistId, artistName: artistName) }) { SearchResultsScreen(viewModel: $0, purpose: .artist(name: artistName)) }

        case .songVersion(let songId, let type):
            WithViewModel(make: { factory.songVersions(songId: songId, type: type) }) { SongVersionScreen(viewModel: $0) }
        case .createTab(let importUri, let songQuery, let draft):
            WithViewModel(make: { factory.createTab(songId: nil, tabId: nil, editTabId: nil, editOwn: false, importFile: importUri, songQuery: songQuery, draft: draft) }) { CreateTabContentScreen(viewModel: $0) }
        case .createTabContent(let songId, let tabId, let editTabId, let importUri, let editOwn, let review, let draft):
            WithViewModel(make: { factory.createTab(songId: songId, tabId: tabId, editTabId: editTabId, editOwn: editOwn, importFile: importUri, songQuery: nil, draft: draft) }) { CreateTabContentScreen(viewModel: $0, openReview: review) }
        case .account:
            WithViewModel(make: { factory.account() }) { AccountScreen(viewModel: $0) }
        case .signIn:
            WithViewModel(make: { factory.account() }) { AccountScreen(viewModel: $0, onSignedIn: { router.finishSignIn() }) }
        case .tvApproval(let code):
            WithViewModel(make: { factory.tvApproval(linkCode: code) }) { TvApprovalScreen(viewModel: $0) }
        case .advancedSettings:
            WithViewModel(make: { factory.advancedSettings() }) { AdvancedSettingsScreen(viewModel: $0) }
        case .reviewResponses:
            WithViewModel(make: { factory.reviewResponses() }) { ReviewResponsesScreen(viewModel: $0) }
        case .drafts:
            WithViewModel(make: { factory.drafts() }) { DraftsScreen(viewModel: $0) }
        case .tuningPicker(let instrument):
            WithViewModel(make: { factory.tuningPicker(instrument: instrument) }) { TuningPickerScreen(viewModel: $0) }
        }
    }
}

/// Holds a value made the first time it's needed, for the life of the view that holds the box
final class LazyBox<T> {
    private var value: T?
    func get(_ make: () -> T) -> T {
        if let value { return value }
        let made = make()
        value = made
        return made
    }
}

/// Makes a screen's ViewModel once, when the screen first appears in the hierarchy, and keeps it while the
/// screen is there (`viewModel { ... }` in an Android destination)
struct WithViewModel<VM, Content: View>: View {
    let make: () -> VM
    @ViewBuilder let content: (VM) -> Content
    @State private var box = LazyBox<VM>()

    var body: some View {
        content(box.get(make))
    }
}
