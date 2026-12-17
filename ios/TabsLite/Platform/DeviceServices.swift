// The device services the shared Kotlin code uses: the microphone (`MicrophoneBridge`, behind
// `BridgedAudioInput`), the speaker (`AudioOutput`), files the user picks (`DocumentFiles`) and PDF export
// (`TabPdfWriter`). Swift implements these Kotlin interfaces directly where they have no `suspend` functions or
// `Flow`s; the microphone's stream of windows is built in Kotlin from the samples this sends.
import AVFoundation
import Foundation
import Shared
import SharedStubs
import UIKit

/// The app's one audio session, recording for as long as any `MicrophoneService` uses it. Deactivating it stops every
/// engine in the app, so a tab that stops following chords mustn't while the tuner (opened just before the tab closed,
/// or in another iPad window) listens.
final class RecordingSession {
    static let shared = RecordingSession(
        activate: {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetoothA2DP])
            try session.setActive(true)
        },
        deactivate: { try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation) }
    )

    private let lock = NSLock()
    private var users = 0
    private let activate: () throws -> Void
    private let deactivate: () -> Void

    init(activate: @escaping () throws -> Void, deactivate: @escaping () -> Void) {
        self.activate = activate
        self.deactivate = deactivate
    }

    /// Start using the session. Call `end` once for each `begin` that didn't throw.
    func begin() throws {
        try lock.withLock {
            do {
                try activate()
                users += 1
            } catch {
                if users == 0 { deactivate() }
                throw error
            }
        }
    }

    /// Stop using the session, which lets go of it if nobody else does
    func end() {
        lock.withLock {
            guard users > 0 else { return }
            users -= 1
            if users == 0 { deactivate() }
        }
    }
}

/// The microphone with `AVAudioEngine`, in measurement mode (no voice processing, so the tuner and chord
/// following hear the instrument as it is). The screens ask for permission before listening.
///
/// After an interruption (a call, Siri) or a change of audio route (headphones plugged in), which stop the engine,
/// it starts recording again; if it can't, it tells the listener, so the screen doesn't wait for samples that
/// will never come.
final class MicrophoneService: NSObject, Shared.MicrophoneBridge {
    private let engine = AVAudioEngine()
    private let lock = NSLock()
    private var running = false
    /// Who gets the samples: read by the tap on the audio thread, so it has its own lock, which `lock` holders may
    /// take (never the other way around)
    private let listenerLock = NSLock()
    private var _listener: (any Shared.AudioSamplesListener)?
    private var listener: (any Shared.AudioSamplesListener)? {
        get { listenerLock.withLock { _listener } }
        set { listenerLock.withLock { _listener = newValue } }
    }
    /// The rate the tap records at, once started
    private var recordingRate: Double = 0
    private var observers: [NSObjectProtocol] = []

    private enum MicrophoneError: LocalizedError {
        case noInput
        case sampleRateChanged

        var errorDescription: String? {
            switch self {
            case .noInput: "No microphone is available"
            case .sampleRateChanged: "The microphone's sample rate changed"
            }
        }
    }

    /// The rate of the tap's format, which the shared code reads once recording has started (`AudioInput.sampleRate`)
    var sampleRate: Int32 {
        lock.lock()
        defer { lock.unlock() }
        if recordingRate > 0 { return Int32(recordingRate) }
        let rate = AVAudioSession.sharedInstance().sampleRate
        return Int32(rate > 0 ? rate : 48_000)
    }

    func start(listener: any Shared.AudioSamplesListener) -> Bool {
        lock.lock()
        guard !running else {
            // a new collector started before the last one's stop: it takes over the recording (`MicrophoneBridge.start`)
            self.listener = listener
            lock.unlock()
            return true
        }
        guard AVAudioApplication.shared.recordPermission == .granted else {
            lock.unlock()
            return false
        }
        var usesSession = false
        do {
            try RecordingSession.shared.begin()
            usesSession = true
            self.listener = listener
            try startEngine()
            running = true
            observeInterruptions()
            lock.unlock()
            return true
        } catch {
            engine.stop()
            self.listener = nil
            recordingRate = 0
            if usesSession { RecordingSession.shared.end() }
            lock.unlock()
            listener.onError(message: error.localizedDescription)
            return false
        }
    }

