import AVFAudio
import SharedStubs
import SwiftUI

/// The tuner (`TunerScreen.kt`): the note heard and how far off it is, a trail of recent readings, the
/// tuning's strings, and auto or manual string choice
struct TunerScreen: View {
    let viewModel: any TunerViewModeling
    @Environment(Router.self) private var router
    @Environment(\.openURL) private var openURL
    @State private var permission = AVAudioApplication.shared.recordPermission
    @State private var showingSettings = false
    /// Whether the screen is showing (between `onAppear` and `onDisappear`)
    @State private var visible = false
    @Environment(\.scenePhase) private var scenePhase

    private var state: TunerUiState { viewModel.state }

    var body: some View {
        ScrollView {
            VStack(spacing: 20) {
                NavigationLink(value: Route.tuningPicker(instrument: state.tuning.instrument)) {
                    HStack {
                        Text(L.s("tuner_current_tuning", state.tuning.instrument.label, state.tuning.label))
                        Text(state.tuning.notes(useFlats: state.useFlats)).foregroundStyle(Color.secondary)
                        Image(systemName: "chevron.right").font(.caption)
                    }
                    .font(.subheadline)
                }
                .accessibilityHint(L.s("tuner_action_choose_tuning"))

                NoteReadout(state: state)

                CentsGauge(cents: state.reading?.cents, inTune: state.reading?.inTune ?? false)
                    .frame(height: 140)
                    .padding(.horizontal)

                PitchTrail(trail: state.trail)
                    .frame(height: 70)
                    .padding(.horizontal)

                StringChips(state: state) { viewModel.selectString(index: $0) }

                Picker(L.s("tuner_title"), selection: Binding(get: { state.mode }, set: { viewModel.setMode(newMode: $0) })) {
                    ForEach(TunerMode.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                if state.mode == .manual {
                    Button { viewModel.playReferenceTone(stringIndex: state.selectedString) } label: {
                        Label(L.s("tuner_action_play_tone"), systemImage: "speaker.wave.2")
                    }
                    .buttonStyle(.bordered)
                }

                if permission != .granted { permissionCard }
            }
            .padding(.vertical)
        }
        .navigationTitle(L.s("tuner_title"))
        .toolbar {
            ToolbarItem(placement: .topBarLeading) { SettingsButton() }
            ToolbarItem(placement: .topBarTrailing) {
                Button { showingSettings = true } label: { Label(L.s("tuner_action_settings"), systemImage: "slider.horizontal.3") }
            }
        }
        .sheet(isPresented: $showingSettings) {
            TunerSettingsSheet(state: state, viewModel: viewModel) {
                showingSettings = false
                router.push(.account)
            }
        }
        // only on becoming in tune, not on drifting out of it
        .sensoryFeedback(.success, trigger: state.reading?.inTune == true) { wasInTune, inTune in
            !wasInTune && inTune && state.hapticsEnabled
        }
        // Listens while the screen is showing and the app is in the foreground, as Android's LifecycleResumeEffect
        // does. Tuning is hands-free, so the screen stays on (`KeepScreenOn()` in TunerScreen.kt).
        .keepsScreenOn()
        .onAppear {
            visible = true
            listenIfAllowed()
            if LaunchArguments.current.sheet == .tunerSettings { showingSettings = true }
        }
        .onDisappear {
            visible = false
            viewModel.stopListening()
        }
        .onChange(of: scenePhase) { _, phase in
            switch phase {
            case .background: viewModel.stopListening()
            // the permission may have been granted in Settings meanwhile
            case .active: if visible { listenIfAllowed() }
            default: break
            }
        }
    }

    /// Start listening if the microphone is allowed, checking again in case it was allowed or taken away in Settings
    private func listenIfAllowed() {
        permission = AVAudioApplication.shared.recordPermission
        if permission == .granted { viewModel.startListening() } else { viewModel.stopListening() }
    }

    @ViewBuilder private var permissionCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(L.s("tuner_permission_title")).font(.headline)
            Text(permission == .denied ? L.s("tuner_permission_denied_body") : L.s("tuner_permission_body")).font(.subheadline)
            if permission == .denied {
                Button(L.s("tuner_permission_open_settings")) {
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                }
                .buttonStyle(.tintProminent)
            } else {
                Button(L.s("tuner_permission_action")) {
                    AVAudioApplication.requestRecordPermission { granted in
                        DispatchQueue.main.async {
                            viewModel.onPermissionResult(granted: granted)
                            if visible { listenIfAllowed() } else { permission = AVAudioApplication.shared.recordPermission }
                        }
                    }
                }
                .buttonStyle(.tintProminent)
            }
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.quaternary, in: RoundedRectangle(cornerRadius: 12))
        .padding(.horizontal)
    }
}

