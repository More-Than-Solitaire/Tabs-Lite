import SharedStubs
import UIKit

/// Draws a tab as an A4 PDF (Android: `TabPdf.kt`): the title centred at the top, then each line of the tab,
/// with chords in bold above the characters they belong to, onto as many pages as it needs
final class UIKitTabPdfRenderer: TabPdfRenderer {
    func pdf(title: String, artist: String, content: [TabContentBlock]) -> Data {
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
            func draw(_ text: String, font: UIFont, color: UIColor = .black) {
                if y + lineHeight > page.height - margin { newPage() }
                (text as NSString).draw(at: CGPoint(x: margin, y: y), withAttributes: [.font: font, .foregroundColor: color])
                y += lineHeight
            }

            newPage()
            let heading = title + " – " + artist
            let headingSize = (heading as NSString).size(withAttributes: [.font: titleFont])
            (heading as NSString).draw(at: CGPoint(x: (page.width - headingSize.width) / 2, y: y), withAttributes: [.font: titleFont])
            y += headingSize.height + 16

            for block in content {
                if block.spaceBefore { y += lineHeight / 2 }
                for line in TabLineLayout.lines(block) {
                    if !line.chords.isEmpty && block.tab {
                        draw(TabLineLayout.chordRowText(line.chords), font: chordFont, color: .darkGray)
                    }
                    if line.chords.isEmpty || !line.text.allSatisfy({ $0.isWhitespace }) { draw(line.text, font: textFont) }
                }
            }
        }
    }
}
