import SharedStubs
import UIKit

/// Draws a tab as a PDF to read from a music stand (Android: `TabPdf.kt`): the title centered at the top, then the lyrics double spaced, with
/// chords in bold above the characters they belong to, onto as many pages as it needs. Nothing runs off the page: tablature is shrunk to
/// fit its width, or cut into pieces if it's too wide to read that small, and other lines wrap (`TabPdfLayout`).
final class UIKitTabPdfRenderer {
    private static let fontSize: CGFloat = 12
    /// The smallest tablature is shrunk to
    private static let minFontSize: CGFloat = 7
    /// The margins at the sides, and above the first baseline and below the last one
    private static let sideMargin: CGFloat = 40, endMargin: CGFloat = 50

    /// A4, in points
    static let a4 = CGSize(width: 595, height: 842)
    /// US Letter, in points
    static let letter = CGSize(width: 612, height: 792)

    /// The paper of `region`, by its two-letter code: US Letter where that's what printers have, and A4 elsewhere
    static func paper(for region: String?) -> CGSize {
        let withLetter: Set = ["US", "CA", "MX", "BZ", "CL", "CO", "CR", "GT", "NI", "PA", "PH", "PR", "SV", "VE"]
        return region.map(withLetter.contains) == true ? letter : a4
    }

    /// A paginated PDF of the tab on `paper`, with its chords in `notation`. `artist` is left empty when `title` already names it.
    func pdf(
        title: String, artist: String, content: [TabContentBlock], notation: ChordNotation,
        paper: CGSize = UIKitTabPdfRenderer.paper(for: Locale.current.region?.identifier)
    ) -> Data {
        let availableWidth = paper.width - 2 * Self.sideMargin
        let titleFont = UIFont.boldSystemFont(ofSize: 18)
        let textFont = UIFont.systemFont(ofSize: Self.fontSize)
        let chordFont = UIFont.boldSystemFont(ofSize: Self.fontSize)
        // how wide a character of tablature is for each point of font size
        let charWidth = Self.width("0", .monospacedSystemFont(ofSize: 100, weight: .regular)) / 100

        func layOut(_ line: TabPdfLine) -> TabPdfLayout.LaidOutLine {
            TabPdfLayout.layOut(line, display: notation.display, textWidth: { Self.width($0, textFont) }, chordWidth: { Self.width($0, chordFont) })
        }

        return UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: paper)).pdfData { context in
            context.beginPage()
            /// The baseline of the last line drawn
            var y = Self.endMargin

            let heading = TabPdfLine(text: artist.isEmpty ? title : title + " – " + artist)
            for (index, line) in TabPdfLayout.wrap(heading, availableWidth: availableWidth, width: { Self.width($0.text, titleFont) }).enumerated() {
                if index > 0 { y += titleFont.lineHeight }
                let text = line.text.trimmingCharacters(in: .whitespaces)
                Self.draw(text, x: (paper.width - Self.width(text, titleFont)) / 2, baseline: y, titleFont)
            }
            // the first line goes where it would after a line of chords and lyrics, with some room after the title
            y += titleFont.lineHeight * 2 - textFont.lineHeight * 2

            /// Moves down to the next line's baseline, on a new page if it doesn't fit
            func nextLine(_ advance: CGFloat) {
                y += advance
                if y > paper.height - Self.endMargin {
                    context.beginPage()
                    y = Self.endMargin
                }
            }

            for (index, block) in content.enumerated() {
                if index > 0 && block.spaceBefore { y += textFont.lineHeight * 2 }
                if block.monospace {
                    drawMonospace(block, notation: notation, charWidth: charWidth, availableWidth: availableWidth, baseline: { y }, nextLine: nextLine)
                } else {
                    for line in TabPdfLayout.lines(block).flatMap({ TabPdfLayout.wrap($0, availableWidth: availableWidth) { layOut($0).width } }) {
                        // double spaced, with room for chords above the text
                        nextLine(textFont.lineHeight * 2)
                        for run in layOut(line).runs {
                            Self.draw(run.text, x: Self.sideMargin + run.x, baseline: run.isAbove ? y - Self.fontSize : y, run.isChord ? chordFont : textFont)
                        }
                    }
                }
            }
        }
    }

    /// Draws tablature or a chord chart, its columns lined up. `nextLine` moves `baseline` down.
    private func drawMonospace(
        _ block: TabContentBlock, notation: ChordNotation, charWidth: CGFloat, availableWidth: CGFloat,
        baseline: () -> CGFloat, nextLine: (CGFloat) -> Void
    ) {
        let lines = TabLineLayout.lines(block)
        let layout = TabPdfLayout.monospace(
            lines, display: notation.display, charWidth: charWidth, availableWidth: availableWidth, maxFontSize: Self.fontSize, minFontSize: Self.minFontSize
        )
        let font = UIFont.monospacedSystemFont(ofSize: layout.fontSize, weight: .regular)
        let bold = UIFont.monospacedSystemFont(ofSize: layout.fontSize, weight: .bold)
        let maxColumns = Int(availableWidth / (charWidth * layout.fontSize) + 0.001)
        // single spaced unless there are chords to fit between the lines
        let hasChords = lines.contains { !$0.chords.isEmpty }
        for (index, chunk) in layout.chunks.enumerated() {
            for (number, line) in chunk.enumerated() {
                // a blank line between the pieces of a block too wide for the page
                let gap = index > 0 && number == 0 ? font.lineHeight : 0
                nextLine(font.lineHeight * (hasChords ? 2 : 1) + gap)
                Self.draw(line.text, x: Self.sideMargin, baseline: baseline(), font)
                let chords = TabPdfLayout.chordRowText(line, maxColumns: maxColumns, display: notation.display)
                Self.draw(chords, x: Self.sideMargin, baseline: baseline() - layout.fontSize, bold)
            }
        }
    }

    private static func width(_ text: String, _ font: UIFont) -> CGFloat { (text as NSString).size(withAttributes: [.font: font]).width }

    private static func draw(_ text: String, x: CGFloat, baseline: CGFloat, _ font: UIFont) {
        if text.isEmpty { return }
        (text as NSString).draw(at: CGPoint(x: x, y: baseline - font.ascender), withAttributes: [.font: font, .foregroundColor: UIColor.black])
    }
}
