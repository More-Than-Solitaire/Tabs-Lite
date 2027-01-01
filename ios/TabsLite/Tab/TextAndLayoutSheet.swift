import SharedStubs
import SwiftUI

/// How songs' text is shown (`TextAndLayoutSheet.kt`): how big, in how many columns, fitted on the page, with how much
/// space, and in which font. All but the size is for every song.
struct TextAndLayoutSheet: View {
    let viewModel: any TabViewModeling
    /// The most columns there's room for
    let mostColumns: Int
    @Environment(\.dismiss) private var dismiss

    private var state: TabUiState { viewModel.state }

    /// The size the tab's text is shown at, which pinching the tab changes too
    private var textSize: String { Int(state.fontSizeSp.rounded()).formatted() }

    /// The columns to pick from: those there's room for, and the one picked on a wider screen, which stays picked
    private var columnOptions: [SongColumns] {
        SongColumns.allCases.filter { $0.fits(mostColumns: mostColumns) || $0 == state.songColumns }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Stepper {
                        LabeledContent(L.s("tab_remote_text_size"), value: textSize)
                    } onIncrement: {
                        viewModel.stepTextSize(bigger: true)
                    } onDecrement: {
                        viewModel.stepTextSize(bigger: false)
                    }
                    .accessibilityValue(textSize)
                }
                Section {
                    LabeledContent(L.s("tab_columns")) {
                        Picker(L.s("tab_columns"), selection: Binding(get: { state.songColumns }, set: { viewModel.onSongColumnsChange(columns: $0) })) {
                            ForEach(columnOptions, id: \.self) { Text($0.label).tag($0) }
                        }
                        .labelsHidden()
                        .pickerStyle(.segmented)
                        .fixedSize()
                    }
                } footer: {
                    if !SongColumns.allCases.allSatisfy({ $0.fits(mostColumns: mostColumns) }) { Text(L.s("tab_columns_description")) }
                }
                Section {
                    Toggle(L.s("tab_fit_text"), isOn: Binding(get: { state.fitSongOnPage }, set: { viewModel.onFitSongOnPageChange(fit: $0) }))
                } footer: {
                    Text(L.s(state.songTooLongToFit ? "tab_too_long_to_fit" : "tab_fit_text_description"))
                }
                Section {
                    LabeledContent(L.s("tab_spacing")) {
                        Picker(L.s("tab_spacing"), selection: Binding(get: { state.compactSpacing }, set: { viewModel.onCompactSpacingChange(compact: $0) })) {
                            Text(L.s("tab_spacing_normal")).tag(false)
                            Text(L.s("tab_spacing_compact")).tag(true)
                        }
                        .labelsHidden()
                        .pickerStyle(.segmented)
                        .fixedSize()
                    }
                    Toggle(L.s("tab_use_monospace"), isOn: Binding(
                        get: { state.fontStyle == .mono },
                        set: { viewModel.onFontStyleChange(style: $0 ? .mono : .modern) }
                    ))
                }
            }
            .navigationTitle(L.s("tab_text_and_layout"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

extension SongColumns {
    /// The number of columns, or Auto
    fileprivate var label: String { self == .auto ? L.s("tab_columns_auto") : String(most) }

    /// Whether there's room for this many where there's room for `mostColumns`; auto picks from those that fit
    func fits(mostColumns: Int) -> Bool { self == .auto || most <= mostColumns }
}

#if DEBUG
#Preview {
    TextAndLayoutSheet(viewModel: SampleViewModelFactory.shared.tab(tabId: "sample-amazing-grace"), mostColumns: 2)
}
#endif
