import SharedStubs
import SwiftUI
import UniformTypeIdentifiers

/// How far an import or export is, with buttons to hide it and to stop
private struct TransferProgress: View {
    let done: Int
    let total: Int
    /// `done` of `total` in words
    let text: String
    let isStopping: Bool
    let onStop: () -> Void
    let onHide: () -> Void

    var body: some View {
        Section {
            ProgressView(value: Double(done), total: Double(max(total, 1)))
            Text(isStopping ? L.s("message_stopping") : text)
        } footer: {
            Text(L.s("message_import_folder_background"))
        }
        Section {
            Button(L.s("action_hide_progress"), action: onHide)
            Button(L.s("action_stop_progress"), role: .destructive, action: onStop).disabled(isStopping)
        }
    }
}

/// The names of what couldn't be imported or exported, under `title`; nothing if there are none
private struct FailedNames: View {
    let title: String
    let names: [String]

    var body: some View {
        if !names.isEmpty {
            Section(title) {
                ForEach(Array(names.enumerated()), id: \.offset) { Text($0.element).font(.footnote) }
            }
        }
    }
}

/// Importing a folder of tab files (`ImportFolderDialog.kt`): what was found, to confirm, then the progress and the result
private struct FolderImportSheet: View {
    let state: FolderImportState
    let viewModel: any HomeViewModeling
    let onHide: () -> Void
    let onOpenPlaylist: (_ playlistId: Int) -> Void

    var body: some View {
        NavigationStack {
            Form { content }
                .navigationTitle(L.s("title_import_folder"))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    if state.stage != .running && state.stage != .scanning {
                        ToolbarItem(placement: .cancellationAction) {
                            Button(L.s(canImport ? "generic_action_cancel" : "generic_action_close")) { viewModel.onFolderImportClosed() }
                        }
                    }
                    if canImport {
                        ToolbarItem(placement: .confirmationAction) {
                            Button(L.s("action_import_folder_start")) { viewModel.importFolder() }
                        }
                    }
                }
        }
        .presentationDetents([.medium, .large])
    }

    private var canImport: Bool { state.stage == .ready && state.fileCount > 0 }

    @ViewBuilder private var content: some View {
        switch state.stage {
        case .idle: EmptyView()
        case .scanning:
            HStack(spacing: 12) {
                ProgressView()
                Text(L.s("message_import_folder_scanning"))
            }
        case .unreadable: Text(L.s("message_import_folder_unreadable"))
        case .ready:
            if state.fileCount == 0 {
                Text(L.s("message_import_folder_empty", state.name))
            } else {
                Section {
                    Text(L.plural("import_folder_found", state.fileCount, state.name))
                    skipped
                } footer: {
                    Text(L.s("message_import_folder_private"))
                }
            }
        case .running:
            TransferProgress(
                done: state.doneCount, total: state.fileCount,
                text: L.s("message_import_folder_progress", state.doneCount, state.fileCount),
                isStopping: state.isCancelled, onStop: { viewModel.cancelFolderImport() }, onHide: onHide
            )
        case .finished:
            Section {
                Text(state.importedCount > 0 ? L.plural("import_folder_imported", state.importedCount, state.name) : L.s("import_folder_none_imported"))
                if state.isOffline { Text(L.s("message_import_folder_offline")) }
                if state.notReadCount > 0 { Text(L.plural("import_folder_not_read", state.notReadCount)) }
                skipped
            }
            if let playlistId = state.playlistId {
                Button(L.s("action_open_playlist")) {
                    viewModel.onFolderImportClosed()
                    onOpenPlaylist(playlistId)
                }
            }
            FailedNames(title: L.plural("import_folder_failed", state.failedFiles.count), names: state.failedFiles)
        }
    }

    @ViewBuilder private var skipped: some View {
        if state.skippedCount > 0 { Text(L.plural("import_folder_skipped", state.skippedCount)) }
    }
}