    func stop(listener: any Shared.AudioSamplesListener) {
        lock.lock()
        defer { lock.unlock() }
        // a listener another one replaced has nothing left to stop
        guard (listener as AnyObject) === (self.listener as AnyObject?) else { return }
        tearDown()
    }

    /// Install the tap with the input's current format and start the engine, sending samples to whoever `listener`
    /// is at the time. Call with the lock held.
    private func startEngine() throws {
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        // installTap raises an Objective-C exception, which Swift can't catch, for a format with no channels or
        // no sample rate (no microphone, or the input went away)
        guard format.sampleRate > 0, format.channelCount > 0 else { throw MicrophoneError.noInput }
        input.installTap(onBus: 0, bufferSize: 2048, format: format) { [weak self] buffer, _ in
            guard let listener = self?.listener, let channel = buffer.floatChannelData?[0] else { return }
            let count = Int(buffer.frameLength)
            let samples = KotlinFloatArray(size: Int32(count))
            for index in 0..<count { samples.set(index: Int32(index), value: channel[index]) }
            listener.onSamples(samples: samples)
        }
        recordingRate = format.sampleRate
        engine.prepare()
        do {
            try engine.start()
        } catch {
            input.removeTap(onBus: 0)
            throw error
        }
    }

    /// Stop recording and let go of the session. Call with the lock held.
    private func tearDown() {
        guard running else { return }
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
        observers = []
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        running = false
        listener = nil
        recordingRate = 0
        RecordingSession.shared.end()
    }

    private func observeInterruptions() {
        let center = NotificationCenter.default
        observers = [
            center.addObserver(forName: AVAudioSession.interruptionNotification, object: AVAudioSession.sharedInstance(), queue: nil) { [weak self] note in
                let type = (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt).flatMap { AVAudioSession.InterruptionType(rawValue: $0) }
                // the system stops the engine when the interruption begins; start again when it ends
                if type == .ended { self?.restart(reactivate: true) }
            },
            center.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: nil) { [weak self] _ in
                // the engine stopped because the input or output changed: record from the new input
                self?.restart(reactivate: false)
            },
        ]
    }

    /// Record again after the engine stopped, with the input's new format, or tell the listener it can't
    private func restart(reactivate: Bool) {
        lock.lock()
        guard running, let listener else {
            lock.unlock()
            return
        }
        let previousRate = recordingRate
        do {
            engine.stop()
            engine.inputNode.removeTap(onBus: 0)
            if reactivate { try AVAudioSession.sharedInstance().setActive(true) }
            try startEngine()
            // the shared code analyzes samples at the rate it read when recording started
            if previousRate > 0 && recordingRate != previousRate { throw MicrophoneError.sampleRateChanged }
            lock.unlock()
        } catch {
            tearDown()
            lock.unlock()
            listener.onError(message: error.localizedDescription)
        }
    }
}

/// The speaker, for the tuner's reference tones. The shared code plays tones off the main thread and may stop them
/// on it, and `AVAudioEngine` isn't thread-safe, so every call holds `lock`.
final class SpeakerOutput: NSObject, Shared.AudioOutput {
    private let lock = NSLock()
    private let engine = AVAudioEngine()
    private let player = AVAudioPlayerNode()
    private var attached = false

    func play(samples: KotlinFloatArray, sampleRate: Int32) {
        lock.lock()
        defer { lock.unlock() }
        guard let format = AVAudioFormat(standardFormatWithSampleRate: Double(sampleRate), channels: 1),
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(samples.size)),
              let channel = buffer.floatChannelData?[0] else { return }
        buffer.frameLength = AVAudioFrameCount(samples.size)
        for index in 0..<Int(samples.size) { channel[index] = samples.get(index: Int32(index)) }
        do {
            let session = AVAudioSession.sharedInstance()
            if session.category != .playAndRecord { try session.setCategory(.playback, options: [.mixWithOthers]) }
            try session.setActive(true)
            if !attached {
                engine.attach(player)
                attached = true
            }
            engine.disconnectNodeOutput(player)
            engine.connect(player, to: engine.mainMixerNode, format: format)
            if !engine.isRunning { try engine.start() }
            player.stop()
            player.scheduleBuffer(buffer, at: nil, options: .interrupts)
            player.play()
        } catch {
            NSLog("SpeakerOutput: couldn't play the tone: %@", error.localizedDescription)
        }
    }

    func stop() {
        lock.lock()
        defer { lock.unlock() }
        player.stop()
    }
}

