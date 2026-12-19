import SharedStubs
import SwiftUI

/// The panel at the bottom of the tab while calibrating chord following, in place of the autoscroll button
/// (`ChordCalibrationPanel.kt`): how to calibrate, how far along it is, and the Next chord button
struct ChordCalibrationPanel: View {
    let state: ChordCalibrationUiState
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
                Text(L.s("chord_follow_calibration_instructions"))
                    .font(.subheadline)
                    .fixedSize(horizontal: false, vertical: true)
                Text(progress)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                Button(action: onNext) {
                    Text(L.s("chord_follow_calibration_next"))
                        .font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent)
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
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
        .shadow(radius: 3, y: 1)
        .accessibilityElement(children: .contain)
    }

    private var progress: String {
        state.canFinish
            ? L.s("chord_follow_calibration_ready")
            : L.s("chord_follow_calibration_progress", state.chordChanges, state.minChordChanges)
    }
}

#Preview("Calibrating") {
    ChordCalibrationPanel(state: ChordCalibrationUiState(chordChanges: 2), onNext: {}, onDone: {}, onCancel: {})
        .padding()
}

#Preview("Ready") {
    ChordCalibrationPanel(state: ChordCalibrationUiState(chordChanges: 7, canFinish: true), onNext: {}, onDone: {}, onCancel: {})
        .padding()
}

#Preview("Fitting") {
    ChordCalibrationPanel(state: ChordCalibrationUiState(chordChanges: 7, canFinish: true, fitting: true), onNext: {}, onDone: {}, onCancel: {})
        .padding()
}
