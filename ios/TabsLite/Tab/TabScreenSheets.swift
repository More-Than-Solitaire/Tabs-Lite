import SharedStubs
import SwiftUI
import UniformTypeIdentifiers

/// The sheets the tab screen can have open over the tab, all closed at first except the join sheet
struct TabScreenSheets {
    /// The join sheet, open at first when the tab was opened from an invite link
    var join = true
    var share = false
    var simplify = false
    var textAndLayout = false
    var playlists = false
    /// Whether the playlists sheet is still on screen, also while it closes: the screen under it can't be replaced until then
    var playlistsAreUp = false
    var tags = false
    var note = false
    /// The choice between a new version and a fix
    var editChoice = false
    var feedback = false
    /// What was just picked that needs Pro (the key of a string), or nil
    var proNeeded: String?
    /// Picks it, once the user signs in to an account with Pro
    var onUnlocked: () -> Void = {}
    var keyCalculator = false
    /// The file the tab is being exported to, to open the share sheet with once it's written
    var exporting: URL?
}

/// Shows the tab screen's open sheets over the tab
struct TabScreenSheetsModifier: ViewModifier {
    let viewModel: any TabViewModeling
    /// Joining a private tab opened from an invite link, or nil if it wasn't opened from one
    let join: (any JoinViewModeling)?
    /// Makes the share sheet's ViewModel for a private tab, by its ID
    let makeSharing: ((String) -> any TabSharingViewModeling)?
    let landscape: Bool
    /// Whether a tapped chord is in a panel beside the tab rather than in a sheet
    let docksChords: Bool
    /// The most columns there's room for beside the pinned chords
    let mostColumns: Int
    @Binding var sheets: TabScreenSheets
    @Environment(Router.self) private var router
    /// Whether the note sheet is still on screen: the popup asking to sign in can't open over it as it closes
    @State private var noteSheetIsUp = false

    private var state: TabUiState { viewModel.state }

    func body(content: Content) -> some View {
        content
        // turning the iPhone moves it to the panel, which doesn't close it
        .sheet(isPresented: Binding(get: { state.chordDetails != nil && !docksChords }, set: { if !$0 && !docksChords { viewModel.onChordDetailsDismiss() } })) {
            if let details = state.chordDetails {
                ChordSheet(details: details, chords: state.chords, landscape: landscape, viewModel: viewModel) {
                    viewModel.onChordDetailsDismiss()
                    router.push(.account)
                }
            }
        }
        .sheet(isPresented: $sheets.simplify) {
            SimplifyChordsSheet(simplify: state.chords.simplify, viewModel: viewModel) {
                sheets.simplify = false
                router.push(.account)
            }
        }
        .sheet(isPresented: $sheets.textAndLayout) {
            TextAndLayoutSheet(viewModel: viewModel, mostColumns: mostColumns)
        }
        .sheet(isPresented: $sheets.keyCalculator) {
            if let calculator = state.keyCalculator {
                KeyCalculatorSheet(
                    calculator: calculator,
                    notation: state.chords.chordNotation,
                    onTransposeUp: { viewModel.onTransposeUpClick() },
                    onTransposeDown: { viewModel.onTransposeDownClick() }
                )
            }
        }
        .proNeededAlert($sheets.proNeeded, onGetPro: { router.push(.account) }, onUnlocked: { sheets.onUnlocked() })
        .signInPrompt(Binding(get: { noteSheetIsUp ? nil : state.signInPrompt }, set: { if $0 == nil { viewModel.onSignInPromptClosed() } }), alternative: noteAlternative)
        .sheet(isPresented: $sheets.playlists, onDismiss: { sheets.playlistsAreUp = false }) {
            PlaylistChecklistSheet(
                checklist: state.playlistChecklist,
                onCreate: { viewModel.onCreatePlaylist(title: $0, description: $1) },
                onDone: { viewModel.onPlaylistsChanged(add: $0, remove: $1) }
            )
            .onAppear { sheets.playlistsAreUp = true }
        }
        .sheet(isPresented: $sheets.tags) {
            TagsSheet(checklist: state.tagChecklist) { viewModel.onTagsChanged(change: $0) }
        }
        .sheet(isPresented: $sheets.note, onDismiss: { noteSheetIsUp = false }) {
            NoteSheet(initial: state.myNote ?? "") { viewModel.onSaveNote(text: $0) }
                .onAppear { noteSheetIsUp = true }
        }
        .sheet(isPresented: $sheets.editChoice) {
            if let tab = state.tab {
                NewVersionOrFixSheet(
                    limit: state.fixLimit ?? .anyMistake,
                    onNewVersion: {
                        sheets.editChoice = false
                        router.push(.createTabContent(songId: tab.songId, tabId: tab.tabId, editTabId: nil, importUri: nil))
                    },
                    // a tab that isn't on the server any more can't be fixed
                    onFix: tab.status == SharedStubs.Tab.statusGone ? nil : {
                        sheets.editChoice = false
                        router.push(.createTabContent(songId: tab.songId, tabId: nil, editTabId: tab.tabId, importUri: nil))
                    }
                )
            }
        }
        .sheet(isPresented: $sheets.feedback) {
            FeedbackSheet(title: L.s(state.castRemote != nil ? "feedback_title_cast" : "feedback_title_tab")) { viewModel.sendFeedback(message: $0, email: $1) }
        }
        .sheet(isPresented: $sheets.share) {
            if let tab = state.tab, let makeSharing {
                WithViewModel(make: { makeSharing(tab.tabId) }) { sharing in
                    TabShareSheet(
                        viewModel: sharing,
                        onGetPro: {
                            sheets.share = false
                            router.push(.account)
                        },
                        onLeft: {
                            sheets.share = false
                            viewModel.onReload()
                        }
                    )
                }
            }
        }
        .joinWithInvite(join, isPresented: $sheets.join) { viewModel.onReload() }
    }

    /// Keeping the note that was just saved on this device only, in place of signing in to sync it
    private var noteAlternative: SignInAlternative? {
        guard state.signInPrompt == "sign_in_prompt_note" else { return nil }
        return SignInAlternative(label: L.s("tab_note_save_on_device"), action: { viewModel.onSaveNotesOnDevice() })
    }
}

/// An empty file for `fileExporter` to create where the user chooses; the ViewModel writes the export there
struct ExportPlaceholderDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.pdf, .plainText] }
    static var writableContentTypes: [UTType] { [.pdf, .plainText] }
    init() {}
    init(configuration: ReadConfiguration) throws {}
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: Data()) }
}
