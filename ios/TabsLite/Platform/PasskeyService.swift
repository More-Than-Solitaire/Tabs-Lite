// Passkeys, for the shared Kotlin code: the Swift side of `PasskeyBridge`, shared/src/commonMain/.../data/firebase/BridgedAccount.kt.
// The backend checks them (its passkeys.ts), so the prompts' answers go back as WebAuthn's JSON, as browsers give them.
import AuthenticationServices
import Foundation
import Shared
import UIKit

/// `PasskeyBridge` over AuthenticationServices. iOS only gives the app tabslite.com's passkeys if the site's
/// apple-app-site-association names it (`webcredentials`), which needs the team ID (ios/RELEASING.md).
final class PasskeyService: NSObject, Shared.PasskeyBridge {
    /// Not reported as an error: what the shared code would tell the user doesn't depend on it
    private static let badOptions = Shared.FirebaseBridgeError(code: "PASSKEY_OPTIONS", message: "The passkey options can't be read")

    /// The prompt being shown, kept while it is, and who to tell how it ended
    private var current: (controller: ASAuthorizationController, callback: any Shared.PasskeyCallback)?

    /// `TABSLITE_PASSKEYS` in project.yml, which stays off until the app is associated with tabslite.com
    var isAvailable: Bool { Bundle.main.object(forInfoDictionaryKey: "TabsLitePasskeys") as? String == "YES" }

    var deviceName: String { UIDevice.current.model }

    func create(optionsJson: String, callback: any Shared.PasskeyCallback) {
        guard let options = Self.decode(CreationOptions.self, optionsJson),
              let challenge = Data(base64URL: options.challenge), let userID = Data(base64URL: options.user.id)
        else { return callback.onError(error: Self.badOptions) }
        let provider = ASAuthorizationPlatformPublicKeyCredentialProvider(relyingPartyIdentifier: options.rp.id)
        let request = provider.createCredentialRegistrationRequest(challenge: challenge, name: options.user.name, userID: userID)
        request.userVerificationPreference = .required
        if #available(iOS 17.4, *) {
            request.excludedCredentials = (options.excludeCredentials ?? []).compactMap { Data(base64URL: $0.id) }
                .map(ASAuthorizationPlatformPublicKeyCredentialDescriptor.init(credentialID:))
        }
        show(request, callback)
    }

    func get(optionsJson: String, callback: any Shared.PasskeyCallback) {
        guard let options = Self.decode(RequestOptions.self, optionsJson), let challenge = Data(base64URL: options.challenge)
        else { return callback.onError(error: Self.badOptions) }
        let provider = ASAuthorizationPlatformPublicKeyCredentialProvider(relyingPartyIdentifier: options.rpId)
        let request = provider.createCredentialAssertionRequest(challenge: challenge)
        request.userVerificationPreference = .required
        show(request, callback)
    }

    private func show(_ request: ASAuthorizationRequest, _ callback: any Shared.PasskeyCallback) {
        DispatchQueue.main.async {
            let controller = ASAuthorizationController(authorizationRequests: [request])
            controller.delegate = self
            controller.presentationContextProvider = self
            self.current = (controller, callback)
            controller.performRequests()
        }
    }

    /// Who to tell about the prompt that just ended, once
    private func takeCallback() -> (any Shared.PasskeyCallback)? {
        defer { current = nil }
        return current?.callback
    }

    private static func decode<T: Decodable>(_ type: T.Type, _ json: String) -> T? {
        try? JSONDecoder().decode(type, from: Data(json.utf8))
    }

    /// The parts of WebAuthn's `PublicKeyCredentialCreationOptionsJSON` iOS takes
    private struct CreationOptions: Decodable {
        struct RelyingParty: Decodable { let id: String }
        struct User: Decodable { let id: String; let name: String }
        struct Credential: Decodable { let id: String }
        let challenge: String
        let rp: RelyingParty
        let user: User
        let excludeCredentials: [Credential]?
    }

    /// The parts of WebAuthn's `PublicKeyCredentialRequestOptionsJSON` iOS takes
    private struct RequestOptions: Decodable {
        let challenge: String
        let rpId: String
    }
}

extension PasskeyService: ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        UIApplication.shared.topViewController?.view.window ?? ASPresentationAnchor()
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization authorization: ASAuthorization) {
        let callback = takeCallback()
        let answer: PasskeyAnswer
        switch authorization.credential {
        case let made as ASAuthorizationPlatformPublicKeyCredentialRegistration:
            answer = PasskeyAnswer(credentialID: made.credentialID, response: [
                "clientDataJSON": made.rawClientDataJSON.base64URL,
                "attestationObject": (made.rawAttestationObject ?? Data()).base64URL,
            ])
        case let used as ASAuthorizationPlatformPublicKeyCredentialAssertion:
            answer = PasskeyAnswer(credentialID: used.credentialID, response: [
                "clientDataJSON": used.rawClientDataJSON.base64URL,
                "authenticatorData": (used.rawAuthenticatorData ?? Data()).base64URL,
                "signature": (used.signature ?? Data()).base64URL,
                "userHandle": (used.userID ?? Data()).base64URL,
            ])
        default:
            callback?.onError(error: Shared.FirebaseBridgeError(code: "PASSKEY_TYPE", message: "The prompt returned something else than a passkey"))
            return
        }
        callback?.onAnswer(json: answer.json)
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        let callback = takeCallback()
        let code = (error as? ASAuthorizationError)?.code
        if #available(iOS 18.0, *), code == .matchedExcludedCredential {
            callback?.onAlreadyAdded()
        } else if code == .canceled {
            callback?.onCancelled()
        } else {
            callback?.onError(error: Shared.FirebaseBridgeError(code: "PASSKEY_\((error as NSError).code)", message: error.localizedDescription))
        }
    }
}

/// A passkey's answer, in the JSON browsers give it in (WebAuthn's `PublicKeyCredential.toJSON()`)
struct PasskeyAnswer {
    let credentialID: Data
    let response: [String: String]

    var json: String {
        let id = credentialID.base64URL
        let fields: [String: Any] = ["id": id, "rawId": id, "type": "public-key", "clientExtensionResults": [String: Any](), "response": response]
        let data = (try? JSONSerialization.data(withJSONObject: fields)) ?? Data()
        return String(decoding: data, as: UTF8.self)
    }
}

extension Data {
    /// WebAuthn's base64: `-` and `_` for `+` and `/`, without padding
    var base64URL: String {
        base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }

    /// Reads `base64URL`; nil if it isn't
    init?(base64URL text: String) {
        let base64 = text.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        self.init(base64Encoded: base64.padding(toLength: (base64.count + 3) / 4 * 4, withPad: "=", startingAt: 0))
    }
}
