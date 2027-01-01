import Shared
import XCTest
@testable import TabsLite

/// The bridges' conversions of Firebase values and errors for the shared Kotlin code
final class FirebaseBridgeTests: XCTestCase {
    func testListsKeepTheirNulls() throws {
        let list = try XCTUnwrap(FirebaseValues.plain(["a", NSNull(), "c"]) as? [Any])
        XCTAssertEqual(list.count, 3)
        XCTAssertEqual(list[0] as? String, "a")
        XCTAssertTrue(list[1] is NSNull)
        XCTAssertEqual(list[2] as? String, "c")
    }

    func testMapsLeaveOutTheirNulls() {
        let map = FirebaseValues.plainMap(["a": "x", "b": NSNull()])
        XCTAssertEqual(map.keys.sorted(), ["a"])
    }

    func testAuthNetworkErrorsAreUnavailable() {
        let offline = NSError(domain: "FIRAuthErrorDomain", code: 17020)
        XCTAssertEqual(FirebaseAuthBridge.bridgeError(offline).code, "UNAVAILABLE")
        XCTAssertEqual(FirebaseAuthBridge.bridgeError(URLError(.notConnectedToInternet)).code, "UNAVAILABLE")
    }

    /// Functions passes on URLSession's error when it can't reach the server
    func testFunctionsNetworkErrorsAreUnavailable() {
        XCTAssertEqual(FirebaseValues.bridgeError(URLError(.notConnectedToInternet)).code, "UNAVAILABLE")
        XCTAssertEqual(FirebaseValues.bridgeError(NSError(domain: "somewhere else", code: 14)).code, "UNKNOWN")
    }

    func testOtherAuthErrorsKeepTheirCode() {
        let wrongLink = NSError(domain: "FIRAuthErrorDomain", code: 17052)
        XCTAssertEqual(FirebaseAuthBridge.bridgeError(wrongLink).code, "AUTH_17052")
    }
}

final class RecordingSessionTests: XCTestCase {
    private struct Refused: Error {}
    private var active = false
    private var refuses = false

    private func makeSession() -> RecordingSession {
        RecordingSession(activate: { [unowned self] in
            if self.refuses { throw Refused() }
            self.active = true
        }, deactivate: { [unowned self] in self.active = false })
    }

    /// The tuner opens before the tab that was following chords closes
    func testTheSessionLastsUntilItsLastUserStops() throws {
        let session = makeSession()
        try session.begin()
        try session.begin()
        session.end()
        XCTAssertTrue(active)
        session.end()
        XCTAssertFalse(active)
    }

    func testAMicrophoneThatCantStartDoesntEndTheOthersSession() throws {
        let session = makeSession()
        try session.begin()
        refuses = true
        XCTAssertThrowsError(try session.begin())
        XCTAssertTrue(active)
        session.end()
        XCTAssertFalse(active)
    }
}

final class ResamplerTests: XCTestCase {
    /// A second of an A, in chunks as the microphone sends them, is still a second of an A
    func testAToneKeepsItsPitchAcrossChunks() throws {
        let resampler = try XCTUnwrap(Resampler(from: 44_100, to: 48_000))
        let tone = (0..<44_100).map { sin(2 * Float.pi * 440 * Float($0) / 44_100) }
        var resampled: [Float] = []
        for start in stride(from: 0, to: tone.count, by: 2048) {
            resampled += Array(tone[start..<min(start + 2048, tone.count)]).withUnsafeBufferPointer(resampler.resample)
        }
        XCTAssertEqual(resampled.count, 48_000, accuracy: 200)
        let cycles = zip(resampled, resampled.dropFirst()).filter { $0 < 0 && $1 >= 0 }.count
        XCTAssertEqual(cycles, 440, accuracy: 3)
    }
}

final class PickedFilesTests: XCTestCase {
    func testAPickedFileIsWrittenReadAndDeleted() throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("My backup \(UUID().uuidString).json")
        let document = PickedFiles.document(url)
        XCTAssertEqual(PickedFiles.url(document), url)
        let files = PickedDocumentFiles()
        try files.write(document: document, bytes: Data("{}".utf8).kotlinBytes)
        XCTAssertEqual(files.readText(document: document), "{}")
        try files.delete(document: document)
        XCTAssertNil(files.readText(document: document))
    }
}

final class PickedFoldersTests: XCTestCase {
    /// A folder on disk the test may use, deleted afterwards
    private var folder: URL!

