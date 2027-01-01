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
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOverEnabled
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    /// The height between the bars, or nil before it's known
    @State private var height: CGFloat?
    /// The height of the frequency heard, which isn't there in silence
    @ScaledMetric(relativeTo: .subheadline) private var frequencyHeight: CGFloat = 24

    private var state: TunerUiState { viewModel.state }

    /// Whether the screen is as low as a phone's on its side, where what's heard goes beside the strings
    private var isShort: Bool { verticalSizeClass == .compact }
    /// Whether there's room for everything to be larger, on an iPad
    private var isLarge: Bool { horizontalSizeClass == .regular && verticalSizeClass == .regular }
    /// Whether it's upright on a phone as small as an iPhone SE, which only has room for the strings without the recent readings
    private var isSmall: Bool { !isShort && height.map { $0 < 560 } == true }

    var body: some View {
        ScrollView {
            // the strings and the modes have to be in view while tuning, so the rest gets smaller if they wouldn't be
            if isShort {
                HStack(alignment: .top, spacing: 0) {
                    SqueezingStack(spacing: 8, minSpacing: 4, height: height.map { $0 - 16 }) { whatIsHeard }
                        .frame(maxWidth: .infinity)
                    SqueezingStack(spacing: 16, minSpacing: 4, height: height.map { $0 - 16 }) {
                        favoriteTunings
                        tuningLink
                        strings
                        modes
                    }
                    .frame(maxWidth: .infinity)
                }
                .padding(.vertical, 8)
            } else {
                let padding: CGFloat = isSmall ? 8 : 16
                SqueezingStack(spacing: isLarge ? 32 : 20, minSpacing: 8, height: height.map { $0 - 2 * padding }) {
                    tuningLink
                    favoriteTunings
                    whatIsHeard
                    strings
                    modes
                }
                .frame(maxWidth: 600)
                .frame(maxWidth: .infinity)
                .padding(.vertical, padding)
            }
        }
        // scrolling would shrink the title, and so change the height to fit in
        .scrollBounceBehavior(.basedOnSize)
        .onGeometryChange(for: CGFloat.self) { $0.size.height.rounded(.down) } action: { height = $0 }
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
        // once for each string: a string wavers in and out of tune while it's tuned, which would vibrate again and again
        .sensoryFeedback(.success, trigger: state.tunedStrings.count) { before, now in
            now > before && state.hapticsEnabled
        }
        // Listens while the screen is showing and the app is in the foreground, as Android's LifecycleResumeEffect
        // does. Tuning is hands-free, so the screen stays on (`KeepScreenOn()` in TunerScreen.kt).
        .keepsScreenOn()
        .task(id: voiceOverEnabled) { if voiceOverEnabled { await announceReadings() } }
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

    /// The tuning in use, which opens the tuning picker
    private var tuningLink: some View {
        NavigationLink(value: Route.tuningPicker(instrument: state.tuning.instrument)) {
            VStack(spacing: 2) {
                HStack {
                    Text(state.tuning.labelWithInstrument)
                    Image(systemName: "chevron.right").font(.caption)
                }
                .font(.subheadline)
                // on its side, a phone has no room for them over a second row of strings, which say the same
                if !isShort || state.favorites.isEmpty || StringChips.rows(of: state.tuning.strings.count).count == 1 {
                    Text(state.tuning.notes(useFlats: state.useFlats, notation: state.notation))
                        .font(.footnote)
                        .foregroundStyle(Color.secondary)
                }
            }
            .multilineTextAlignment(.center)
            .padding(.horizontal)
        }
        .accessibilityHint(L.s("tuner_action_choose_tuning"))
    }

    /// The starred tunings to switch between, the one in use marked; nothing without any
    @ViewBuilder private var favoriteTunings: some View {
        if !state.favorites.isEmpty {
            ScrollView(.horizontal) {
                HStack(spacing: 8) {
                    ForEach(state.favorites) { tuning in
                        let selected = tuning.id == state.tuning.id
                        Button { viewModel.selectFavorite(tuning: tuning) } label: {
                            FilterRowLabel(text: tuning.labelWithInstrument, isActive: selected)
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }
                .padding(.horizontal)
            }
            .scrollIndicators(.hidden)
        }
    }

    /// The note heard, the gauge and the recent readings, or what's wrong with the microphone
    @ViewBuilder private var whatIsHeard: some View {
        if permission != .granted {
            permissionCard
        } else if state.microphoneError {
            MicrophoneCard(title: nil, message: L.s("tuner_microphone_error"), action: L.s("generic_action_try_again"), onAction: listenIfAllowed)
        } else {
            NoteReadout(state: state, noteSize: isShort || isSmall ? 48 : isLarge ? 96 : 72)
                .keepsFree(state.reading == nil ? frequencyHeight : 0)

            CentsGauge(cents: state.reading?.cents, inTune: state.reading?.inTune ?? false)
                .padding(.horizontal)
                .squeezes(isShort ? 80...120 : 100...(isLarge ? 260 : 160))

            // on its side, a phone only has room for the gauge
            if !isShort && !isSmall {
                PitchTrail(trail: state.trail)
                    .padding(.horizontal)
                    .squeezes(30...(isLarge ? 120 : 70))
            }
        }
    }

    /// The buttons of the tuning's strings
    private var strings: some View {
        StringChips(state: state, onSelect: { viewModel.selectString(index: $0) }, onPlayTone: { viewModel.playReferenceTone(stringIndex: $0) })
    }

    /// Auto, manual or chromatic, and the button that plays the current string's or note's reference tone
    private var modes: some View {
        HStack(spacing: 12) {
            Picker(L.s("tuner_title"), selection: Binding(get: { state.mode }, set: { viewModel.setMode(newMode: $0) })) {
                ForEach(TunerMode.allCases, id: \.self) { Text($0.label).tag($0) }
            }
            .pickerStyle(.segmented)
            Button { viewModel.playReferenceTone(stringIndex: nil) } label: {
                Label(L.s("tuner_action_play_tone"), systemImage: "speaker.wave.2").labelStyle(.iconOnly)
            }
            .buttonStyle(.bordered)
        }
        .padding(.horizontal)
    }

    /// Asks for the microphone, or opens Settings if it was refused
    @ViewBuilder private var permissionCard: some View {
        if permission == .denied {
            MicrophoneCard(title: L.s("tuner_permission_title"), message: L.s("tuner_permission_denied_body"), action: L.s("tuner_permission_open_settings")) {
                if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
            }
        } else {
            MicrophoneCard(title: L.s("tuner_permission_title"), message: L.s("tuner_permission_body"), action: L.s("tuner_permission_action")) {
                AVAudioApplication.requestRecordPermission { granted in
                    DispatchQueue.main.async {
                        viewModel.onPermissionResult(granted: granted)
                        if visible { listenIfAllowed() } else { permission = AVAudioApplication.shared.recordPermission }
                    }
                }
            }
        }
    }

    /// Tells VoiceOver what's heard, until it's cancelled
    private func announceReadings() async {
        var announcements = TunerAnnouncements()
        while !Task.isCancelled {
            if announcements.announces(state.reading), let reading = state.reading {
                UIAccessibility.post(notification: .announcement, argument: reading.spoken(useFlats: state.useFlats, notation: state.notation))
            }
            // long enough to hear one before the next, and to hear the string over it
            try? await Task.sleep(for: .seconds(2.5))
        }
    }
}

/// Shown instead of the gauge without the microphone: what's wrong, and the button that may fix it
private struct MicrophoneCard: View {
    /// The headline, or nil for none
    let title: String?
    /// What's wrong, or what the microphone is for
    let message: String
    /// The button's text
    let action: String
    /// Called when the button is tapped
    let onAction: () -> Void

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "mic.fill").font(.largeTitle).foregroundStyle(.tint).accessibilityHidden(true)
            if let title { Text(title).font(.headline) }
            Text(message).font(.subheadline)
            Button(action, action: onAction).buttonStyle(.tintProminent)
        }
        .multilineTextAlignment(.center)
        .padding(24)
        .frame(maxWidth: .infinity)
        .background(.quaternary, in: RoundedRectangle(cornerRadius: 12))
        .padding(.horizontal)
    }
}

