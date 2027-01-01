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
            // mixing, as iOS otherwise stops other apps' music, which people play along to
            try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetoothA2DP, .mixWithOthers])
            // iOS mutes vibrations while recording otherwise, like the tuner's when a string comes in tune
            try? session.setAllowHapticsAndSystemSoundsDuringRecording(true)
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
/// it starts recording again, with the samples still at the rate it started with; if it can't, it tells the listener,
/// so the screen doesn't wait for samples that will never come.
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
    /// The rate of the samples the listener gets, once started. Another input may record at another rate, but the shared code
    /// only reads this when recording starts.
    private var recordingRate: Double = 0
    private var observers: [NSObjectProtocol] = []

    private enum MicrophoneError: LocalizedError {
        case noInput
        case cantResample

        var errorDescription: String? {
            switch self {
            case .noInput: "No microphone is available"
            case .cantResample: "The microphone's sample rate can't be converted"
            }
        }
    }

    /// The rate of the samples, which the shared code reads once recording has started (`AudioInput.sampleRate`)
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
    /// is at the time, at `recordingRate` if that's known. Call with the lock held.
    private func startEngine() throws {
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        // installTap raises an Objective-C exception, which Swift can't catch, for a format with no channels or
        // no sample rate (no microphone, or the input went away)
        guard format.sampleRate > 0, format.channelCount > 0 else { throw MicrophoneError.noInput }
        let resampler: Resampler?
        if recordingRate > 0, recordingRate != format.sampleRate {
            guard let made = Resampler(from: format.sampleRate, to: recordingRate) else { throw MicrophoneError.cantResample }
            resampler = made
        } else {
            resampler = nil
        }
        input.installTap(onBus: 0, bufferSize: 2048, format: format) { [weak self] buffer, _ in
            guard let listener = self?.listener, let channel = buffer.floatChannelData?[0] else { return }
            let recorded = UnsafeBufferPointer(start: channel, count: Int(buffer.frameLength))
            let samples: KotlinFloatArray
            if let resampler {
                samples = resampler.resample(recorded).withUnsafeBufferPointer(Self.kotlinSamples)
            } else {
                samples = Self.kotlinSamples(recorded)
            }
            listener.onSamples(samples: samples)
        }
        if recordingRate == 0 { recordingRate = format.sampleRate }
        engine.prepare()
        do {
            try engine.start()
        } catch {
            input.removeTap(onBus: 0)
            throw error
        }
    }

    /// A copy of `samples` for Kotlin
    private static func kotlinSamples(_ samples: UnsafeBufferPointer<Float>) -> KotlinFloatArray {
        let copy = KotlinFloatArray(size: Int32(samples.count))
        for index in 0..<samples.count { copy.set(index: Int32(index), value: samples[index]) }
        return copy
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

    /// Record again after the engine stopped, from the input there is now, or tell the listener it can't
    private func restart(reactivate: Bool) {
        lock.lock()
        guard running, let listener else {
            lock.unlock()
            return
        }
        do {
            engine.stop()
            engine.inputNode.removeTap(onBus: 0)
            if reactivate { try AVAudioSession.sharedInstance().setActive(true) }
            try startEngine()
            lock.unlock()
        } catch {
            tearDown()
            lock.unlock()
            listener.onError(message: error.localizedDescription)
        }
    }
}

/// Changes the sample rate of mono samples that arrive in chunks, without a gap between them. Not thread-safe.
final class Resampler {
    private let input: AVAudioFormat
    private let output: AVAudioFormat
    private let converter: AVAudioConverter

    /// From one sample rate to another, in Hz; nil if iOS can't convert between them
    init?(from inputRate: Double, to outputRate: Double) {
        guard let input = AVAudioFormat(standardFormatWithSampleRate: inputRate, channels: 1),
              let output = AVAudioFormat(standardFormatWithSampleRate: outputRate, channels: 1),
              let converter = AVAudioConverter(from: input, to: output) else { return nil }
        self.input = input
        self.output = output
        self.converter = converter
    }

