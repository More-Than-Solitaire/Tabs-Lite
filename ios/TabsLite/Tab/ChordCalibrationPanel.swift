import SharedStubs
import SwiftUI

/// The panel at the bottom of the tab while calibrating chord following, in place of the autoscroll button
/// (`ChordCalibrationPanel.kt`): the chord to play now and the next one, how to calibrate, how far along it is,
/// and the Next chord button
struct ChordCalibrationPanel: View {
    let state: ChordCalibrationUiState
    /// How chord names are written
    var notation: ChordNotation = .english
    let onNext: () -> Void
    let onDone: () -> Void
    let onCancel: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(L.s("chord_follow_calibration_title"))
                .font(.headline)
            if state.fitting {
                Text(L.s("chord_follow_calibration_fitting"))
                    .font(.subheadline)
                ProgressView()
                    .progressViewStyle(.linear)
                    .padding(.top, 4)
            } else {
                HStack(alignment: .firstTextBaseline) {
                    Text(L.s("chord_follow_calibration_now", notation.display(state.chord)))
                        .font(.title2.bold())
                        .foregroundStyle(.tint)
                    Spacer()
                    Text(state.nextChord.map { L.s("chord_follow_calibration_up_next", notation.display($0)) } ?? L.s("chord_follow_calibration_last_chord"))
                        .font(.headline)
                        .foregroundStyle(.secondary)
                }
                Text(L.s("chord_follow_calibration_instructions"))
                    .font(.subheadline)
                    .fixedSize(horizontal: false, vertical: true)
                // only until the player starts, so the panel then covers less of the tab
                if state.chordChanges == 0 {
                    Text(L.s("chord_follow_calibration_tips"))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Text(progress)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                Button(action: onNext) {
                    Text(L.s("chord_follow_calibration_next"))
                        .font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.tintProminent)
                .disabled(state.nextChord == nil)
                .padding(.top, 4)
                HStack {
                    Spacer()
                    Button(L.s("generic_action_cancel"), action: onCancel)
                    Button(L.s("chord_follow_calibration_done"), action: onDone)
                        .disabled(!state.canFinish)
                }
                .buttonStyle(.borderless)
            }
        }
        .padding(16)
        .frame(maxWidth: 480)
        // the shadow is the background's: on the panel itself, the material lets its text cast one too
        .background { RoundedRectangle(cornerRadius: 16).fill(.regularMaterial).shadow(radius: 3, y: 1) }
        .accessibilityElement(children: .contain)
    }

    private var progress: String {
        state.canFinish
            ? L.s("chord_follow_calibration_ready")
            : L.s("chord_follow_calibration_progress", state.chordChanges, state.minChordChanges)
    }
}

#Preview("Calibrating") {
    ChordCalibrationPanel(state: ChordCalibrationUiState(chord: "G", nextChord: "C"), onNext: {}, onDone: {}, onCancel: {})
        .padding()
}

#Preview("Ready") {
    ChordCalibrationPanel(state: ChordCalibrationUiState(chord: "Em", nextChord: nil, chordChanges: 7, canFinish: true), onNext: {}, onDone: {}, onCancel: {})
        .padding()
}

#Preview("Fitting") {
    ChordCalibrationPanel(state: ChordCalibrationUiState(chord: "G", chordChanges: 7, canFinish: true, fitting: true), onNext: {}, onDone: {}, onCancel: {})
        .padding()
}
