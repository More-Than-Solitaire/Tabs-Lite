import SharedStubs
import SwiftUI

/// Filters a list of songs: the system's search field, pulled down from under the title, and the row of filters while it's open
private struct SongSearchModifier: ViewModifier {
    /// What the empty field says it finds
    let prompt: String
    /// What the songs are filtered by, or nil while they aren't
    let filter: SongFilterUiState?
    /// The screen's, as the ViewModel's text comes back too late to type into
    @Binding var text: String
    @Binding var isPresented: Bool
    /// Whether songs are being picked, which Esc then ends first
    let isEditing: Bool
    let actions: SongSearchActions

    func body(content: Content) -> some View {
        content
            .searchable(text: $text, isPresented: $isPresented, placement: .navigationBarDrawer(displayMode: .automatic), prompt: prompt)
            .keepsToolbarWhileSearching()
            .autocorrectionDisabled()
            .textInputAutocapitalization(.never)
            // above the keyboard while it's open, and otherwise above the tab bar
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if isPresented, let filter {
                    SongFilterRow(
                        filter: filter, text: $text, onToggle: actions.onToggle, onTextButtonUsed: actions.onTextButtonUsed,
                        onMoreFilters: actions.onMoreFilters
                    )
                }
            }
            .onChange(of: isPresented) { _, open in
                if open {
                    actions.onOpen()
                } else {
                    text = ""
                    actions.onClose()
                }
            }
            .onChange(of: text) { _, text in actions.onText(text) }
            .onAppear {
                // the ViewModel can outlive this view (an iPad window made narrower rebuilds it), and would go on filtering with no field
                if let filter, !isPresented {
                    text = filter.text
                    isPresented = true
                }
            }
            .onEscape(when: isPresented && !isEditing) { isPresented = false }
    }
}

/// What `songSearch` does with the ViewModel's filter
struct SongSearchActions {
    let onOpen: () -> Void
    let onClose: () -> Void
    let onText: (String) -> Void
    let onToggle: (FilterValue) -> Void
    /// A button typed search syntax, for the usage metrics
    let onTextButtonUsed: (SearchTextButton) -> Void
    /// Gets the filters that aren't there yet, or nil if they all are
    var onMoreFilters: (() -> Void)?
}

extension View {
    /// Lets the user find songs in the list, and filter it, while `isPresented`
    func songSearch(
        _ prompt: String, filter: SongFilterUiState?, text: Binding<String>, isPresented: Binding<Bool>, isEditing: Bool = false, actions: SongSearchActions
    ) -> some View {
        modifier(SongSearchModifier(prompt: prompt, filter: filter, text: text, isPresented: isPresented, isEditing: isEditing, actions: actions))
    }

    /// Leaves the title and the toolbar above an open search field, so songs that were found can be picked
    @ViewBuilder func keepsToolbarWhileSearching() -> some View {
        if #available(iOS 17.1, *) { searchPresentationToolbarBehavior(.avoidHidingContent) } else { self }
    }
}

/// The row to filter a list of songs with, above the keyboard
struct SongFilterRow: View {
    let filter: SongFilterUiState
    /// The text of the search field
    @Binding var text: String
    let onToggle: (FilterValue) -> Void
    /// A button typed search syntax, for the usage metrics
    let onTextButtonUsed: (SearchTextButton) -> Void
    /// Gets the groups that aren't there yet, or nil if they all are
    var onMoreFilters: (() -> Void)?
    @State private var managingTags = false

    var body: some View {
        FilterRow(onTextButton: type, onMoreFilters: onMoreFilters) {
            ForEach(filter.groups, id: \.self) { group in
                let options = filter.options[group] ?? []
                FilterMenu(title: group.label, isActive: options.contains(where: \.picked)) {
                    ForEach(options, id: \.value) { option in
                        let title = L.s("filter_value_with_count", option.value.label(in: filter), option.count)
                        Toggle(isOn: Binding(get: { option.picked }, set: { _ in onToggle(option.value) })) {
                            if let color = option.value.tagColor(in: filter) { TagMenuLabel(title: title, color: color) } else { Text(title) }
                        }
                    }
                    if group == .tags { ManageTagsButton { managingTags = true } }
                }
            }
        }
        .background(.bar)
        .manageTagsSheet(isPresented: $managingTags)
    }

    private func type(_ button: SearchTextButton) {
        onTextButtonUsed(button)
        if FocusedTextField.type(button) { return }
        // the keyboard was closed: at the end of the text
        let end = text.utf16.count
        text = button.type(in: text, selection: end..<end).text
    }
}

/// Above filtered songs: what they're filtered by, how many match, and Clear
struct SongFilterSummary: View {
    let filter: SongFilterUiState
    /// How many songs match
    let countText: String
    let onToggle: (FilterValue) -> Void
    let onClear: () -> Void

    var body: some View {
        HStack {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(filter.picked, id: \.self) { value in
                        let label = value.label(in: filter)
                        Button { onToggle(value) } label: {
                            FilterRowLabel(text: label, systemImage: "xmark", isActive: true, tagColor: value.tagColor(in: filter))
                        }
                        .accessibilityLabel(L.s("action_remove_filter", label))
                    }
                    Text(countText)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
            }
            Button(L.s("generic_action_clear"), action: onClear)
        }
        // each button is its own: in a list, a plain row would send a tap to all of them
        .buttonStyle(.borderless)
    }
}

/// Below the favorites that are in the picked playlist: how many of its songs aren't favorites, and a button that opens it
struct MoreInPlaylistRow: View {
    let more: SongFilterUiState.MoreInPlaylist
    let onOpen: () -> Void

    var body: some View {
        HStack {
            Text(L.plural("favorites_filter_more_in_playlist", more.count, more.title))
                .font(.subheadline)
                .foregroundStyle(.secondary)
            Spacer()
            Button(L.s("action_open_playlist"), action: onOpen).buttonStyle(.borderless)
        }
    }
}
