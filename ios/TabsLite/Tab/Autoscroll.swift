import SharedStubs
import SwiftUI

/// The autoscroll button (`AutoscrollFloatingActionButton.kt`). While scrolling it's the pause button, with the speed slider beside
/// it and the choice between a set speed and Smart Scroll above, or unless `revealed` only the button, at the opacity set in
/// advanced settings (which can be none at all).
struct AutoscrollControls: View {
    let autoscroll: AutoscrollUiState
    /// Shows all of the controls while scrolling
    var revealed = false
    let onToggle: () -> Void
    let onSpeedChange: (Double) -> Void
    let onSpeedChangeFinished: () -> Void
    let onModeChange: (AutoscrollMode) -> Void
    /// Called when the speed or the mode is changed, to keep the controls `revealed` for longer
    let onUse: () -> Void
    /// Whether a finger is on the slider, which mustn't disappear under it
    @State private var draggingSpeed = false

    private var isFaded: Bool { !autoscroll.paused && !draggingSpeed && !revealed }
    /// Whether the controls for how it scrolls are shown, which it only has while it does
    private var showsAll: Bool { !autoscroll.paused && !isFaded }

    var body: some View {
        VStack(alignment: .trailing, spacing: 10) {
            if showsAll && autoscroll.offersFollowChords { modePicker.transition(.opacity) }
            HStack(spacing: 10) {
                if showsAll && autoscroll.mode == .timed {
                    speedSlider.transition(.opacity)
                } else if showsAll, let status = autoscroll.followStatus {
                    Label(status.label, systemImage: "waveform")
                        .font(.footnote)
                        .padding(.horizontal, 12)
                        .frame(height: 36)
                        .background(.regularMaterial, in: Capsule())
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
        }
        .opacity(isFaded ? autoscroll.buttonOpacity : 1)
        .allowsHitTesting(!isFaded || autoscroll.buttonOpacity > 0)
        .animation(.easeInOut(duration: 0.2), value: autoscroll.paused)
    }

    private var speedSlider: some View {
        HStack(spacing: 8) {
            Image(systemName: "tortoise").foregroundStyle(.secondary).accessibilityHidden(true)
            Slider(
                value: Binding(get: { autoscroll.sliderPosition }, set: onSpeedChange),
                in: 0...1,
                onEditingChanged: { editing in
                    draggingSpeed = editing
                    onUse()
                    if !editing { onSpeedChangeFinished() }
                }
            )
            .frame(maxWidth: 200)
            .accessibilityLabel(L.s("autoscroll_speed"))
            Image(systemName: "hare").foregroundStyle(.secondary).accessibilityHidden(true)
        }
        .padding(.horizontal, 14)
        .frame(height: 48)
        .background(.regularMaterial, in: Capsule())
    }

    /// Signed out, picking Smart Scroll asks to sign in first, so it may not change
    private var modePicker: some View {
        Picker(L.s("autoscroll_mode_selection_title"), selection: Binding(get: { autoscroll.mode }, set: { onModeChange($0); onUse() })) {
            ForEach(AutoscrollMode.allCases, id: \.self) { Text($0.shortLabel).tag($0) }
        }
        .pickerStyle(.segmented)
        .labelsHidden()
        .frame(maxWidth: 280)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 9))
    }
}

extension AutoscrollMode {
    /// Its name on the tab, where the feature goes by its own
    var shortLabel: String { self == .timed ? L.s("autoscroll_mode_timed") : L.s("smart_scroll_title") }
}
