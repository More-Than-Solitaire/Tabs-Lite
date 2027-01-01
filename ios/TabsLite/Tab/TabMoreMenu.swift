import SharedStubs
import SwiftUI

/// Shares a tab's link, or opens the share sheet of a private tab, which is shared with people rather than with its link. Nothing for
/// a private tab whose share sheet would be empty.
struct ShareTabButton: View {
    let tab: SharedStubs.Tab
    let state: TabUiState
    /// Whether a private tab's share sheet can be opened
    let canShare: Bool
    let onSharePrivateTab: () -> Void

    var body: some View {
        if state.sharesPrivateTab && canShare {
            if state.offersPrivateSharing {
                Button(action: onSharePrivateTab) { Label(L.s("generic_action_share"), systemImage: "person.badge.plus") }
            }
        } else {
            ShareLink(item: URL(string: TabLink.link(tabId: tab.tabId))!, subject: Text(tab.title)) {
                Label(L.s("generic_action_share"), systemImage: "square.and.arrow.up")
            }
        }
    }
}

/// The tab screen's More menu: playlists, tags, exporting, editing, and how the tab is shown
struct TabMoreMenu: View {
    let tab: SharedStubs.Tab
    let viewModel: any TabViewModeling
    let landscape: Bool
    /// Whether a private tab's share sheet can be opened
    let canShare: Bool
    @Binding var sheets: TabScreenSheets
    /// Asking before deleting the user's own tab
    @Binding var confirmingDelete: Bool
    @Environment(Router.self) private var router

    private var state: TabUiState { viewModel.state }

    var body: some View {
        Menu {
            // while casting they're here rather than in the toolbar, whose title names the song on the TV
            if state.castRemote != nil {
                Button { viewModel.onFavoriteButtonClick() } label: {
                    Label(
                        L.s(state.isFavorite ? "action_remove_from_favorites" : "action_add_to_favorites"),
                        systemImage: state.isFavorite ? "heart.fill" : "heart"
                    )
                }
                ShareTabButton(tab: tab, state: state, canShare: canShare) { sheets.share = true }
            }
            Button { sheets.playlists = true } label: {
                Label(L.s("title_add_to_playlist_dialog"), systemImage: "text.badge.plus")
            }
            Button { sheets.tags = true } label: { Label(L.s("title_tags"), systemImage: "tag") }
            Menu {
                Button { export(as: .pdf) } label: { Label(L.s("generic_action_export_to_pdf"), systemImage: "doc.richtext") }
                Button { export(as: .chordPro) } label: { Label(L.s("action_export_chordpro"), systemImage: "doc.plaintext") }
                Button { export(as: .ultimateGuitar) } label: { Label(L.s("action_export_ultimate_guitar"), systemImage: "doc.plaintext") }
                Button { export(as: .plainText) } label: { Label(L.s("action_export_plain_text"), systemImage: "doc.text") }
            } label: {
                Label(L.s("label_export"), systemImage: "square.and.arrow.up.on.square")
            }
            if state.canEditOwn {
                Menu {
                    // the user's own private, pending or declined tab is changed in place (`navigateToEditOwnTab`)
                    Button {
                        router.push(.createTabContent(songId: tab.songId, tabId: nil, editTabId: tab.tabId, importUri: nil, editOwn: true))
                    } label: {
                        Label(L.s("action_edit_own_tab"), systemImage: "square.and.pencil")
                    }
                    Button {
                        router.push(.createTabContent(songId: tab.songId, tabId: tab.tabId, editTabId: nil, importUri: nil))
                    } label: {
                        Label(L.s("action_add_new_version"), systemImage: "plus.square.on.square")
                    }
                    if state.isOwnTab && tab.isPrivate {
                        Button(role: .destructive) { confirmingDelete = true } label: {
                            Label(L.s("action_delete_tab"), systemImage: "trash")
                        }
                        .disabled(state.isChangingStatus)
                    }
                } label: {
                    Label(L.s("action_edit_tab"), systemImage: "square.and.pencil")
                }
            } else {
                Button { sheets.editChoice = true } label: { Label(L.s("action_edit_tab"), systemImage: "square.and.pencil") }
            }
            Divider()
            if state.showsChords { PinChordsToggle(chords: state.chords, landscape: landscape, viewModel: viewModel) }
            Button { sheets.textAndLayout = true } label: { Label(L.s("tab_text_and_layout"), systemImage: "textformat.size") }
            ChordSettingsMenu(chords: state.chords, landscape: landscape, viewModel: viewModel, from: .menu) { message, pick in
                sheets.onUnlocked = pick
                sheets.proNeeded = message
            }
            viewModeMenu
            if state.keyCalculator != nil {
                Button { sheets.keyCalculator = true } label: { Label(L.s("key_calculator"), systemImage: "plus.forwardslash.minus") }
            }
            // only a tab with chords to follow can be followed; Android hides the switch otherwise
            if state.autoscroll.offersFollowChords {
                Picker(selection: Binding(get: { state.autoscroll.mode }, set: { viewModel.onAutoscrollModeChange(mode: $0) })) {
                    ForEach(AutoscrollMode.allCases, id: \.self) { Text($0.shortLabel).tag($0) }
                } label: {
                    Label(L.s("autoscroll_mode_selection_title"), systemImage: "arrow.down.to.line")
                }
                .pickerStyle(.menu)
            }
            Divider()
            Button { viewModel.onReload() } label: { Label(L.s("generic_action_reload"), systemImage: "arrow.clockwise") }
            Button {
                sheets.feedback = true
            } label: { Label(L.s("tab_action_report_problem"), systemImage: "exclamationmark.bubble") }
        } label: {
            Label(L.s("generic_action_more"), systemImage: "ellipsis.circle")
        }
    }

    /// Picks how much of the tab is shown, for every tab. A mode with nothing of this tab to show can't be picked, and says why.
    private var viewModeMenu: some View {
        Menu {
            Section(L.s("tab_view_mode_all_tabs")) {
                ForEach(TabViewMode.allCases, id: \.self) { mode in
                    let isAvailable = state.availableViewModes.contains(mode)
                    Toggle(isOn: Binding(get: { state.viewMode == mode }, set: { _ in viewModel.onViewModeChange(mode: mode) })) {
                        Text(mode.label)
                        Text(mode.detail(isAvailable: isAvailable))
                    }
                    .disabled(!isAvailable)
                }
            }
        } label: {
            Label(L.s("tab_view_mode_item", state.viewMode.label), systemImage: "eye")
        }
    }

    /// Exports the tab as `format` to a file of the app's own, which the share sheet opens with once it's written
    private func export(as format: TabFileFormat) {
        let file = TabExportFile.make(for: tab, as: format)
        sheets.exporting = file
        viewModel.onExport(format: format, exportFile: file)
    }
}
