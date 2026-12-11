import Foundation
import UIKit

/// Emails to support (`SupportEmail.kt`): how feedback and problem reports are sent in the edition without
/// accounts (`HomeUiState.sendsFeedbackByEmail`, `TabUiState.reportsProblemsByEmail`), and Pro's support
enum SupportEmail {
    static let address = "support@tabslite.com"

    /// A mailto link to support, with the app version and device below where the user writes
    ///
    /// - Parameters:
    ///   - subject: the email's subject
    ///   - about: what the email is about (e.g. "Tab: https://tabslite.com/tab/123"), added to the details
    ///   - message: text to start the email with, above the details
    static func url(subject: String, about: String? = nil, message: String = "") -> URL? {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "unknown"
        let device = UIDevice.current
        var details = "\n\n---\n"
        if let about { details += "\(about)\n" }
        details += "App version: \(version)\n"
        details += "Device: \(device.model) (\(device.systemName) \(device.systemVersion))\n"
        var components = URLComponents()
        components.scheme = "mailto"
        components.path = address
        components.queryItems = [
            URLQueryItem(name: "subject", value: subject),
            URLQueryItem(name: "body", value: message + details),
        ]
        return components.url
    }
}
