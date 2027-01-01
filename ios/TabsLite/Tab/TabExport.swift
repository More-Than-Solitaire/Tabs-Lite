import Foundation
import SharedStubs

/// The file a tab is exported to for the share sheet, in the app's own storage. There's one at a time: an app the last one was shared
/// with may still be reading it until the next export.
@MainActor enum TabExportFile {
    /// The folder the last export is in
    private static var folder: URL?

    /// Where to export `tab` as `format`, in a new folder, after deleting the last export
    static func make(for tab: SharedStubs.Tab, as format: TabFileFormat) -> URL {
        if let folder { try? FileManager.default.removeItem(at: folder) }
        let new = FileManager.default.temporaryDirectory.appending(path: "tab-\(UUID().uuidString)", directoryHint: .isDirectory)
        // if it can't be made, the export fails and says so
        try? FileManager.default.createDirectory(at: new, withIntermediateDirectories: true)
        folder = new
        return new.appending(path: name("\(tab.songName) - \(tab.artistName)") + "." + format.fileExtension, directoryHint: .notDirectory)
    }

    /// `title` as the name of a file, without its extension; `ifEmpty` if nothing in it can be used
    nonisolated static func name(_ title: String, ifEmpty: String = "tab") -> String {
        let name = title.components(separatedBy: CharacterSet(charactersIn: "/\\:?%*|\"<>").union(.newlines)).joined(separator: "_")
            .trimmingCharacters(in: CharacterSet(charactersIn: ".").union(.whitespaces))
        return name.isEmpty ? ifEmpty : String(name.prefix(100))
    }
}

extension UserMessage {
    /// Whether it says a tab was exported, which the share sheet shows in its place
    var saysExported: Bool { message.rawValue == "message_export_success" || message.rawValue == "message_pdf_export_success" }
}
