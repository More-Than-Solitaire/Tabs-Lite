// Error reports, anonymous metrics and user feedback through Sentry Cocoa, for the shared Kotlin code's
// `ErrorReporter`, `MetricsSink` and `FeedbackSender` (as SentryErrorReporter, SentryMetricsSink and
// SentryFeedback do on Android). Off unless the build has a DSN (`SENTRY_DSN` in project.yml, ios/RELEASING.md).
// The same privacy rules as the Android app: no search queries, emails or account IDs in messages, tags or
// metrics (the shared code never passes them), no screenshots, and no default PII.
import Foundation
import Sentry
import Shared

enum SentrySetup {
    /// Whether Sentry is on in this build
    static let isEnabled: Bool = start()

    private static func start() -> Bool {
        guard let dsn = Bundle.main.object(forInfoDictionaryKey: "SentryDSN") as? String,
              !dsn.isEmpty, !dsn.hasPrefix("$(") else { return false }
        SentrySDK.start { options in
            options.dsn = dsn
            options.sendDefaultPii = false
            options.attachScreenshot = false
            options.attachViewHierarchy = false
            options.tracesSampleRate = 0.05
            #if DEBUG
            options.environment = "debug"
            #endif
        }
        return true
    }
}

final class SentryErrorReporter: NSObject, Shared.ErrorReporter {
    func captureException(error: KotlinThrowable, tags: [String: String], extras: [String: String]) {
        let event = Event(level: .error)
        let type = String(describing: Swift.type(of: error))
        event.exceptions = [Exception(value: error.message ?? type, type: type)]
        event.tags = tags
        var extra: [String: Any] = extras
        let trace = error.getStackTrace()
        extra["kotlin_stack"] = (0..<min(40, Int(trace.size))).compactMap { trace.get(index: Int32($0)) as? String }.joined(separator: "\n")
        event.extra = extra
        SentrySDK.capture(event: event)
    }

    func captureWarning(message: String, tags: [String: String], fingerprint: [String]) {
        let event = Event(level: .warning)
        event.message = SentryMessage(formatted: message)
        event.tags = tags
        event.fingerprint = fingerprint
        SentrySDK.capture(event: event)
    }

    func setTag(key: String, value: String) {
        SentrySDK.configureScope { scope in scope.setTag(value: value, key: key) }
    }

    func isExpected(error: KotlinThrowable) -> Bool { false }
}

final class SentryMetricsSink: NSObject, Shared.MetricsSink {
    func count(name: String, attributes: [String: Any]) {
        SentrySDK.metrics.count(key: name, value: 1, attributes: Self.attributes(attributes))
    }

    func distribution(name: String, value: Double, unit: String?, attributes: [String: Any]) {
        let sentryUnit: SentryUnit? = switch unit {
        case "millisecond": .millisecond
        case "second": .second
        default: nil
        }
        SentrySDK.metrics.distribution(key: name, value: value, unit: sentryUnit, attributes: Self.attributes(attributes))
    }

    private static func attributes(_ values: [String: Any]) -> [String: any SentryAttributeValue] {
        values.mapValues { value -> any SentryAttributeValue in
            switch value {
            case let bool as KotlinBoolean: return bool.boolValue
            case let double as KotlinDouble: return double.doubleValue
            case let float as KotlinFloat: return Double(float.floatValue)
            case let number as KotlinNumber: return Int(number.int64Value)
            default: return "\(value)"
            }
        }
    }
}

final class SentryFeedbackSender: NSObject, Shared.FeedbackSender {
    /// iOS can't take a screenshot of the app for feedback, so `screenshot` is always nil
    func send(feedback: Shared.UserFeedback, screenshot: (any Shared.Screenshot)?) {
        guard SentrySetup.isEnabled else { return }
        SentrySDK.configureScope { scope in
            for (key, value) in feedback.tags { scope.setTag(value: value, key: key) }
        }
        SentrySDK.capture(feedback: SentryFeedback(
            message: feedback.message,
            name: nil,
            email: feedback.email,
            source: .custom,
            associatedEventId: nil,
            attachments: nil
        ))
    }
}
