import SharedStubs
import SwiftUI

/// The tab bar: Favorites, Popular and Playlists (the Android home screen's three pages), the tuner, and
/// settings (the Android home menu). Each tab has its own navigation stack of `Route`s.
struct RootView: View {
    let factory: any ViewModelFactory
    @Environment(Router.self) private var router
    @State private var homeBox = LazyBox<any HomeViewModeling>()

    var body: some View {
        let home = homeBox.get { factory.home() }
        TabView(selection: Binding(get: { router.selectedTab }, set: { router.selectedTab = $0 })) {
            stack(.favorites) { SongListScreen(list: .favorites, viewModel: home) }
                .tabItem { Label(L.s("title_favorites_playlist"), systemImage: "heart") }
                .tag(AppTab.favorites)
            stack(.popular) { SongListScreen(list: .popular, viewModel: home) }
                .tabItem { Label(L.s("title_popular_playlist"), systemImage: "flame") }
                .tag(AppTab.popular)
            stack(.playlists) { PlaylistsScreen(viewModel: home) }
                .tabItem { Label(L.s("title_playlists_page"), systemImage: "music.note.list") }
                .tag(AppTab.playlists)
            stack(.tuner) { WithViewModel(make: { factory.tuner() }) { TunerScreen(viewModel: $0) } }
                .tabItem { Label(L.s("tuner_title"), systemImage: "tuningfork") }
                .tag(AppTab.tuner)
            stack(.settings) { SettingsScreen(viewModel: home) }
                .tabItem { Label(L.s("menu_section_settings"), systemImage: "gearshape") }
                .tag(AppTab.settings)
        }
        .preferredColorScheme(home.state.appTheme.colorScheme)
        .onChange(of: horizontalSizeClass, initial: true) { _, sizeClass in
            router.setSplit(sizeClass == .regular)
        }
    }

    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @ViewBuilder
    private func stack<Content: View>(_ tab: AppTab, @ViewBuilder root: () -> Content) -> some View {
        let list = NavigationStack(path: router.path(tab)) {
            root().navigationDestination(for: Route.self) { route in
                RouteDestination(route: route, factory: factory)
            }
        }
        if Router.splitTabs.contains(tab) && horizontalSizeClass == .regular {
            // a wide window (iPad): the tab picked from the list shows beside it, and the sidebar button hides the
            // list for playing (TabListDetail on Android)
            NavigationSplitView(columnVisibility: Binding(
                get: { router.listHidden ? .detailOnly : .all },
                set: { router.listHidden = $0 == .detailOnly }
            )) {
                list.navigationSplitViewColumnWidth(min: 320, ideal: 360, max: 420)
            } detail: {
                NavigationStack {
                    if let route = router.detail(tab) {
                        // a new identity for each tab, so it gets its own ViewModel
                        RouteDestination(route: route, factory: factory).id(route)
                    } else {
                        Text(L.s("list_detail_no_tab_picked"))
                            .font(.body)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                            .padding(32)
                    }
                }
            }
            .navigationSplitViewStyle(.balanced)
        } else {
            list
        }
    }
}

/// Builds each route's screen with its ViewModel, as `RootNavHost.kt` registers each destination
struct RouteDestination: View {
    let route: Route
    let factory: any ViewModelFactory

    var body: some View {
        switch route {
        case .tab(let tabId, let invite):
            // a private tab opened from an invite link also gets the ViewModel to join it
            WithViewModel(make: { (factory.tab(tabId: tabId, openedWithInvite: invite != nil), invite.map { factory.join(target: .tab, id: tabId, secret: $0) }) }) { viewModels in
                TabScreen(viewModel: viewModels.0, join: viewModels.1, makeSharing: { factory.tabSharing(tabId: $0) })
            }
        case .playlistEntry(let entryId):
            WithViewModel(make: { factory.playlistEntry(entryId: entryId) }) { TabScreen(viewModel: $0, makeSharing: { factory.tabSharing(tabId: $0) }) }
        case .playlist(let playlistId):
            WithViewModel(make: { factory.playlist(playlistId: playlistId) }) { PlaylistScreen(viewModel: $0) }
        case .sharedPlaylist(let shareId, let invite):
            WithViewModel(make: { (factory.sharedPlaylist(shareId: shareId), invite.map { factory.join(target: .playlist, id: shareId, secret: $0) }) }) { viewModels in
                SharedPlaylistScreen(viewModel: viewModels.0, join: viewModels.1)
            }
        case .search(let query):
            WithViewModel(make: { factory.search(query: query) }) { SearchResultsScreen(viewModel: $0, purpose: .search) }
        case .artistSongs(let artistId):
            WithViewModel(make: { factory.artistSongs(artistId: artistId) }) { SearchResultsScreen(viewModel: $0, purpose: .artist) }
        case .songSelection(let query, let importUri):
            WithViewModel(make: { factory.songSelection(query: query) }) { SearchResultsScreen(viewModel: $0, purpose: .songSelection(importUri: importUri)) }
        case .songVersion(let songId, let type):
            WithViewModel(make: { factory.songVersions(songId: songId, type: type) }) { SongVersionScreen(viewModel: $0) }
        case .createSong(let songName, let importUri):
            WithViewModel(make: { factory.createSong(songName: songName) }) { CreateSongScreen(viewModel: $0, importUri: importUri) }
        case .createTab(let importUri):
            WithViewModel(make: { factory.createTabStart() }) { CreateTabStartScreen(viewModel: $0, importUri: importUri) }
        case .createTabContent(let songId, let tabId, let editTabId, let importUri):
            WithViewModel(make: { factory.createTab(songId: songId, tabId: tabId, editTabId: editTabId, importFile: importUri) }) { CreateTabContentScreen(viewModel: $0) }
        case .account:
            WithViewModel(make: { factory.account() }) { AccountScreen(viewModel: $0) }
        case .advancedSettings:
            WithViewModel(make: { factory.advancedSettings() }) { AdvancedSettingsScreen(viewModel: $0) }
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
