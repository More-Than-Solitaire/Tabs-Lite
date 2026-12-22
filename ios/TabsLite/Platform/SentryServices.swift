// Error reports, anonymous metrics and user feedback through Sentry Cocoa, for the shared Kotlin code's
// `ErrorReporter`, `MetricsSink` and `FeedbackSender` (as SentryErrorReporter, SentryMetricsSink and
// SentryFeedback do on Android). Off unless the build has a DSN (`SENTRY_DSN` in project.yml, ios/RELEASING.md).
// The same privacy rules as the Android app: no search queries, emails or account IDs in messages, tags or
// metrics (the shared code never passes them), no screenshots, and no default PII. The account ID is only in the user
// field of errors: metrics, traces and feedback are sent without a user.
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
            options.beforeSend = SentryAccount.prepare
            options.beforeSendMetric = SentryAccount.removeUser
            #if DEBUG
            options.environment = "debug"
            #endif
        }
        return true
    }
}

/// Keeps the signed in account to error reports, since Sentry adds the user to everything it sends (as
/// `SentryAccount.kt` does on Android). Feedback, which skips `beforeSend`, is sent without one by `SentryFeedbackSender`.
enum SentryAccount {
    /// The account errors are sent with, for putting it back after feedback; nil when signed out
    static var current: User?

    /// Takes the user off a trace, and account IDs and search queries out of an error's messages
    static func prepare(_ event: Event) -> Event? {
        if event.type == "transaction" {
            event.user = nil
            return event
        }
        for exception in event.exceptions ?? [] {
            if let value = exception.value { exception.value = ErrorReports.shared.scrub(text: value) }
        }
        return event
    }

    /// The metric without its user
    static func removeUser(_ metric: SentryMetric) -> SentryMetric? {
        var anonymous = metric
        anonymous.attributes = metric.attributes.filter { !$0.key.hasPrefix("user.") }
        return anonymous
    }
}

final class SentryErrorReporter: NSObject, Shared.ErrorReporter {
    /// How many causes of an exception are sent with it
    private static let maxCauses = 5

    func captureException(error: KotlinThrowable, tags: [String: String], extras: [String: String]) {
        let event = Event(level: .error)
        // the exception and its causes, innermost first as Sentry lists them
        var exceptions: [Exception] = []
        var next: KotlinThrowable? = error
        while let throwable = next, exceptions.count < Self.maxCauses {
            let type = Self.typeName(throwable)
            exceptions.insert(Exception(value: throwable.message ?? type, type: type), at: 0)
            next = throwable.cause
        }
        event.exceptions = exceptions
        event.tags = tags
        // without a native stack trace Sentry would group by the message, which can hold IDs: group by the
        // operation that failed (the stable `what` tag) and the exception instead, as the stack trace does on Android
        if let what = tags["what"] {
            var fingerprint = ["exception", what, Self.typeName(error)]
            if let bridgeError = error as? Shared.FirebaseBridgeException { fingerprint.append(bridgeError.code) }
            event.fingerprint = fingerprint
        }
        var extra: [String: Any] = extras
        let trace = error.getStackTrace()
        extra["kotlin_stack"] = (0..<min(40, Int(trace.size))).compactMap { trace.get(index: Int32($0)) as? String }.joined(separator: "\n")
        event.extra = extra
        SentrySDK.capture(event: event)
    }

    private static func typeName(_ error: KotlinThrowable) -> String { String(describing: Swift.type(of: error)) }

    func captureWarning(message: String, tags: [String: String], fingerprint: [String]) {
        let event = Event(level: .warning)
        event.message = SentryMessage(formatted: ErrorReports.shared.scrub(text: message))
        event.tags = tags
        event.fingerprint = fingerprint
        SentrySDK.capture(event: event)
    }

    func setTag(key: String, value: String) {
        SentrySDK.configureScope { scope in scope.setTag(value: value, key: key) }
    }

    func removeTag(key: String) {
        SentrySDK.configureScope { scope in scope.removeTag(key: key) }
    }

    /// The account's ID alone: no email address or name
    func setUser(accountId: String?) {
        SentryAccount.current = accountId.map { User(userId: $0) }
        SentrySDK.setUser(SentryAccount.current)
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
            case let number as NSNumber: return Int(number.int64Value)
            default: return "\(value)"
            }
        }
    }
}

final class SentryFeedbackSender: NSObject, Shared.FeedbackSender {
    /// iOS can't take a screenshot of the app for feedback, so `screenshot` is always nil
    func send(feedback: Shared.UserFeedback, screenshot: (any Shared.Screenshot)?) -> Bool {
        // without Sentry started nothing is sent, which the user is told
        guard SentrySetup.isEnabled else { return false }
        let email = feedback.email?.trimmingCharacters(in: .whitespacesAndNewlines)
        let hasEmail = !(email ?? "").isEmpty
        // Sentry Cocoa can't capture feedback with a scope of its own (Android passes one), so the tags go on the
        // global scope just for this capture, which applies the scope before it returns, and the earlier values
        // are put back so they don't stick to later events
        // the account is taken off the same way, as feedback doesn't say which one it's from
        var earlier: [String: String] = [:]
        SentrySDK.configureScope { scope in
            earlier = scope.tags
            scope.setUser(nil)
            for (key, value) in feedback.tags { scope.setTag(value: value, key: key) }
        }
        SentrySDK.capture(feedback: SentryFeedback(
            message: feedback.message,
            name: nil,
            email: hasEmail ? email : nil,
            source: .custom,
            associatedEventId: nil,
            attachments: nil
        ))
        SentrySDK.configureScope { scope in
            scope.setUser(SentryAccount.current)
            for key in feedback.tags.keys {
                if let value = earlier[key] { scope.setTag(value: value, key: key) } else { scope.removeTag(key: key) }
            }
        }
        UsageMetrics.shared.feedbackSent(hasScreenshot: false, hasEmail: hasEmail, outcome: .success)
        return true
    }
}
