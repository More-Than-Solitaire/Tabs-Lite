import SharedStubs
import SwiftUI

/// At the bottom of every screen but the remote while casting (`CastBar.kt`): what the TV shows, with the Cast
/// button to stop. A tap opens the remote.
struct CastBar: View {
    let state: CastBarUiState
    /// Whether it's in the tab bar's accessory, which has its own background
    var inAccessory = false
    let onOpen: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onOpen) {
                VStack(alignment: .leading, spacing: 2) {
                    if let title = state.title { Text(title).font(.headline).lineLimit(1) }
                    Text(subtitle).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(state.tabId == nil)
            .accessibilityHint(L.s("cast_bar_open"))
            .accessibilityIdentifier("castBar")
            #if !FREE
            CastButton()
            #endif
        }
        .padding(.horizontal)
        .padding(.vertical, inAccessory ? 0 : 8)
        .background(inAccessory ? AnyShapeStyle(.clear) : AnyShapeStyle(.bar))
    }

    private var subtitle: String {
        if state.isConnecting { return L.s("tab_remote_connecting", state.tvName) }
        if state.isReconnecting { return L.s("tab_remote_reconnecting", state.tvName) }
        return state.title == nil ? L.s("tab_remote_waiting") : L.s("tab_remote_casting_to", state.tvName)
    }
}