/// The files of a playlist's export that's to be shared rather than saved. There's one export at a time, and it can finish on
/// another playlist's screen than it was started on, so this belongs to none.
@MainActor private enum SharedExport {
    /// Where the files are written, or nil if the last export was saved to Files
    private(set) static var folder: URL?

    /// Makes a new folder for the files, deleting the last export's; nil if it couldn't be made
    static func start() -> URL? {
        clear()
        let new = FileManager.default.temporaryDirectory.appending(path: "export-\(UUID().uuidString)", directoryHint: .isDirectory)
        do { try FileManager.default.createDirectory(at: new, withIntermediateDirectories: true) } catch { return nil }
        folder = new
        return new
    }

    /// Deletes the files
    static func clear() {
        if let folder { try? FileManager.default.removeItem(at: folder) }
        folder = nil
    }

    /// The files written so far, in the playlist's order, which their names start with
    static var files: [URL] {
        guard let folder, let found = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: [.isRegularFileKey]) else { return [] }
        return found.compactMap { $0 as? URL }
            .filter { (try? $0.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true }
            .sorted { $0.lastPathComponent.localizedStandardCompare($1.lastPathComponent) == .orderedAscending }
    }

    /// `title` as the name of a file
    static func fileName(_ title: String) -> String {
        let name = title.components(separatedBy: CharacterSet(charactersIn: "/\\:?%*|\"<>").union(.newlines)).joined(separator: "_")
            .trimmingCharacters(in: .whitespaces.union(CharacterSet(charactersIn: ".")))
        return name.isEmpty ? "Playlist" : String(name.prefix(60))
    }
}

/// Exporting a playlist's songs (`PlaylistExportDialogs.kt`): the formats, then the progress and the result
private struct PlaylistExportSheet: View {
    let state: PlaylistUiState
    let viewModel: any PlaylistViewModeling
    /// Closes the choice of format, or hides the progress
    let onHide: () -> Void
    @State private var format = PlaylistExportFormat.pdf
    @State private var pickingFolder = false
    @State private var savingList = false

    private var export: PlaylistExportState { state.songExport }