/// Which readings VoiceOver is told of: the note and how far off it is change many times a second while a string is tuned, and would
/// never stop being read out
struct TunerAnnouncements {
    /// How many cents a note moves before that's worth saying
    private static let centsToAnnounce = 5.0
    /// The reading announced last, or nil if nothing has been heard since
    private var last: TunerReading?

    /// Whether to announce `reading`: another note, in tune or no longer, or clearly closer or further off than the last one announced
    mutating func announces(_ reading: TunerReading?) -> Bool {
        if let reading, let last, reading.targetMidi == last.targetMidi, reading.inTune == last.inTune,
           reading.inTune || abs(reading.cents - last.cents) < Self.centsToAnnounce { return false }
        last = reading
        return reading != nil
    }
}

extension TunerReading {
    /// What VoiceOver says: the note, and how many cents sharp or flat it is, e.g. "A2, 12 cents flat"
    func spoken(useFlats: Bool, notation: ChordNotation) -> String {
        let note = Note.nameWithOctave(midi: targetMidi, useFlats: useFlats, notation: notation)
        let cents = Int(self.cents.rounded())
        if inTune || cents == 0 { return L.s("tuner_a11y_in_tune", note) }
        return L.plural(cents > 0 ? "tuner_a11y_sharp" : "tuner_a11y_flat", of: note, abs(cents))
    }
}