    override func setUpWithError() throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("Folder \(UUID().uuidString)")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    }

    override func tearDownWithError() throws { try FileManager.default.removeItem(at: folder) }

    func testFilesAndFoldersMadeInAFolderAreListedAndRead() throws {
        let folders = PickedDocumentFolders()
        let picked = PickedFiles.document(folder)
        let made = try folders.createFolder(parent: picked, name: "Gig")
        let file = try folders.createFile(folder: made, name: "01 - Creep.txt", mimeType: "text/plain")
        try PickedDocumentFiles().write(document: file, bytes: Data("Am G".utf8).kotlinBytes)

        XCTAssertEqual(folders.name(folder: made), "Gig")
        XCTAssertEqual(try folders.list(folder: picked).map(\.isFolder), [true])
        let listed = try XCTUnwrap(try folders.list(folder: made).first)
        XCTAssertEqual(listed.name, "01 - Creep.txt")
        XCTAssertEqual(listed.size, 4)
        XCTAssertEqual(PickedDocumentFiles().readText(document: listed.document), "Am G")
        // what's in a picked folder can only be used through the folder's own access
        XCTAssertEqual(PickedFiles.scope(listed.document), folder)
    }

    func testANameThatsTakenGetsANumber() throws {
        let folders = PickedDocumentFolders()
        let picked = PickedFiles.document(folder)
        _ = try folders.createFolder(parent: picked, name: "Gig")
        XCTAssertEqual(folders.name(folder: try folders.createFolder(parent: picked, name: "Gig")), "Gig (2)")
    }

    func testAFileOnlyInICloudIsNamedAsItWillBe() {
        let placeholder = folder.appendingPathComponent(".Creep.txt.icloud")
        XCTAssertEqual(PickedDocumentFolders.withoutPlaceholder(placeholder).lastPathComponent, "Creep.txt")
    }

    func testAFolderThatIsGoneCantBeListed() {
        XCTAssertThrowsError(try PickedDocumentFolders().list(folder: PickedFiles.document(folder.appendingPathComponent("Gone"))))
    }
}

final class SignInLinkTests: XCTestCase {
    func testTheAccountScreenOpensInTheSettings() {
        let router = Router()
        router.selectedTab = .popular
        router.openAccount()
        XCTAssertTrue(router.showingSettings)
        XCTAssertEqual(router.settingsPath, [.account])
        XCTAssertEqual(router.selectedTab, .popular)
        XCTAssertNil(router.paths[.popular])
    }

    func testTheAccountScreenIsntOpenedTwice() {
        let router = Router()
        router.openAccount()
        router.openAccount()
        XCTAssertEqual(router.settingsPath, [.account])

        // or over the settings, when it's open on a tab (to sign in and rate a tab)
        let onATab = Router()
        onATab.push(.account)
        onATab.openAccount()
        XCTAssertFalse(onATab.showingSettings)
    }

    func testSigningInGoesBackToWhatItWasFor() {
        let router = Router()
        router.push(.tab(tabId: "a"))
        router.push(.signIn)
        XCTAssertTrue(router.isSigningIn)
        router.openAccount()
        XCTAssertFalse(router.showingSettings, "the account screen is already open")

        router.finishSignIn()
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "a")])
        XCTAssertEqual(router.signInNotice?.isError, false)
    }

    func testSigningInFromTheSettingsGoesBackToThem() {
        let router = Router()
        router.showingSettings = true
        router.push(.advancedSettings)
        router.push(.signIn)
        router.finishSignIn()
        XCTAssertTrue(router.showingSettings)
        XCTAssertEqual(router.settingsPath, [.advancedSettings])
    }

    func testTheAccountScreenStaysOpenAfterSigningIn() {
        let router = Router()
        router.openAccount()
        router.finishSignIn()
        XCTAssertEqual(router.settingsPath, [.account])
        XCTAssertNil(router.signInNotice)
    }

    func testADeletedTabsScreenClosesWhereverItIsOpen() {
        let router = Router()
        router.push(.search(query: "a"))
        router.push(.tab(tabId: "a"))
        router.selectedTab = .popular
        router.close(.tab(tabId: "a"))
        XCTAssertEqual(router.paths[.favorites], [.search(query: "a")])

        // beside a list
        router.setSplit(true)
        router.push(.tab(tabId: "a"))
        router.listHidden = true
        router.close(.tab(tabId: "a"))
        XCTAssertNil(router.detail(.popular))
        XCTAssertFalse(router.listHidden)
    }

    func testAFailureIsAnError() {
        let notice = SignInNotice(failure: "the link expired")
        XCTAssertTrue(notice.isError)
        XCTAssertTrue(notice.text.contains("the link expired"))
    }
}
