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
    /// Whether the user is choosing where to save the tab
    var export = false
    /// What the exporter is saving the tab as. Kept apart from `export`, which SwiftUI clears before it reports the file.
    var exportFormat = TabFileFormat.pdf
}

/// Shows the tab screen's open sheets, and the exporter, over the tab
struct TabScreenSheetsModifier: ViewModifier {
    let viewModel: any TabViewModeling
    /// Joining a private tab opened from an invite link, or nil if it wasn't opened from one
    let join: (any JoinViewModeling)?
    /// Makes the share sheet's ViewModel for a private tab, by its ID
    let makeSharing: ((String) -> any TabSharingViewModeling)?
    let landscape: Bool
    /// The most columns there's room for beside the pinned chords
    let mostColumns: Int
    @Binding var sheets: TabScreenSheets
    @Environment(Router.self) private var router
    /// Whether the note sheet is still on screen: the popup asking to sign in can't open over it as it closes
    @State private var noteSheetIsUp = false

    private var state: TabUiState { viewModel.state }

    func body(content: Content) -> some View {
        content
        .sheet(isPresented: Binding(get: { state.chordDetails != nil }, set: { if !$0 { viewModel.onChordDetailsDismiss() } })) {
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
        .proNeededAlert($sheets.proNeeded) { router.push(.account) }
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
        .fileExporter(
            isPresented: $sheets.export,
            document: ExportPlaceholderDocument(),
            contentType: sheets.exportFormat == .pdf ? .pdf : .plainText,
            defaultFilename: exportFilename
        ) { result in
            if case .success(let url) = result { viewModel.onExport(format: sheets.exportFormat, exportFile: url) }
        }
    }

    /// Keeping the note that was just saved on this device only, in place of signing in to sync it
    private var noteAlternative: SignInAlternative? {
        guard state.signInPrompt == "sign_in_prompt_note" else { return nil }
        return SignInAlternative(label: L.s("tab_note_save_on_device"), action: { viewModel.onSaveNotesOnDevice() })
    }

    /// The exported file's suggested name
    private var exportFilename: String {
        let name = state.tab.map { "\($0.songName) - \($0.artistName)" } ?? "tab"
        return name + "." + sheets.exportFormat.fileExtension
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