/// The note heard, its frequency, and which way to tune
private struct NoteReadout: View {
    let state: TunerUiState
    /// The size of the note's name, in points
    let noteSize: CGFloat

    /// The frequency heard, e.g. "110.3 Hz"
    private func hz(_ reading: TunerReading) -> String { L.s("tuner_hz", reading.hz.formatted(.number.precision(.fractionLength(1)))) }

    /// What to do while nothing is heard
    private var silentStatus: String {
        let allTuned = state.tunedStrings.count == state.tuning.strings.count && state.mode != .chromatic
        return L.s(allTuned ? "tuner_all_strings_tuned" : "tuner_status_listening")
    }

    var body: some View {
        VStack(spacing: 4) {
            if let reading = state.reading {
                HStack(alignment: .firstTextBaseline, spacing: 2) {
                    Text(Note.name(midi: reading.targetMidi, useFlats: state.useFlats, notation: state.notation))
                        .font(.system(size: noteSize, weight: .bold, design: .rounded))
                    Text("\(Note.octave(midi: reading.targetMidi))")
                        .font(.title2)
                        .foregroundStyle(.secondary)
                }
                Text(hz(reading))
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(.secondary)
                // only the icon is colored: green and orange text is too faint on white
                HStack(spacing: 6) {
                    Image(systemName: reading.inTune ? "checkmark.circle.fill" : reading.cents < 0 ? "arrow.up.circle.fill" : "arrow.down.circle.fill")
                        .foregroundStyle(reading.inTune ? .green : .orange)
                    Text(status(reading))
                }
                .font(.headline)
            } else {
                Text("–").font(.system(size: noteSize, weight: .bold, design: .rounded)).foregroundStyle(.secondary)
                Text(silentStatus).font(.headline).foregroundStyle(.secondary)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(state.reading.map { $0.spoken(useFlats: state.useFlats, notation: state.notation) + ", " + hz($0) } ?? silentStatus)
    }

    private func status(_ reading: TunerReading) -> String {
        if reading.inTune { return L.s("tuner_status_in_tune") }
        if reading.almostInTune { return L.s("tuner_status_almost") }
        return reading.cents < 0 ? L.s("tuner_status_tune_up") : L.s("tuner_status_tune_down")
    }
}

/// How many cents sharp or flat, as a needle on an arc from -50 (♭) to +50 (♯) and the number under it
private struct CentsGauge: View {
    let cents: Double?
    let inTune: Bool

    /// E.g. "+4¢", or nil with nothing heard
    private var centsText: String? {
        guard let cents else { return nil }
        let rounded = Int(cents.rounded())
        return rounded < 0 ? "−\(-rounded)¢" : rounded > 0 ? "+\(rounded)¢" : "0¢"
    }

    var body: some View {
        VStack(spacing: 0) {
            needle
            Text(centsText ?? " ")
                .font(.headline.monospacedDigit())
        }
        // the note's label says it too, in words
        .accessibilityHidden(true)
    }

    /// The arc, its marks and the needle
    private var needle: some View {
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
            // under the ends of the arc
            context.draw(Text("♭").font(.title3).foregroundStyle(.secondary), at: point(-64, radius - 4))
            context.draw(Text("♯").font(.title3).foregroundStyle(.secondary), at: point(64, radius - 4))
            if let cents {
                var needle = Path()
                needle.move(to: center)
                needle.addLine(to: point(min(max(cents, -50), 50), radius - 4))
                context.stroke(needle, with: .color(inTune ? .green : .accentColor), style: StrokeStyle(lineWidth: 3, lineCap: .round))
                context.fill(Path(ellipseIn: CGRect(x: center.x - 6, y: center.y - 6, width: 12, height: 12)), with: .color(inTune ? .green : .accentColor))
            }
        }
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

/// The tuning's strings, in two rows past 7: tap one to tune it in manual mode, or hold it to hear its reference tone. Tuned
/// strings get a check (`StringChips.kt`).
private struct StringChips: View {
    let state: TunerUiState
    /// Called with the index of the string tapped
    let onSelect: (Int) -> Void
    /// Called with the index of the string held
    let onPlayTone: (Int) -> Void

    /// The indices of the strings in each row, for this many strings
    static func rows(of count: Int) -> [Range<Int>] {
        guard count > 7 else { return [0..<count] }
        let half = (count + 1) / 2
        return [0..<half, half..<count]
    }

    var body: some View {
        VStack(spacing: 8) {
            ForEach(Self.rows(of: state.tuning.strings.count), id: \.lowerBound) { row in
                HStack(spacing: 8) {
                    ForEach(row, id: \.self) { chip($0, midi: state.tuning.strings[$0]) }
                }
            }
        }
        .padding(.horizontal)
    }

    /// The button of the string at `index`, tuned to the note `midi`
    private func chip(_ index: Int, midi: Int) -> some View {
        let tuned = state.tunedStrings.contains(index)
        let current = state.reading?.stringIndex == index || (state.mode == .manual && state.selectedString == index)
        // with the octave, which is all that tells a 12-string guitar's pairs apart
        let spokenName = Note.nameWithOctave(midi: midi, useFlats: state.useFlats, notation: state.notation)
        return VStack(spacing: 2) {
            // names like Sol# are wider than a seventh of a small iPhone
            Text(Note.name(midi: midi, useFlats: state.useFlats, notation: state.notation))
                .font(.headline)
                .lineLimit(1)
                .minimumScaleFactor(0.5)
            Image(systemName: tuned ? "checkmark.circle.fill" : "circle")
                .font(.caption)
                .foregroundStyle(tuned ? .green : .secondary)
        }
        .frame(maxWidth: 64, minHeight: 52)
        .background(current ? AnyShapeStyle(.tint.opacity(0.2)) : AnyShapeStyle(.quaternary), in: RoundedRectangle(cornerRadius: 10))
        .contentShape(Rectangle())
        // not a Button, which would also select the string when the hold ends
        .onTapGesture { onSelect(index) }
        .onLongPressGesture { onPlayTone(index) }
        .contentShape(.hoverEffect, RoundedRectangle(cornerRadius: 10))
        .hoverEffect()
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(tuned ? L.s("tuner_a11y_string_tuned", index + 1, spokenName) : L.s("tuner_a11y_string", index + 1, spokenName))
        .accessibilityAddTraits(current ? [.isButton, .isSelected] : .isButton)
        .accessibilityAction { onSelect(index) }
        .accessibilityAction(named: L.s("tuner_action_play_tone")) { onPlayTone(index) }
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
            Stepper(value: Binding(get: { state.a4Hz }, set: { viewModel.setA4(hz: $0) }), in: Note.a4Range, step: 1) {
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
    /// The custom tuning open in the editor, with an empty ID if it's new, or nil
    @State private var editing: Tuning?
    /// Whether the editor was closed by saving
    @State private var savedTuning = false
    /// What was just tapped that needs Pro (the key of a string), or nil
    @State private var proNeeded: String?
    /// Does what was just tapped, once the user signs in to an account with Pro
    @State private var onUnlocked: () -> Void = {}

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
        .proNeededAlert($proNeeded, inTuner: true, onGetPro: { router.push(.account) }, onUnlocked: { onUnlocked() })
        // saving a tuning also chooses it, so go back to the tuner as after choosing one, once the sheet has closed
        .sheet(item: $editing, onDismiss: {
            if savedTuning { router.pop() }
            savedTuning = false
        }) { tuning in
            CustomTuningEditor(tuning: tuning, useFlats: state.useFlats, notation: state.notation) {
                viewModel.saveCustomTuning(tuning: $0)
                savedTuning = true
            }
        }
    }

    /// Says that what was tapped needs Pro (`message`, the key of a string), and does `action` if the user signs in to an account that has it
    private func askForPro(_ message: String, then action: @escaping () -> Void) {
        onUnlocked = action
        proNeeded = message
    }

    /// Chooses `tuning` and goes back to the tuner
    private func choose(_ tuning: Tuning) {
        viewModel.selectTuning(tuning: tuning)
        router.pop()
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
                    askForPro("message_custom_tuning_pro_needed") { editing = newCustomTuning() }
                }
            } label: {
                Label(L.s("tuner_action_create_custom"), systemImage: "plus")
            }
            if !state.isPlus {
                Button(L.s("plus_action_get")) { router.push(.account) }
            }
        }
    }

    /// A new custom tuning to edit, starting from the instrument's standard tuning (its first preset)
    private func newCustomTuning() -> Tuning {
        Tuning(
            // the ViewModel takes an empty ID for a new tuning, and gives it one
            id: "",
            instrument: instrument,
            strings: state.presetsFor(instrument).first?.strings ?? TuningPresets.guitarStandard.strings,
            isPlus: true,
            customName: L.s("tuner_custom_default_name")
        )
    }

    private func tuningRow(_ tuning: Tuning) -> some View {
        let locked = !tuning.isAvailable(isPlus: state.isPlus)
        let selected = tuning.id == state.selected.id
        return HStack {
            Button {
                if locked {
                    askForPro("message_tuning_pro_needed") { choose(tuning) }
                } else {
                    choose(tuning)
                }
            } label: {
                HStack {
                    VStack(alignment: .leading) {
                        Text(tuning.label).foregroundStyle(Color.primary)
                        Text(tuning.notes(useFlats: state.useFlats, notation: state.notation)).font(.caption.monospaced()).foregroundStyle(Color.secondary)
                    }
                    Spacer()
                    if locked { ProLock() }
                    if selected { Image(systemName: "checkmark").foregroundStyle(.tint) }
                }
                .contentShape(Rectangle())
            }
            .accessibilityAddTraits(selected ? .isSelected : [])
            if state.canFavorite(tuning) { favoriteStar(tuning) }
        }
        // each button only takes its own taps; otherwise a tap anywhere in a list's row does what all its buttons do
        .buttonStyle(.borderless)
    }

    /// The star that has the tuner offer `tuning`
    private func favoriteStar(_ tuning: Tuning) -> some View {
        let favorite = state.favoriteIds.contains(tuning.id)
        return Button { viewModel.toggleFavorite(tuning: tuning) } label: {
            Image(systemName: favorite ? "star.fill" : "star")
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel(L.s("tuner_action_favorite"))
        .accessibilityAddTraits(favorite ? [.isToggle, .isSelected] : .isToggle)
    }
}

/// A custom tuning's name and the note of each string; a new tuning has an empty ID
private struct CustomTuningEditor: View {
    let onSave: (Tuning) -> Void
    let useFlats: Bool
    let notation: ChordNotation
    @Environment(\.dismiss) private var dismiss
    @State private var tuning: Tuning
    @State private var name: String

    init(tuning: Tuning, useFlats: Bool, notation: ChordNotation, onSave: @escaping (Tuning) -> Void) {
        self.onSave = onSave
        self.useFlats = useFlats
        self.notation = notation
        _tuning = State(initialValue: tuning)
        _name = State(initialValue: tuning.customName ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField(L.s("tuner_custom_name_label"), text: Binding(get: { name }, set: { name = String($0.prefix(Tuning.maxCustomNameLength)) }))
                Section {
                    ForEach(tuning.strings.indices, id: \.self) { index in
                        Stepper(value: $tuning.strings[index], in: Tuning.customStringNotes) {
                            LabeledContent(
                                L.s("ios_tuner_string_number", index + 1),
                                value: Note.nameWithOctave(midi: tuning.strings[index], useFlats: useFlats, notation: notation)
                            )
                        }
                    }
                }
            }
            .navigationTitle(L.s(tuning.id.isEmpty ? "tuner_custom_title_new" : "tuner_custom_title_edit"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("tuner_action_save_tuning")) {
                        var saved = tuning
                        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        saved.customName = trimmed.isEmpty ? L.s("tuner_custom_default_name") : trimmed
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