/// The files the user picked, by the name the shared Kotlin code knows them by (a document in `DocumentFiles`). The
/// right to open a file outside the app's container belongs to the `URL` the picker returned: one made again from its
/// text doesn't have it (on a device; the simulator doesn't check).
enum PickedFiles {
    private static let lock = NSLock()
    private static var urls: [String: URL] = [:]

    /// Remember `url`, and name it for Kotlin
    static func document(_ url: URL) -> String {
        let document = url.absoluteString
        lock.withLock { urls[document] = url }
        return document
    }

    /// The URL the picker returned for `document`
    static func url(_ document: String) -> URL? {
        lock.withLock { urls[document] } ?? URL(string: document)
    }
}

/// Files the user picked with `fileImporter` / `fileExporter`, named by `PickedFiles.document`
final class PickedDocumentFiles: NSObject, Shared.DocumentFiles {
    func readText(document: String) -> String? {
        guard let url = PickedFiles.url(document) else { return nil }
        return Self.accessing(url) { try? String(contentsOf: url, encoding: .utf8) }
    }

    /// Throws if it couldn't be written, which reaches Kotlin as an exception (`DocumentFiles.write` is `@Throws`), so
    /// the export says it failed
    func write(document: String, bytes: KotlinByteArray) throws {
        let url = try Self.url(document)
        let data = bytes.data
        try Self.accessing(url) { try data.write(to: url, options: .atomic) }
    }

    func delete(document: String) throws {
        let url = try Self.url(document)
        try Self.accessing(url) { try FileManager.default.removeItem(at: url) }
    }

    private static func url(_ document: String) throws -> URL {
        guard let url = PickedFiles.url(document) else { throw CocoaError(.fileNoSuchFile) }
        return url
    }

    /// Picked files outside the app's container can only be used inside a security-scoped access
    private static func accessing<T>(_ url: URL, _ work: () throws -> T) rethrows -> T {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        return try work()
    }
}

/// PDF export: the tab's content laid out by `UIKitTabPdfRenderer`
final class IosTabPdfWriter: NSObject, Shared.TabPdfWriter {
    func write(title: String, transposedContent: String, notation: Shared.ChordNotation) -> KotlinByteArray {
        let blocks = Shared.TabContent(content: transposedContent, notation: notation).contentBlocks.map(SharedStubs.TabContentBlock.init)
        // the title already names the artist ("Song - Artist", from TabViewModel.onExport)
        return UIKitTabPdfRenderer().pdf(title: title, artist: "", content: blocks, notation: notation.sameCase(in: SharedStubs.ChordNotation.self)).kotlinBytes
    }
}

/// Feedback as an email to support, for the edition without Sentry (`TabsLiteFoss`). Its screens send
/// feedback by email themselves (`SupportEmail`), so this only opens Mail if something sends feedback anyway.
final class EmailFeedbackSender: NSObject, Shared.FeedbackSender {
    func send(feedback: Shared.UserFeedback, screenshot: (any Shared.Screenshot)?) -> Bool {
        let message = feedback.message
        guard let url = SupportEmail.url(subject: "Tabs Lite feedback", message: message) else { return false }
        DispatchQueue.main.async { UIApplication.shared.open(url) }
        return true
    }
}

extension KotlinByteArray {
    var data: Data {
        var data = Data(count: Int(size))
        for index in 0..<Int(size) { data[index] = UInt8(bitPattern: get(index: Int32(index))) }
        return data
    }
}

extension Data {
    var kotlinBytes: KotlinByteArray {
        let bytes = KotlinByteArray(size: Int32(count))
        for (index, byte) in enumerated() { bytes.set(index: Int32(index), value: Int8(bitPattern: byte)) }
        return bytes
    }
}
