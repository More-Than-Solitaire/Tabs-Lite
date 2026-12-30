import SharedStubs
import SwiftUI

/// The field to find songs or playlists in, over the list, with a button that closes the filter (`FindField` in `SongFilter.kt`)
struct FindField: View {
    /// What the empty field says it finds
    let hint: String
    /// The screen's, as the ViewModel's text comes back too late to type into
    @Binding var text: String
    let focused: FocusState<Bool>.Binding
    let onClose: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            HStack(spacing: 6) {
                Image(systemName: "magnifyingglass").foregroundStyle(.secondary).accessibilityHidden(true)
                TextField(hint, text: $text)
                    .focused(focused)
                    .submitLabel(.search)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                if !text.isEmpty {
                    Button { text = "" } label: {
                        Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                    }
                    .accessibilityLabel(L.s("generic_action_clear"))
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(.quaternary, in: RoundedRectangle(cornerRadius: 10))
            Button(L.s("generic_action_cancel"), action: onClose)
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
        .background(.bar)
    }
}

/// The row to filter a list of songs with, above the keyboard
struct SongFilterRow: View {
    let filter: SongFilterUiState
    /// The text of the `FindField`
    @Binding var text: String
    let onToggle: (FilterValue) -> Void
    /// A button typed search syntax, for the usage metrics
    let onTextButtonUsed: (SearchTextButton) -> Void
    let focused: FocusState<Bool>.Binding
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
        // the keyboard was closed: at the end of the text, where the cursor goes when the field gets the keyboard
        let end = text.utf16.count
        text = button.type(in: text, selection: end..<end).text
        focused.wrappedValue = true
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

/// The toolbar's button that opens and closes the filter of a list, filled in while it's open
struct FilterButton: View {
    let isOpen: Bool
    let onToggle: () -> Void

    var body: some View {
        Button(action: onToggle) {
            Label(L.s("action_filter"), systemImage: isOpen ? "line.3.horizontal.decrease.circle.fill" : "line.3.horizontal.decrease.circle")
        }
    }
}
