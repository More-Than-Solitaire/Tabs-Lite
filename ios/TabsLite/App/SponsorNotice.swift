// The dialog that says who sponsors the Pro the user has (SponsorNoticeDialog.kt on Android).
import SharedStubs
import SwiftUI
import UIKit

/// Shows the dialog whenever `viewModel` has a notice. It's a UIKit alert on top of everything, because SwiftUI can't
/// show one from the root view over a sheet, and most Pro features are chosen in sheets.
struct SponsorNoticeModifier: ViewModifier {
    let viewModel: any SponsorNoticeViewModeling

    /// How long to wait for a sheet that's still opening or closing, which can't present anything
    private static let retryDelay: TimeInterval = 0.5

    func body(content: Content) -> some View {
        content.onChange(of: viewModel.state.notice, initial: true) { _, notice in
            if let notice { present(notice) }
        }
    }

    private func present(_ notice: SponsorNotice) {
        guard let top = UIApplication.shared.topViewController, !top.isBeingPresented, !top.isBeingDismissed else {
            DispatchQueue.main.asyncAfter(deadline: .now() + Self.retryDelay) {
                // it may have been signed out of meanwhile
                if viewModel.state.notice == notice { present(notice) }
            }
            return
        }
        let alert = UIAlertController(title: L.s("sponsor_notice_title"), message: Self.message(notice), preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: L.s("generic_action_close"), style: .cancel) { _ in viewModel.onDismiss() })
        let thanks = UIAlertAction(title: L.s("sponsor_notice_thanks"), style: .default) { _ in viewModel.onThank() }
        alert.addAction(thanks)
        alert.preferredAction = thanks
        top.present(alert, animated: true)
    }

    /// "Pro has been sponsored for everyone by Sam and Kim, until December 24, 2027.", or "for you"
    static func message(_ notice: SponsorNotice) -> String {
        L.s(notice.isForAccount ? "sponsor_notice_message_account" : "sponsor_notice_message", names(notice.names), notice.until.formatted(date: .long, time: .omitted))
    }

    /// "Sam", "Sam and Kim", or "Sam, Kim and Lee"
    static func names(_ names: [String]) -> String {
        guard names.count > 1, let last = names.last else { return names.joined() }
        return L.s("sponsor_names_and", names.dropLast().joined(separator: ", "), last)
    }
}
