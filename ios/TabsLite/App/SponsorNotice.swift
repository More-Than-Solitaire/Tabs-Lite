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

    /// Shows the alert about `notice`, with what Pro adds in place of the button that lists it if `showBenefits`
    private func present(_ notice: SponsorNotice, showBenefits: Bool = false) {
        guard let top = UIApplication.shared.topViewController, !top.isBeingPresented, !top.isBeingDismissed else {
            DispatchQueue.main.asyncAfter(deadline: .now() + Self.retryDelay) {
                // it may have been signed out of meanwhile
                if viewModel.state.notice == notice { present(notice, showBenefits: showBenefits) }
            }
            return
        }
        let title = L.s(notice.isForAccount ? "sponsor_notice_title_account" : "sponsor_notice_title")
        let message = showBenefits ? "\(Self.message(notice))\n\n\(Self.benefits)" : Self.message(notice)
        let alert = UIAlertController(title: title, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: L.s("generic_action_close"), style: .cancel) { _ in viewModel.onDismiss() })
        if notice.isForAccount && !showBenefits {
            // an alert closes with any of its buttons, so the list is in another one
            alert.addAction(UIAlertAction(title: L.s("sponsor_notice_whats_included"), style: .default) { _ in present(notice, showBenefits: true) })
        }
        let thanks = UIAlertAction(title: L.s("sponsor_notice_thanks"), style: .default) { _ in viewModel.onThank() }
        alert.addAction(thanks)
        alert.preferredAction = thanks
        top.present(alert, animated: true)
    }

    /// What Pro adds, a line each
    static var benefits: String {
        PlusBenefits.keys.map { "• " + L.s($0) }.joined(separator: "\n")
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

/// What Tabs Lite Pro adds, for the account screen and the sponsor dialog
enum PlusBenefits {
    /// The strings that say so, in order
    static let keys = ["plus_benefit_sync", "plus_benefit_share", "plus_benefit_pedal", "plus_benefit_instruments", "plus_benefit_simplify", "plus_benefit_support"]
}
