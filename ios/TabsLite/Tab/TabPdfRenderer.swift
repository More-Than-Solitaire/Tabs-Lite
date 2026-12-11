import SharedStubs
import UIKit

/// Draws a tab as an A4 PDF (Android: `TabPdf.kt`): the title centred at the top, then each line of the tab,
/// with chords in bold above the characters they belong to, onto as many pages as it needs
final class UIKitTabPdfRenderer: TabPdfRenderer {
    func pdf(title: String, artist: String, content: [TabContentBlock], notation: ChordNotation) -> Data {
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        let margin: CGFloat = 40
        let titleFont = UIFont.boldSystemFont(ofSize: 18)
        let textFont = UIFont.monospacedSystemFont(ofSize: 10, weight: .regular)
        let chordFont = UIFont.monospacedSystemFont(ofSize: 10, weight: .bold)
        let lineHeight = textFont.lineHeight + 1

        return UIGraphicsPDFRenderer(bounds: page).pdfData { context in
            var y: CGFloat = 0
            func newPage() {
                context.beginPage()
                y = margin
            }
            /// Start a new page unless `lines` more lines fit on this one
            func keepTogether(_ lines: Int) {
                if y + lineHeight * CGFloat(lines) > page.height - margin { newPage() }
            }
            func draw(_ text: String, font: UIFont, color: UIColor = .black) {
                keepTogether(1)
                (text as NSString).draw(at: CGPoint(x: margin, y: y), withAttributes: [.font: font, .foregroundColor: color])
                y += lineHeight
            }

            newPage()
            let heading = artist.isEmpty ? title : title + " – " + artist
            let headingSize = (heading as NSString).size(withAttributes: [.font: titleFont])
            (heading as NSString).draw(at: CGPoint(x: (page.width - headingSize.width) / 2, y: y), withAttributes: [.font: titleFont])
            y += headingSize.height + 16

            for block in content {
                if block.spaceBefore { y += lineHeight / 2 }
                for line in TabLineLayout.lines(block) {
                    let chordRow = !line.chords.isEmpty && block.tab
                    let textLine = line.chords.isEmpty || !line.text.allSatisfy({ $0.isWhitespace })
                    // a chord row stays on the page of the line it's above
                    keepTogether((chordRow ? 1 : 0) + (textLine ? 1 : 0))
                    if chordRow {
                        draw(TabLineLayout.chordRowText(line.chords, display: notation.display), font: chordFont, color: .darkGray)
                    }
                    if textLine { draw(line.text, font: textFont) }
                }
            }
        }
    }
}
