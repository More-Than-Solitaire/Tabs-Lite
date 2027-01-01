import SharedStubs
import SwiftUI

/// The previous and next songs of the playlist a tab was opened from (`TabPlaylistNavigation.kt`)
struct PlaylistNavigationBar: View {
    let playlist: TabPlaylistUiState
    let onOpen: (Int) -> Void

    var body: some View {
        HStack {
            Button { if let id = playlist.previousEntryId { onOpen(id) } } label: {
                Image(systemName: "chevron.backward")
            }
            .disabled(playlist.previousEntryId == nil)
            .accessibilityLabel(L.s("shortcut_previous_song"))
            Spacer()
            Label(playlist.title, systemImage: "music.note.list")
                .font(.footnote)
                .lineLimit(1)
            Spacer()
            Button { if let id = playlist.nextEntryId { onOpen(id) } } label: {
                Image(systemName: "chevron.forward")
            }
            .disabled(playlist.nextEntryId == nil)
            .accessibilityLabel(L.s("shortcut_next_song"))
        }
        .font(.title3)
        .padding(.horizontal)
        .padding(.vertical, 10)
        .background(.bar)
    }
}
