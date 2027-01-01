// The one platform service the fake tab screen uses, which the app's `UIKitTabPdfRenderer` implements for it and for Kotlin
import Foundation

/// Writing exported files: Kotlin builds the bytes; iOS turns tab content into a PDF.
public protocol TabPdfRenderer: AnyObject {
    /// A paginated A4 PDF of the tab (Android: `TabPdf.kt`), with the chords above lines shown in `notation`. The
    /// iOS implementation draws with `UIGraphicsPDFRenderer`. `artist` is left empty when `title` already names it.
    func pdf(title: String, artist: String, content: [TabContentBlock], notation: ChordNotation) -> Data
}
