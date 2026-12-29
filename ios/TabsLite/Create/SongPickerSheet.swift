import SharedStubs
import SwiftUI

/// Picking the song a new tab is for (`SongPickerSheet.kt`): songs found as the user types, and a new song they can
/// describe instead, which is only added once the tab is submitted
struct SongPickerSheet: View {
    let state: CreateTabUiState
    let viewModel: any CreateTabViewModeling
    @Environment(\.dismiss) private var dismiss
    // what the fields show is kept here, so typing shows at once; taken from the state again when the ViewModel
    // fills them in (a new `revision`)
    @State private var query = ""
    @State private var newSongName = ""
    @State private var newSongArtist = ""
    @State private var addingNewSong = false
    @FocusState private var focus: Field?

    private enum Field: Hashable { case query, newSongName, newSongArtist }

    private var picker: SongPickerState { state.songPicker }
    private var trimmedQuery: String { query.trimmingCharacters(in: .whitespaces) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("label_search_songs"), text: $query)
                        .textInputAutocapitalization(.words)
                        .autocorrectionDisabled()
                        .submitLabel(.search)
                        .focused($focus, equals: .query)
                        .onChange(of: query) { _, text in viewModel.songQueryUpdated(query: text) }
                } header: {
                    Text(L.s("hint_song_picker")).textCase(nil)
                } footer: {
                    switch picker.searchState {
                    case .loading: ProgressView().frame(maxWidth: .infinity)
                    case .error: if let error = L.error(picker.searchState) { Text(error) }
                    case .success: if picker.results.isEmpty { Text(L.s("message_song_picker_no_results")) }
                    case .notStarted: EmptyView()
                    }
                }

                // above the results, so it's in reach however many songs were found
                if addingNewSong {
                    newSongForm
                } else {
                    Section {
                        Button {
                            addingNewSong = true
                            // start the new song from what was searched for
                            if newSongName.trimmingCharacters(in: .whitespaces).isEmpty { newSongName = trimmedQuery }
                            reportNewSong(genre: picker.newSongGenre)
                            focus = newSongName.isEmpty ? .newSongName : .newSongArtist
                        } label: {
                            Label(trimmedQuery.isEmpty ? L.s("action_add_new_song") : L.s("action_add_named_new_song", trimmedQuery), systemImage: "plus.circle")
                        }
                    }
                }

                if !picker.results.isEmpty {
                    Section {
                        ForEach(picker.results) { song in
                            Button {
                                viewModel.songPicked(song: song)
                                dismiss()
                            } label: {
                                LabeledContent {
                                    if !state.songIsNew && song.songName == state.songName && song.artistName == state.artistName {
                                        Image(systemName: "checkmark").foregroundStyle(.tint).accessibilityLabel(L.s("label_picked_song"))
                                    }
                                } label: {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(song.songName).foregroundStyle(Color.primary)
                                        Text(song.artistName).font(.subheadline).foregroundStyle(Color.secondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle(L.s("title_song_picker"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        .presentationDetents([.large])
        .onAppear {
            takeFieldsFromState()
            addingNewSong = state.songIsNew
            if state.songName.isEmpty { focus = .query }
        }
        .onChange(of: picker.revision) { takeFieldsFromState() }
    }

    /// Describing a song that isn't on Tabs Lite yet: its name, artist and genre
    private var newSongForm: some View {
        Section {
            TextField(L.s("label_create_tab_song_name"), text: $newSongName)
                .textInputAutocapitalization(.words)
                .focused($focus, equals: .newSongName)
                .onChange(of: newSongName) { reportNewSong(genre: picker.newSongGenre) }
            VStack(alignment: .leading, spacing: 4) {
                TextField(L.s("label_create_tab_artist_name"), text: $newSongArtist)
                    .textInputAutocapitalization(.words)
                    .focused($focus, equals: .newSongArtist)
                    .onChange(of: newSongArtist) { reportNewSong(genre: picker.newSongGenre) }
                switch picker.artistMatch {
                case .checking: Text(L.s("message_artist_checking")).font(.footnote).foregroundStyle(.secondary)
                case .existing: Label(L.s("message_artist_existing"), systemImage: "checkmark.circle").font(.footnote).foregroundStyle(.secondary)
                case .new: Label(L.s("message_artist_new"), systemImage: "plus.circle").font(.footnote).foregroundStyle(.secondary)
                case .unknown: EmptyView()
                }
            }
            Picker(L.s("label_song_genre"), selection: Binding(get: { picker.newSongGenre }, set: { reportNewSong(genre: $0) })) {
                // a picker needs a tag for what it shows, but not having a genre can't be picked
                if picker.newSongGenre == .other { Text(L.s("label_song_genre_not_set")).tag(SongGenre.other) }
                ForEach(SongGenre.allCases.filter { $0 != .other }, id: \.self) { Text($0.label).tag($0) }
            }
            Button(L.s("action_use_new_song")) {
                viewModel.newSongPicked()
                dismiss()
            }
            .disabled(!picker.canPickNewSong)
        } header: {
            Text(L.s("title_new_song"))
        }
    }

    private func reportNewSong(genre: SongGenre) {
        viewModel.newSongUpdated(songName: newSongName, artistName: newSongArtist, genre: genre)
    }

    private func takeFieldsFromState() {
        query = picker.query
        newSongName = picker.newSongName
        newSongArtist = picker.newSongArtist
    }
}