/// The note heard, its frequency, and which way to tune
private struct NoteReadout: View {
    let state: TunerUiState

    var body: some View {
        VStack(spacing: 4) {
            if let reading = state.reading {
                HStack(alignment: .firstTextBaseline, spacing: 2) {
                    Text(state.notation.display(Note.name(midi: reading.targetMidi, useFlats: state.useFlats)))
                        .font(.system(size: 72, weight: .bold, design: .rounded))
                    Text("\(Note.octave(midi: reading.targetMidi))")
                        .font(.title2)
                        .foregroundStyle(.secondary)
                }
                Text(L.s("tuner_hz", reading.hz.formatted(.number.precision(.fractionLength(1)))))
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(.secondary)
                Text(status(reading))
                    .font(.headline)
                    .foregroundStyle(reading.inTune ? .green : .orange)
            } else {
                Text("–").font(.system(size: 72, weight: .bold, design: .rounded)).foregroundStyle(.secondary)
                Text(L.s("tuner_status_listening")).font(.headline).foregroundStyle(.secondary)
            }
            if state.microphoneError {
                Text(L.s("tuner_microphone_error")).font(.footnote).foregroundStyle(.red)
            }
        }
        .accessibilityElement(children: .combine)
    }

    private func status(_ reading: TunerReading) -> String {
        if reading.inTune { return L.s("tuner_status_in_tune") }
        if reading.almostInTune { return L.s("tuner_status_almost") }
        return reading.cents < 0 ? L.s("tuner_status_tune_up") : L.s("tuner_status_tune_down")
    }
}

/// How many cents sharp or flat, as a needle on an arc from -50 to +50
private struct CentsGauge: View {
    let cents: Double?
    let inTune: Bool

    var body: some View {
        Canvas { context, size in
            let center = CGPoint(x: size.width / 2, y: size.height - 8)
            let radius = min(size.width / 2, size.height) - 12
            func point(_ c: Double, _ r: CGFloat) -> CGPoint {
                let angle = Angle.degrees(-90 + c / 50 * 60).radians
                return CGPoint(x: center.x + r * CGFloat(cos(angle)), y: center.y + r * CGFloat(sin(angle)))
            }
            var arc = Path()
            arc.addArc(center: center, radius: radius, startAngle: .degrees(-150), endAngle: .degrees(-30), clockwise: false)
            context.stroke(arc, with: .color(.secondary.opacity(0.4)), lineWidth: 6)
            var green = Path()
            green.addArc(center: center, radius: radius, startAngle: .degrees(-93.6), endAngle: .degrees(-86.4), clockwise: false)
            context.stroke(green, with: .color(.green), lineWidth: 8)
            for c in stride(from: -50.0, through: 50.0, by: 10.0) {
                var tick = Path()
                tick.move(to: point(c, radius - 10))
                tick.addLine(to: point(c, radius + 2))
                context.stroke(tick, with: .color(.secondary), lineWidth: c == 0 ? 2 : 1)
            }
            if let cents {
                var needle = Path()
                needle.move(to: center)
                needle.addLine(to: point(min(max(cents, -50), 50), radius - 4))
                context.stroke(needle, with: .color(inTune ? .green : .accentColor), style: StrokeStyle(lineWidth: 3, lineCap: .round))
                context.fill(Path(ellipseIn: CGRect(x: center.x - 6, y: center.y - 6, width: 12, height: 12)), with: .color(inTune ? .green : .accentColor))
            }
        }
        .accessibilityElement()
        .accessibilityLabel(cents.map { "\(Int($0.rounded())) cents" } ?? L.s("tuner_status_listening"))
        .animation(.easeOut(duration: 0.1), value: cents)
    }
}

/// Recent readings, oldest on the left, with the in-tune band in the middle
private struct PitchTrail: View {
    let trail: [Double?]

    var body: some View {
        Canvas { context, size in
            let midY = size.height / 2
            context.fill(Path(CGRect(x: 0, y: midY - size.height * 0.05, width: size.width, height: size.height * 0.1)), with: .color(.green.opacity(0.2)))
            guard trail.count > 1 else { return }
            let step = size.width / CGFloat(trail.count - 1)
            var path = Path()
            var drawing = false
            for (i, value) in trail.enumerated() {
                guard let value else { drawing = false; continue }
                let point = CGPoint(x: CGFloat(i) * step, y: midY - CGFloat(min(max(value, -50), 50)) / 50 * midY)
                if drawing { path.addLine(to: point) } else { path.move(to: point) }
                drawing = true
            }
            context.stroke(path, with: .color(.accentColor), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
        }
        .accessibilityHidden(true)
    }
}

/// The tuning's strings: tap one to tune it in manual mode; tuned strings get a check (`StringChips.kt`)
private struct StringChips: View {
    let state: TunerUiState
    let onSelect: (Int) -> Void

