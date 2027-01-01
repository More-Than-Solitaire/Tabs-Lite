import SwiftUI

/// What the tab screen showing can do from the keyboard (`TabKeyboardShortcuts.kt`). An action is nil when it
/// does nothing there: transposing a tab without chords, or moving through a playlist without Tabs Lite Pro
/// (which it goes with, as the page turner does) or past its ends.
///
/// Compared by `id`, since closures can't be: without it every update of the tab screen counts as new commands
/// and rebuilds the app's menus, which could go on without end and freeze the app. So anything the closures use that
/// can change belongs in `ID`.
struct TabCommands: Equatable {
    /// What the commands act on, and which of them do something
    struct ID: Equatable {
        var viewModel: ObjectIdentifier
        var canTranspose: Bool
        var nextEntryId: Int?
        var previousEntryId: Int?
    }

    let id: ID
    var biggerText: () -> Void
    var smallerText: () -> Void
    var resetText: () -> Void
    var transposeUp: (() -> Void)?
    var transposeDown: (() -> Void)?
    var toggleAutoscroll: () -> Void
    var stepAutoscrollSpeed: (_ faster: Bool) -> Void
    var toggleFavorite: () -> Void
    var nextSong: (() -> Void)?
    var previousSong: (() -> Void)?

    static func == (a: TabCommands, b: TabCommands) -> Bool { a.id == b.id }
}

private struct TabCommandsKey: FocusedValueKey {
    typealias Value = TabCommands
}

private struct WindowRouterKey: FocusedValueKey {
    typealias Value = Router
}

extension FocusedValues {
    /// The router of the window in front (`WindowRoot`), which the app-wide commands navigate in
    var windowRouter: Router? {
        get { self[WindowRouterKey.self] }
        set { self[WindowRouterKey.self] = newValue }
    }

    /// The keyboard commands of the tab screen showing, if one is
    var tabCommands: TabCommands? {
        get { self[TabCommandsKey.self] }
        set { self[TabCommandsKey.self] = newValue }
    }
}

/// The app's keyboard shortcuts, listed when ⌘ is held (and in the menu bar on iPadOS 26), with the same keys
/// as on Android: ⌘F searches, and on a tab ⌘+ / ⌘− / ⌘0 change the text size, ⌥↑ / ⌥↓ transpose, ⌘↩ starts or
/// pauses autoscroll, ⌘↑ / ⌘↓ change its speed, ⌘D adds it to Favorites, and ⌘← / ⌘→ open the previous or next song in
/// the playlist. ⌘, opens the settings, and ⌘1 to ⌘5 the tab bar's tabs, as in other apps.
struct AppCommands: Commands {
    @FocusedValue(\.windowRouter) private var router
    @FocusedValue(\.tabCommands) private var shownTab

    /// The tab the commands act on: none while the tab editor covers it, where the keys move the cursor
    private var tab: TabCommands? { router?.editor == nil ? shownTab : nil }

    var body: some Commands {
        CommandGroup(after: .newItem) {
            Button(L.s("app_action_description_search")) { router?.requestSearch() }
                .keyboardShortcut("f", modifiers: .command)
                .disabled(router == nil)
        }
        CommandGroup(replacing: .appSettings) {
            Button(L.s("menu_section_settings")) { router?.showingSettings = true }
                .keyboardShortcut(",", modifiers: .command)
                // the settings can't open over the tab editor
                .disabled(router == nil || router?.editor != nil)
        }
        CommandGroup(before: .toolbar) {
            ForEach(Array(AppTab.allCases.enumerated()), id: \.element) { index, tab in
                Button(RootView.title(tab)) {
                    router?.showingSettings = false
                    router?.showTab(tab)
                }
                .keyboardShortcut(KeyEquivalent(Character("\(index + 1)")), modifiers: .command)
                // they would switch tabs under the tab editor, which covers them
                .disabled(router == nil || router?.editor != nil)
            }
            Divider()
        }
        CommandMenu(L.s("shortcut_group_tab")) {
            Button(L.s("shortcut_text_bigger")) { tab?.biggerText() }
                .keyboardShortcut("+", modifiers: .command)
                .disabled(tab == nil)
            Button(L.s("shortcut_text_smaller")) { tab?.smallerText() }
                .keyboardShortcut("-", modifiers: .command)
                .disabled(tab == nil)
            Button(L.s("shortcut_text_reset")) { tab?.resetText() }
                .keyboardShortcut("0", modifiers: .command)
                .disabled(tab == nil)
            Divider()
            Button(L.s("shortcut_transpose_up")) { tab?.transposeUp?() }
                .keyboardShortcut(.upArrow, modifiers: .option)
                .disabled(tab?.transposeUp == nil)
            Button(L.s("shortcut_transpose_down")) { tab?.transposeDown?() }
                .keyboardShortcut(.downArrow, modifiers: .option)
                .disabled(tab?.transposeDown == nil)
            Divider()
            Button(L.s("shortcut_toggle_autoscroll")) { tab?.toggleAutoscroll() }
                .keyboardShortcut(.return, modifiers: .command)
                .disabled(tab == nil)
            Button(L.s("shortcut_autoscroll_faster")) { tab?.stepAutoscrollSpeed(true) }
                .keyboardShortcut(.upArrow, modifiers: .command)
                .disabled(tab == nil)
            Button(L.s("shortcut_autoscroll_slower")) { tab?.stepAutoscrollSpeed(false) }
                .keyboardShortcut(.downArrow, modifiers: .command)
                .disabled(tab == nil)
            Divider()
            Button(L.s("shortcut_favorite")) { tab?.toggleFavorite() }
                .keyboardShortcut("d", modifiers: .command)
                .disabled(tab == nil)
            Divider()
            Button(L.s("shortcut_previous_song")) { tab?.previousSong?() }
                .keyboardShortcut(.leftArrow, modifiers: .command)
                .disabled(tab?.previousSong == nil)
            Button(L.s("shortcut_next_song")) { tab?.nextSong?() }
                .keyboardShortcut(.rightArrow, modifiers: .command)
                .disabled(tab?.nextSong == nil)
        }
    }
}
