import SharedStubs
import SwiftUI

/// The previous and next songs of the playlist a tab was opened from (`TabPlaylistNavigation.kt`)
struct PlaylistNavigationBar: View {
    let playlist: TabPlaylistUiState
    let onOpen: (Int) -> Void

    var body: some View {
        HStack {
            Button { if let id = playlist.previousEntryId { onOpen(id) } } label: {
                Image(systemName: "chevron.backward").frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .disabled(playlist.previousEntryId == nil)
            .accessibilityLabel(L.s("shortcut_previous_song"))
            Spacer()
            Label(playlist.title, systemImage: "music.note.list")
                .font(.footnote)
                .lineLimit(1)
            Spacer()
            Button { if let id = playlist.nextEntryId { onOpen(id) } } label: {
                Image(systemName: "chevron.forward").frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .disabled(playlist.nextEntryId == nil)
            .accessibilityLabel(L.s("shortcut_next_song"))
        }
        .font(.title3)
        // the arrows are in the middle of their buttons, so about as far in as the tab's text
        .padding(.horizontal, 4)
        .background(.bar)
    }
}
