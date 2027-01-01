import SharedStubs
import UIKit

/// Draws a tab as an A4 PDF (Android: `TabPdf.kt`): the title centred at the top, then each line of the tab,
/// with chords in bold above the characters they belong to, onto as many pages as it needs. Nothing runs off the page:
/// tablature is shrunk to fit its width, or cut into pieces if it's too wide to read that small, and other lines wrap
/// (`TabPdfLayout`).
final class UIKitTabPdfRenderer {
    private static let fontSize: CGFloat = 10
    /// The smallest tablature is shrunk to
    private static let minFontSize: CGFloat = 7

    /// A paginated A4 PDF of the tab, with the chords above lines shown in `notation`. `artist` is left empty when `title` already names it.
    func pdf(title: String, artist: String, content: [TabContentBlock], notation: ChordNotation) -> Data {
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        let margin: CGFloat = 40
        let availableWidth = page.width - 2 * margin
        // how wide a character is for each point of font size
        let charWidth = ("0" as NSString).size(withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 100, weight: .regular)]).width / 100

        return UIGraphicsPDFRenderer(bounds: page).pdfData { context in
            var y: CGFloat = 0
            func newPage() {
                context.beginPage()
                y = margin
            }
            func draw(_ text: String, font: UIFont, lineHeight: CGFloat, color: UIColor = .black) {
                (text as NSString).draw(at: CGPoint(x: margin, y: y), withAttributes: [.font: font, .foregroundColor: color])
                y += lineHeight
            }
            /// Draw a line and the chord row above it, which stays on the same page
            func draw(_ line: TabLine, chordsAbove: Bool, fontSize: CGFloat) {
                let textFont = UIFont.monospacedSystemFont(ofSize: fontSize, weight: .regular)
                let lineHeight = textFont.lineHeight + 1
                let chordRow = chordsAbove && !line.chords.isEmpty
                let textLine = line.chords.isEmpty || !line.text.allSatisfy { $0.isWhitespace }
                let lines: CGFloat = (chordRow ? 1 : 0) + (textLine ? 1 : 0)
                if y + lineHeight * lines > page.height - margin { newPage() }
                if chordRow {
                    let maxColumns = Int(availableWidth / (charWidth * fontSize) + 0.001)
                    let chords = TabPdfLayout.chordRowText(line, maxColumns: maxColumns, display: notation.display)
                    draw(chords, font: .monospacedSystemFont(ofSize: fontSize, weight: .bold), lineHeight: lineHeight, color: .darkGray)
                }
                if textLine { draw(line.text, font: textFont, lineHeight: lineHeight) }
            }

            newPage()
            let centered = NSMutableParagraphStyle()
            centered.alignment = .center
            let heading = NSAttributedString(
                string: artist.isEmpty ? title : title + " – " + artist,
                attributes: [.font: UIFont.boldSystemFont(ofSize: 18), .paragraphStyle: centered]
            )
            let headingHeight = ceil(heading.boundingRect(
                with: CGSize(width: availableWidth, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin], context: nil
            ).height)
            heading.draw(with: CGRect(x: margin, y: y, width: availableWidth, height: headingHeight), options: [.usesLineFragmentOrigin], context: nil)
            y += headingHeight + 16

            let lineHeight = UIFont.monospacedSystemFont(ofSize: Self.fontSize, weight: .regular).lineHeight + 1
            for block in content {
                if block.spaceBefore { y += lineHeight / 2 }
                let lines = TabLineLayout.lines(block)
                if block.monospace {
                    let layout = TabPdfLayout.monospace(
                        lines, display: notation.display, charWidth: charWidth, availableWidth: availableWidth,
                        maxFontSize: Self.fontSize, minFontSize: Self.minFontSize
                    )
                    for (index, chunk) in layout.chunks.enumerated() {
                        // a blank line between the pieces of a block too wide for the page
                        if index > 0 { y += lineHeight }
                        for line in chunk { draw(line, chordsAbove: block.tab, fontSize: layout.fontSize) }
                    }
                } else {
                    let columns = Int(availableWidth / (charWidth * Self.fontSize))
                    for line in lines.flatMap({ TabPdfLayout.wrap($0, columns: columns) }) {
                        draw(line, chordsAbove: block.tab, fontSize: Self.fontSize)
                    }
                }
            }
        }
    }
}
