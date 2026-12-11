// The device services the shared Kotlin code uses: the microphone (`MicrophoneBridge`, behind
// `BridgedAudioInput`), the speaker (`AudioOutput`), files the user picks (`DocumentFiles`) and PDF export
// (`TabPdfWriter`). Swift implements these Kotlin interfaces directly where they have no `suspend` functions or
// `Flow`s; the microphone's stream of windows is built in Kotlin from the samples this sends.
import AVFoundation
import Foundation
import Shared
import SharedStubs
import UIKit

/// The microphone with `AVAudioEngine`, in measurement mode (no voice processing, so the tuner and chord
/// following hear the instrument as it is). The screens ask for permission before listening.
final class MicrophoneService: NSObject, Shared.MicrophoneBridge {
    private let engine = AVAudioEngine()
    private let lock = NSLock()
    private var running = false

    var sampleRate: Int32 {
        let rate = AVAudioSession.sharedInstance().sampleRate
        return Int32(rate > 0 ? rate : 48_000)
    }

    func start(listener: any Shared.AudioSamplesListener) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard !running else { return true }
        guard AVAudioApplication.shared.recordPermission == .granted else { return false }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetoothA2DP])
            try session.setActive(true)
            let input = engine.inputNode
            let format = input.outputFormat(forBus: 0)
            input.installTap(onBus: 0, bufferSize: 2048, format: format) { buffer, _ in
                guard let channel = buffer.floatChannelData?[0] else { return }
                let count = Int(buffer.frameLength)
                let samples = KotlinFloatArray(size: Int32(count))
                for index in 0..<count { samples.set(index: Int32(index), value: channel[index]) }
                listener.onSamples(samples: samples)
            }
            engine.prepare()
            try engine.start()
            running = true
            return true
        } catch {
            engine.inputNode.removeTap(onBus: 0)
            listener.onError(message: error.localizedDescription)
            return false
        }
    }

    func stop() {
        lock.lock()
        defer { lock.unlock() }
        guard running else { return }
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        running = false
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}

/// The speaker, for the tuner's reference tones
final class SpeakerOutput: NSObject, Shared.AudioOutput {
    private let engine = AVAudioEngine()
    private let player = AVAudioPlayerNode()
    private var attached = false

    func play(samples: KotlinFloatArray, sampleRate: Int32) {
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
        player.stop()
    }
}

/// Files the user picked with `fileImporter` / `fileExporter`, named by their file URL (`URL.absoluteString`)
final class PickedDocumentFiles: NSObject, Shared.DocumentFiles {
    func readText(document: String) -> String? {
        guard let url = URL(string: document) else { return nil }
        return Self.accessing(url) { try? String(contentsOf: url, encoding: .utf8) }
    }

    func write(document: String, bytes: KotlinByteArray) {
        guard let url = URL(string: document) else { return }
        let data = bytes.data
        Self.accessing(url) { try? data.write(to: url, options: .atomic) }
    }

    func delete(document: String) {
        guard let url = URL(string: document) else { return }
        Self.accessing(url) { try? FileManager.default.removeItem(at: url) }
    }

    /// Picked files outside the app's container can only be used inside a security-scoped access
    private static func accessing<T>(_ url: URL, _ work: () -> T) -> T {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        return work()
    }
}

/// PDF export: the tab's content laid out by `UIKitTabPdfRenderer`
final class IosTabPdfWriter: NSObject, Shared.TabPdfWriter {
    func write(title: String, transposedContent: String, notation: Shared.ChordNotation) -> KotlinByteArray {
        let blocks = Shared.TabContent(content: transposedContent, notation: notation).contentBlocks.map(SharedStubs.TabContentBlock.init)
        return UIKitTabPdfRenderer().pdf(title: title, artist: "", content: blocks).kotlinBytes
    }
}

/// Feedback as an email to support, for the edition without Sentry (`TabsLiteFoss`). Its screens send
/// feedback by email themselves (`SupportEmail`), so this only opens Mail if something sends feedback anyway.
final class EmailFeedbackSender: NSObject, Shared.FeedbackSender {
    func send(feedback: Shared.UserFeedback, screenshot: (any Shared.Screenshot)?) {
        let message = feedback.message
        DispatchQueue.main.async {
            if let url = SupportEmail.url(subject: "Tabs Lite feedback", message: message) { UIApplication.shared.open(url) }
        }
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
