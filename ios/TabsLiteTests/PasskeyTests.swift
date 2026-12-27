import XCTest
@testable import TabsLite

/// What the passkey prompts answer, as the backend reads it
final class PasskeyTests: XCTestCase {
    func testBase64URLHasNoPaddingAndReadsBack() {
        // every length of padding, with bytes that base64 writes as + and /
        for bytes: [UInt8] in [[], [0xFB], [0xFB, 0xFF], [0xFB, 0xFF, 0xFE], Array(0...255)] {
            let data = Data(bytes)
            XCTAssertNil(data.base64URL.rangeOfCharacter(from: CharacterSet(charactersIn: "+/=")))
            XCTAssertEqual(Data(base64URL: data.base64URL), data)
        }
        XCTAssertEqual(Data([0xFB, 0xFF]).base64URL, "-_8")
        XCTAssertNil(Data(base64URL: "not base64!"))
    }

    func testAnswerIsTheJSONBrowsersGive() throws {
        let answer = PasskeyAnswer(credentialID: Data([0xFB, 0xFF]), response: ["clientDataJSON": "e30", "signature": "c2ln"])
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(answer.json.utf8)) as? [String: Any])
        XCTAssertEqual(json["id"] as? String, "-_8")
        XCTAssertEqual(json["rawId"] as? String, "-_8")
        XCTAssertEqual(json["type"] as? String, "public-key")
        XCTAssertEqual(json["response"] as? [String: String], ["clientDataJSON": "e30", "signature": "c2ln"])
        XCTAssertNotNil(json["clientExtensionResults"] as? [String: Any])
    }

    func testPasskeysStayOffUntilTheTeamIDIsSet() {
        XCTAssertFalse(PasskeyService().isAvailable)
    }
}