    var body: some View {
        HStack(spacing: 8) {
            ForEach(Array(state.tuning.strings.enumerated()), id: \.offset) { index, midi in
                let name = state.notation.display(Note.name(midi: midi, useFlats: state.useFlats))
                let tuned = state.tunedStrings.contains(index)
                let current = state.reading?.stringIndex == index || (state.mode == .manual && state.selectedString == index)
                Button { onSelect(index) } label: {
                    VStack(spacing: 2) {
                        Text(name).font(.headline)
                        Image(systemName: tuned ? "checkmark.circle.fill" : "circle")
                            .font(.caption)
                            .foregroundStyle(tuned ? .green : .secondary)
                    }
                    .frame(minWidth: 40, minHeight: 52)
                    .background(current ? AnyShapeStyle(.tint.opacity(0.2)) : AnyShapeStyle(.quaternary), in: RoundedRectangle(cornerRadius: 10))
                }
                .buttonStyle(.plain)
                .contentShape(.hoverEffect, RoundedRectangle(cornerRadius: 10))
                .hoverEffect()
                .accessibilityLabel(tuned ? L.s("tuner_a11y_string_tuned", index + 1, name) : L.s("tuner_a11y_string", index + 1, name))
                .accessibilityAddTraits(current ? .isSelected : [])
            }
        }
        .padding(.horizontal)
    }
}

/// The reference pitch and haptics (`TunerSettingsSheet.kt`). The reference pitch is a Pro setting: without
/// Pro it's locked at 440 Hz, with a button to get Pro, and an edition without Pro leaves it out.
private struct TunerSettingsSheet: View {
    let state: TunerUiState
    let viewModel: any TunerViewModeling
    let onGetPro: () -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                // an edition without Pro leaves the reference pitch out
                if state.showA4 { a4Section }
                Section {
                    Toggle(L.s("tuner_settings_haptics"), isOn: Binding(get: { state.hapticsEnabled }, set: { viewModel.setHapticsEnabled(enabled: $0) }))
                }
            }
            .navigationTitle(L.s("tuner_action_settings"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
            }
        }
        .presentationDetents([.medium])
    }

    /// The reference pitch (Pro)
    private var a4Section: some View {
        Section {
            Stepper(value: Binding(get: { state.a4Hz }, set: { viewModel.setA4(hz: $0) }), in: 430...450, step: 1) {
                LabeledContent {
                    Text(L.s("tuner_hz", state.a4Hz.formatted(.number.precision(.fractionLength(0)))))
                } label: {
                    HStack {
                        Text(L.s("tuner_settings_a4"))
                        if !state.isPlus { ProLock() }
                    }
                }
            }
            .disabled(!state.isPlus)
            if state.isPlus {
                Button(L.s("tuner_settings_a4_reset")) { viewModel.setA4(hz: Note.defaultA4Hz) }
                    .disabled(state.a4Hz == Note.defaultA4Hz)
            } else {
                Button(L.s("plus_action_get")) {
                    ProReports.promptShown("message_reference_pitch_pro_needed", inTuner: true)
                    onGetPro()
                }
            }
        }
    }
}

/// Choosing the tuner's instrument and tuning, and making custom tunings (`TuningPickerScreen.kt`,
/// `CustomTuningEditor.kt`)
struct TuningPickerScreen: View {
    let viewModel: any TuningPickerViewModeling
    @Environment(Router.self) private var router
    @State private var editing: Tuning?
    /// What was just tapped that needs Pro (the key of a string), or nil
    @State private var proNeeded: String?

    private var state: TuningPickerUiState { viewModel.state }
    private var instrument: TunerInstrument { state.instrument ?? state.selected.instrument }

    /// The instrument groups and the instruments listed in each (`TuningPickerUiState.shows`), leaving out
    /// groups left empty
    private var instrumentGroups: [(key: String, instruments: [TunerInstrument])] {
        let state = state
        return TunerInstrument.groups
            .map { group -> (key: String, instruments: [TunerInstrument]) in (key: group.key, instruments: group.instruments.filter { state.shows($0) }) }
            .filter { !$0.instruments.isEmpty }
    }