    var body: some View {
        NavigationStack {
            Form { content }
                .navigationTitle(export.stage == .idle ? L.s("title_export_playlist") : export.playlistTitle)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    if export.stage != .running {
                        ToolbarItem(placement: .cancellationAction) {
                            Button(L.s("generic_action_close")) {
                                viewModel.onExportClosed()
                                onHide()
                            }
                        }
                    }
                }
        }
        .fileImporter(isPresented: $pickingFolder, allowedContentTypes: [.folder]) { result in
            if case .success(let url) = result { save(format, to: url) }
        }
        .fileExporter(isPresented: $savingList, document: ExportPlaceholderDocument(), contentType: .plainText, defaultFilename: state.title + ".txt") { result in
            if case .success(let url) = result { save(.songList, to: url) }
        }
        .onChange(of: export.stage) { _, stage in
            if stage == .finished && export.exportedCount > 0 { presentShareSheet(for: SharedExport.files) }
        }
    }

    @ViewBuilder private var content: some View {
        switch export.stage {
        case .idle:
            Section {
                choice(.songList, "action_export_song_list", "description_export_song_list", systemImage: "list.bullet")
            }
            Section {
                choice(.pdf, "generic_action_export_to_pdf", "description_export_pdf", systemImage: "doc.richtext")
                choice(.chordPro, "action_export_chordpro", "description_export_chordpro", systemImage: "doc.text")
                choice(.ultimateGuitar, "action_export_ultimate_guitar", "description_export_ultimate_guitar", systemImage: "doc.text")
                choice(.plainText, "action_export_plain_text", "description_export_plain_text", systemImage: "doc.text")
            } footer: {
                Text(L.s("ios_export_playlist_files"))
            }
        case .running:
            TransferProgress(
                done: export.doneCount, total: export.songCount,
                text: L.s("message_export_playlist_progress", export.doneCount, export.songCount),
                isStopping: export.isCancelled, onStop: { viewModel.cancelExport() }, onHide: onHide
            )
        case .finished:
            Section {
                Text(export.exportedCount > 0 ? L.plural("export_playlist_exported", export.exportedCount) : L.s("export_playlist_none_exported"))
                if export.couldNotWrite { Text(L.s("message_export_playlist_not_written")) }
                if export.isOffline { Text(L.s("message_export_playlist_offline")) }
                let files = SharedExport.files
                if export.exportedCount > 0 && !files.isEmpty {
                    ShareLink(items: files) { Label(L.s("generic_action_share"), systemImage: "square.and.arrow.up") }
                }
            }
            FailedNames(
                title: L.plural("export_playlist_failed", export.failedSongs.count),
                names: export.failedSongs.map { $0.isEmpty ? L.s("export_playlist_unknown_song") : $0 }
            )
        }
    }

    /// A format, whose menu shares the export or saves it where the user picks next
    private func choice(_ format: PlaylistExportFormat, _ title: String, _ detail: String, systemImage: String) -> some View {
        Menu {
            Button(L.s("generic_action_share"), systemImage: "square.and.arrow.up") { share(format) }
            Button(L.s("ios_save_to_files"), systemImage: "folder") {
                self.format = format
                if format == .songList { savingList = true } else { pickingFolder = true }
            }
        } label: {
            ActionRowLabel(L.s(title), detail: L.s(detail), systemImage: systemImage)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    /// Exports to where the user picked
    private func save(_ format: PlaylistExportFormat, to url: URL) {
        SharedExport.clear()
        viewModel.export(format: format, destination: url)
    }

    /// Exports to the app's own storage, to open the share sheet with once it's finished
    private func share(_ format: PlaylistExportFormat) {
        guard let folder = SharedExport.start() else { return }
        viewModel.export(format: format, destination: format == .songList ? folder.appending(path: SharedExport.fileName(state.title) + ".txt") : folder)
    }
}

extension View {
    /// Shows where importing a folder stands, unless there's no import or its progress is `hidden`; `onOpenPlaylist` opens
    /// the new playlist
    func folderImportSheet(
        _ state: FolderImportState, hidden: Binding<Bool>, viewModel: any HomeViewModeling, onOpenPlaylist: @escaping (_ playlistId: Int) -> Void
    ) -> some View {
        let isPresented = Binding(
            get: { state.stage != .idle && !(state.stage == .running && hidden.wrappedValue) },
            // swiped away: an import carries on, and anything else is closed
            set: { if !$0 { if state.stage == .running { hidden.wrappedValue = true } else { viewModel.onFolderImportClosed() } } }
        )
        return sheet(isPresented: isPresented) {
            FolderImportSheet(state: state, viewModel: viewModel, onHide: { hidden.wrappedValue = true }, onOpenPlaylist: onOpenPlaylist)
        }
        // the next import's progress shows, whether or not this one's was hidden
        .onChange(of: state.stage) { _, stage in if stage != .running { hidden.wrappedValue = false } }
    }

    /// Shows the formats to export a playlist in while `choosing`, and where an export stands unless its progress is `hidden`
    func playlistExportSheet(_ state: PlaylistUiState, choosing: Binding<Bool>, hidden: Binding<Bool>, viewModel: any PlaylistViewModeling) -> some View {
        let stage = state.songExport.stage
        let hide = {
            choosing.wrappedValue = false
            hidden.wrappedValue = true
        }
        let isPresented = Binding(
            get: { choosing.wrappedValue || stage == .finished || (stage == .running && !hidden.wrappedValue) },
            set: {
                guard !$0 else { return }
                viewModel.onExportClosed()
                hide()
            }
        )
        return sheet(isPresented: isPresented) {
            PlaylistExportSheet(state: state, viewModel: viewModel, onHide: hide)
        }
    }
}