    /// The next chunk at the output's rate. The converter keeps the last few samples for the chunk after it.
    func resample(_ samples: UnsafeBufferPointer<Float>) -> [Float] {
        let capacity = AVAudioFrameCount(Double(samples.count) * output.sampleRate / input.sampleRate) + 64
        guard let first = samples.baseAddress,
              let source = AVAudioPCMBuffer(pcmFormat: input, frameCapacity: AVAudioFrameCount(samples.count)),
              let result = AVAudioPCMBuffer(pcmFormat: output, frameCapacity: capacity) else { return [] }
        source.frameLength = AVAudioFrameCount(samples.count)
        source.floatChannelData?[0].update(from: first, count: samples.count)
        var given = false
        converter.convert(to: result, error: nil) { _, status in
            // not the end of the stream, which would stop it taking the next chunk
            status.pointee = given ? .noDataNow : .haveData
            defer { given = true }
            return given ? nil : source
        }
        guard let converted = result.floatChannelData?[0] else { return [] }
        return Array(UnsafeBufferPointer(start: converted, count: Int(result.frameLength)))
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
    /// The picked folder each file or folder in it was found through, by the file's document
    private static var pickedFolders: [String: URL] = [:]

    /// Remember `url`, and name it for Kotlin
    static func document(_ url: URL) -> String {
        let document = url.absoluteString
        lock.withLock { urls[document] = url }
        return document
    }

    /// Remember `url`, in the folder named `folder`, and name it for Kotlin
    static func document(_ url: URL, in folder: String) -> String {
        let picked = scope(folder)
        let document = document(url)
        lock.withLock { pickedFolders[document] = picked }
        return document
    }

    /// The URL whose security scope `document` is used in: the picked folder it's in, or else its own
    static func scope(_ document: String) -> URL? {
        lock.withLock { pickedFolders[document] } ?? url(document)
    }

    /// Work with `document` inside its security scope, without which picked files outside the app's container can't be used
    static func accessing<T>(_ document: String, _ work: (URL) throws -> T) throws -> T {
        guard let url = url(document), let scope = scope(document) else { throw CocoaError(.fileNoSuchFile) }
        let scoped = scope.startAccessingSecurityScopedResource()
        defer { if scoped { scope.stopAccessingSecurityScopedResource() } }
        return try work(url)
    }

    /// The URL the picker returned for `document`
    static func url(_ document: String) -> URL? {
        lock.withLock { urls[document] } ?? URL(string: document)
    }
}

/// Files the user picked with `fileImporter` / `fileExporter`, named by `PickedFiles.document`
final class PickedDocumentFiles: NSObject, Shared.DocumentFiles {
    func readText(document: String) -> String? {
        try? PickedFiles.accessing(document) { url in
            // coordinated, so a file that's only in iCloud is downloaded first
            var text: String?
            NSFileCoordinator().coordinate(readingItemAt: url, options: [], error: nil) { text = try? String(contentsOf: $0, encoding: .utf8) }
            return text
        }
    }

    /// Throws if it couldn't be written, which reaches Kotlin as an exception (`DocumentFiles.write` is `@Throws`), so
    /// the export says it failed
    func write(document: String, bytes: KotlinByteArray) throws {
        let data = bytes.data
        try PickedFiles.accessing(document) { try data.write(to: $0, options: .atomic) }
    }

    func delete(document: String) throws {
        try PickedFiles.accessing(document) { try FileManager.default.removeItem(at: $0) }
    }
}

/// Folders the user picked with `fileImporter`, named by `PickedFiles.document`
final class PickedDocumentFolders: NSObject, Shared.DocumentFolders {
    func name(folder: String) -> String? { PickedFiles.url(folder)?.lastPathComponent }

    func list(folder: String) throws -> [Shared.FolderItem] {
        try PickedFiles.accessing(folder) { url in
            try FileManager.default.contentsOfDirectory(at: url, includingPropertiesForKeys: [.isDirectoryKey, .fileSizeKey]).map { found in
                let child = Self.withoutPlaceholder(found)
                let values = try? found.resourceValues(forKeys: [.isDirectoryKey, .fileSizeKey])
                return Shared.FolderItem(
                    document: PickedFiles.document(child, in: folder),
                    name: child.lastPathComponent,
                    isFolder: values?.isDirectory ?? false,
                    size: Int64(values?.fileSize ?? 0)
                )
            }
        }
    }

    func createFolder(parent: String, name: String) throws -> String {
        try PickedFiles.accessing(parent) { url in
            let folder = Self.unused(name, in: url)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: false)
            return PickedFiles.document(folder, in: parent)
        }
    }

    func createFile(folder: String, name: String, mimeType: String) throws -> String {
        try PickedFiles.accessing(folder) { url in
            let file = Self.unused(name, in: url)
            try Data().write(to: file, options: .withoutOverwriting)
            return PickedFiles.document(file, in: folder)
        }
    }

    /// The file a placeholder (`.Song.txt.icloud`) stands for until iCloud downloads it, or `url` itself
    static func withoutPlaceholder(_ url: URL) -> URL {
        let name = url.lastPathComponent
        guard name.hasPrefix("."), name.hasSuffix(".icloud") else { return url }
        return url.deletingLastPathComponent().appendingPathComponent(String(name.dropFirst().dropLast(".icloud".count)))
    }

    /// `name` in `folder`, with a number before the extension if something there has that name
    private static func unused(_ name: String, in folder: URL) -> URL {
        let base = (name as NSString).deletingPathExtension
        let pathExtension = (name as NSString).pathExtension
        var url = folder.appendingPathComponent(name)
        var number = 2
        while FileManager.default.fileExists(atPath: url.path) {
            url = folder.appendingPathComponent(pathExtension.isEmpty ? "\(base) (\(number))" : "\(base) (\(number)).\(pathExtension)")
            number += 1
        }
        return url
    }
}

/// PDF export: the tab's content laid out by `UIKitTabPdfRenderer`
final class IosTabPdfWriter: NSObject, Shared.TabPdfWriter {
    func write(title: String, transposedContent: String, notation: Shared.ChordNotation) -> KotlinByteArray {
        // nothing in a PDF can be tapped to see what a simplified chord stands for, so it gets no originals
        let blocks = Shared.TabContent(content: transposedContent, notation: notation, originals: []).contentBlocks.map(SharedStubs.TabContentBlock.init)
        // the title already names the artist ("Song - Artist", from TabViewModel.onExport)
        return UIKitTabPdfRenderer().pdf(title: title, artist: "", content: blocks, notation: notation.sameCase(in: SharedStubs.ChordNotation.self)).kotlinBytes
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
