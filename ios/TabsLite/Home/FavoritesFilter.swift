import SharedStubs
import SwiftUI

/// The field to find favorites or playlists in, over the list, with a button that closes the filter (`FindField` in `FavoritesFilter.kt`)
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

/// The row to filter Favorites with, above the keyboard
struct FavoritesFilterRow: View {
    let filter: SongFilterUiState
    /// The text of the `FindField`
    @Binding var text: String
    let viewModel: any HomeViewModeling
    let focused: FocusState<Bool>.Binding
    @State private var managingTags = false

    var body: some View {
        FilterRow(onTextButton: type) {
            ForEach(filter.groups, id: \.self) { group in
                let options = filter.options[group] ?? []
                FilterMenu(title: group.label, isActive: options.contains(where: \.picked)) {
                    ForEach(options, id: \.value) { option in
                        let title = L.s("filter_value_with_count", option.value.label(in: filter), option.count)
                        Toggle(isOn: Binding(get: { option.picked }, set: { _ in viewModel.toggleFavoritesFilter(value: option.value) })) {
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
        viewModel.onFavoritesTextButtonUsed(button: button)
        if FocusedTextField.type(button) { return }
        // the keyboard was closed: at the end of the text, where the cursor goes when the field gets the keyboard
        let end = text.utf16.count
        text = button.type(in: text, selection: end..<end).text
        focused.wrappedValue = true
    }
}

/// Above the filtered favorites: what they're filtered by, how many match, and Clear
struct FavoritesFilterSummary: View {
    let filter: SongFilterUiState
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
                    Text(L.s("ios_favorites_filter_count", String(filter.shownCount), String(filter.totalCount)))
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
