import SharedStubs
import SwiftUI

/// Opens the picker of TVs (`CastPickerButton` on Android), which `RootView` shows
struct CastButton: View {
    /// Whether the phone is casting, which fills the icon
    let isCasting: Bool
    @Environment(Router.self) private var router

    var body: some View {
        Button { router.castPickerOpen = true } label: {
            Label(L.s("cast_button"), systemImage: "tv.badge.wifi")
                .labelStyle(.iconOnly)
                .symbolVariant(isCasting ? .fill : .none)
        }
        .accessibilityIdentifier("castButton")
    }
}

/// The TVs to cast to, and the code of a TV browser; while casting, the way to stop (`CastPicker.kt`). Closes itself
/// once a session it started connects.
struct CastPickerSheet: View {
    let viewModel: any CastPickerViewModeling
    @Environment(\.dismiss) private var dismiss
    /// What the code field shows, seeded from the ViewModel again when its `codeRevision` goes up
    @State private var code = ""
    /// Whether a TV was picked from the list, so only that one's failure is shown under it
    @State private var pickedTv = false

    /// Where a TV without Google Cast opens the page that shows its code
    private static let tvPage = "tabslite.com/tv/cast"

    private var state: CastPickerUiState { viewModel.state }

    private var connectedTo: String? {
        if case .connected(let tvName) = state.session { tvName } else { nil }
    }

    private var connectingTo: String? {
        if case .connecting(let tvName) = state.session { tvName } else { nil }
    }

    /// Whether there's a session to stop
    private var canStop: Bool {
        switch state.session {
        case .connected, .reconnecting: true
        case .idle, .connecting, .failed: false
        }
    }

    var body: some View {
        NavigationStack {
            List {
                if canStop {
                    Button(L.s("cast_picker_stop"), role: .destructive) {
                        viewModel.stop()
                        dismiss()
                    }
                }
                // while casting there's nothing to pick
                if connectedTo == nil {
                    tvs
                    if state.connectsWithCode { codeSection }
                }
            }
            .navigationTitle(connectedTo.map { L.s("cast_picker_casting_to", $0) } ?? L.s("cast_picker_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("cast_picker_close")) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .onAppear { viewModel.opened() }
        .onDisappear { viewModel.closed() }
        .onChange(of: state.codeRevision) { code = state.code }
        .onChange(of: connectedTo) { old, new in
            // a session that connects while the picker is open is the one just picked
            if old == nil && new != nil { dismiss() }
        }
    }

    /// The TVs found, or that it's looking for them
    private var tvs: some View {
        Section {
            ForEach(state.devices) { device in
                Button {
                    pickedTv = true
                    viewModel.connect(deviceId: device.id)
                } label: {
                    HStack {
                        ActionRowLabel(device.name, systemImage: "tv").lineLimit(1)
                        Spacer()
                        if connectingTo == device.name { ProgressView() }
                    }
                }
                .disabled(connectingTo != nil)
            }
            if state.devices.isEmpty {
                HStack(spacing: 12) {
                    ProgressView()
                    Text(L.s("cast_picker_searching")).foregroundStyle(.secondary)
                }
            }
        } footer: {
            if pickedTv && state.session == .failed && state.codeError == nil {
                Text(L.s("message_cast_failed")).foregroundStyle(.red)
            }
        }
    }

    /// How to cast to a TV browser, its code field, and why the last code didn't connect
    private var codeSection: some View {
        Section {
            Text(L.s("cast_picker_code_instructions", Self.tvPage)).font(.subheadline).foregroundStyle(.secondary)
            HStack {
                TextField(L.s("cast_picker_code_label"), text: $code)
                    .font(.title3.monospaced())
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    .keyboardType(.asciiCapable)
                    .submitLabel(.go)
                    .onSubmit { if state.codeComplete { connectWithCode() } }
                    .disabled(connectingTo != nil)
                    .onChange(of: code) { viewModel.onCodeChanged(code: code) }
                    .accessibilityIdentifier("castCode")
                if connectingTo != nil && !state.code.isEmpty {
                    ProgressView()
                } else {
                    Button(L.s("cast_picker_connect")) { connectWithCode() }
                        .disabled(!state.codeComplete || connectingTo != nil)
                }
            }
        } header: {
            Text(L.s("cast_picker_code_heading"))
        } footer: {
            if let error = state.codeError { Text(Self.message(error)).foregroundStyle(.red) }
        }
    }

    private func connectWithCode() {
        pickedTv = false
        viewModel.connectWithCode()
    }

    private static func message(_ error: CastCodeError) -> String {
        switch error {
        case .notFound: L.s("cast_picker_code_not_found")
        case .timedOut: L.s("cast_picker_code_timed_out")
        case .failed: L.s("cast_picker_code_failed")
        }
    }
}

#Preview("TVs") {
    let store = FakeStore()
    CastPickerSheet(viewModel: FakeCastPickerViewModel(store: store))
}
