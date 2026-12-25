import SharedStubs
import SwiftUI

/// The autoscroll button, with a speed button that shows the slider (`AutoscrollFloatingActionButton.kt`). While
/// scrolling the buttons fade to the opacity set in advanced settings, which can be none at all, until `revealed`.
struct AutoscrollControls: View {
    let autoscroll: AutoscrollUiState
    /// Shows the buttons in full while scrolling
    var revealed = false
    /// Shows the speed slider, as its button does
    var speedRevealed = false
    let onToggle: () -> Void
    let onSpeedChange: (Double) -> Void
    let onSpeedChangeFinished: () -> Void
    @State private var showingSpeed = false

    private var showsSpeed: Bool { showingSpeed || speedRevealed }
    private var isFaded: Bool { !autoscroll.paused && !showsSpeed && !revealed }

    var body: some View {
        HStack(spacing: 10) {
            if showsSpeed && autoscroll.mode == .timed {
                HStack(spacing: 8) {
                    Image(systemName: "tortoise").foregroundStyle(.secondary).accessibilityHidden(true)
                    Slider(
                        value: Binding(get: { autoscroll.sliderPosition }, set: onSpeedChange),
                        in: 0...1,
                        onEditingChanged: { editing in if !editing { onSpeedChangeFinished() } }
                    )
                    .frame(maxWidth: 200)
                    .accessibilityLabel(L.s("smart_scroll_title"))
                    Image(systemName: "hare").foregroundStyle(.secondary).accessibilityHidden(true)
                }
                .padding(.horizontal, 14)
                .frame(height: 48)
                .background(.regularMaterial, in: Capsule())
                .transition(.move(edge: .trailing).combined(with: .opacity))
            } else if autoscroll.mode == .followChords, !autoscroll.paused, let status = autoscroll.followStatus {
                Label(status.label, systemImage: "waveform")
                    .font(.footnote)
                    .padding(.horizontal, 12)
                    .frame(height: 36)
                    .background(.regularMaterial, in: Capsule())
            }
            if autoscroll.mode == .timed {
                Button { withAnimation(.easeInOut(duration: 0.2)) { showingSpeed.toggle() } } label: {
                    Image(systemName: "gauge.with.dots.needle.50percent")
                        .font(.title3)
                        .frame(width: 44, height: 44)
                        .background(.regularMaterial, in: Circle())
                }
                .accessibilityLabel(L.s("smart_scroll_title"))
            }
            Button(action: onToggle) {
                Image(systemName: autoscroll.paused ? (autoscroll.mode == .timed ? "play.fill" : "waveform") : "pause.fill")
                    .font(.title2)
                    .frame(width: 56, height: 56)
                    .background(.tint, in: Circle())
                    .onTint()
                    .shadow(radius: 3, y: 1)
            }
            .accessibilityLabel(autoscroll.paused ? L.s("generic_action_play") : L.s("generic_action_pause"))
        }
        .opacity(isFaded ? autoscroll.buttonOpacity : 1)
        .allowsHitTesting(!isFaded || autoscroll.buttonOpacity > 0)
        .animation(.easeInOut(duration: 0.2), value: autoscroll.paused)
    }
}