    var body: some View {
        List {
            Section {
                Picker(L.s("ios_tuner_instrument"), selection: Binding(get: { instrument }, set: { viewModel.showInstrument(instrument: $0) })) {
                    // an edition without Pro leaves out the Pro instruments
                    ForEach(instrumentGroups, id: \.key) { group in
                        Section(L.s(group.key)) {
                            ForEach(group.instruments, id: \.self) { instrument in
                                // an instrument that needs Pro gets a lock, as on Android; its tunings are locked
                                if instrument.isPlus && !state.isPlus {
                                    Label(instrument.label, systemImage: "lock.fill")
                                        .accessibilityLabel(instrument.label + ", " + L.s("tuner_plus_locked"))
                                        .tag(instrument)
                                } else {
                                    Text(instrument.label).tag(instrument)
                                }
                            }
                        }
                    }
                }
                .pickerStyle(.menu)
            }

            Section {
                ForEach(state.presetsFor(instrument)) { tuning in
                    tuningRow(tuning)
                }
            }

            // custom tunings are Pro, so an edition without Pro leaves them out
            if state.showCustomTunings {
                customTuningsSection
            }
        }
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown) { viewModel.onUserMessageAction(action: $0) }
        .navigationTitle(L.s("tuner_action_choose_tuning"))
        .navigationBarTitleDisplayMode(.inline)
        .proNeededAlert($proNeeded, inTuner: true) { router.push(.account) }
        .sheet(item: $editing) { tuning in
            CustomTuningEditor(tuning: tuning, useFlats: state.useFlats) { viewModel.saveCustomTuning(tuning: $0) }
        }
    }

    private var customTuningsSection: some View {
        Section(L.s("tuner_custom_tunings")) {
            ForEach(state.customTuningsFor(instrument)) { tuning in
                // custom tunings need Pro to use or edit; deleting one doesn't
                tuningRow(tuning)
                    .swipeActions {
                        Button(L.s("generic_action_delete"), role: .destructive) { viewModel.deleteCustomTuning(tuning: tuning) }
                        if state.isPlus {
                            Button(L.s("tuner_action_edit_custom")) { editing = tuning }
                        }
                    }
            }
            Button {
                if state.isPlus {
                    editing = newCustomTuning()
                } else {
                    proNeeded = "message_custom_tuning_pro_needed"
                }
            } label: {
                Label(L.s("tuner_action_create_custom"), systemImage: "plus")
            }
            if !state.isPlus {
                Button(L.s("plus_action_get")) { router.push(.account) }
            }
        }
    }

    /// A custom tuning to edit, starting from the instrument's standard tuning (its first preset)
    private func newCustomTuning() -> Tuning {
        Tuning(
            id: UUID().uuidString,
            instrument: instrument,
            strings: state.presetsFor(instrument).first?.strings ?? TuningPresets.guitarStandard.strings,
            isPlus: true,
            customName: L.s("tuner_custom_default_name")
        )
    }

    private func tuningRow(_ tuning: Tuning) -> some View {
        let locked = !tuning.isAvailable(isPlus: state.isPlus)
        return Button {
            if locked {
                proNeeded = "message_tuning_pro_needed"
            } else {
                viewModel.selectTuning(tuning: tuning)
                router.pop()
            }
        } label: {
            HStack {
                VStack(alignment: .leading) {
                    Text(tuning.label).foregroundStyle(Color.primary)
                    Text(tuning.notes(useFlats: state.useFlats)).font(.caption.monospaced()).foregroundStyle(Color.secondary)
                }
                Spacer()
                if locked { ProLock() }
                if tuning.id == state.selected.id { Image(systemName: "checkmark").foregroundStyle(.tint) }
            }
        }
        .accessibilityAddTraits(tuning.id == state.selected.id ? .isSelected : [])
    }
}

/// A custom tuning's name and the note of each string
private struct CustomTuningEditor: View {
    let onSave: (Tuning) -> Void
    let useFlats: Bool
    @Environment(\.dismiss) private var dismiss
    @State private var tuning: Tuning
    @State private var name: String

    init(tuning: Tuning, useFlats: Bool, onSave: @escaping (Tuning) -> Void) {
        self.onSave = onSave
        self.useFlats = useFlats
        _tuning = State(initialValue: tuning)
        _name = State(initialValue: tuning.customName ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField(L.s("tuner_custom_name_label"), text: $name)
                Section {
                    ForEach(tuning.strings.indices, id: \.self) { index in
                        Stepper {
                            LabeledContent(L.s("ios_tuner_string_number", index + 1), value: Note.name(midi: tuning.strings[index], useFlats: useFlats) + "\(Note.octave(midi: tuning.strings[index]))")
                        } onIncrement: {
                            tuning.strings[index] += 1
                        } onDecrement: {
                            tuning.strings[index] -= 1
                        }
                    }
                }
            }
            .navigationTitle(L.s("tuner_custom_title_edit"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("tuner_action_save_tuning")) {
                        var saved = tuning
                        saved.customName = name.isEmpty ? L.s("tuner_custom_default_name") : name
                        onSave(saved)
                        dismiss()
                    }
                }
            }
        }
    }
}

#if DEBUG
#Preview("Tuner") {
    NavigationStack { TunerScreen(viewModel: SampleViewModelFactory.shared.tuner()) }.environment(Router())
}
#endif
