import AVFAudio
import MediaPlayer
import SwiftUI

/// Tells presses of the volume buttons apart from the app putting the volume back after each one.
struct VolumePressReader {
    /// How far one press moves iOS's volume, which goes from 0 to 1
    private static let step: Float = 1 / 16
    /// The least time between two presses that both count, in seconds; a held button repeats faster
    private static let shortestInterval: TimeInterval = 0.12
    /// The volume to go back to after each press: the user's, but a step from the ends, where a press wouldn't change it
    let baseline: Float
    /// When the last press that counted was, or nil before the first
    private var lastPress: TimeInterval?

    init(volume: Float) { baseline = min(max(volume, Self.step), 1 - Self.step) }

    /// True if the volume becoming `volume` at `time` was a press of volume up, false of volume down, nil of neither
    mutating func press(volume: Float, at time: TimeInterval) -> Bool? {
        guard abs(volume - baseline) > Self.step / 4 else { return nil }
        if let lastPress, time - lastPress < Self.shortestInterval { return nil }
        lastPress = time
        return volume > baseline
    }
}

/// While it's in a screen, the volume buttons call `onPress` instead of changing the volume. iOS has no API for
/// this: it watches the volume, puts it back after each press, and hides the volume indicator.
struct VolumeButtons: UIViewRepresentable {
    /// Volume up (true) or down was pressed, or is still held
    let onPress: (Bool) -> Void
    /// The presses have stopped for a moment, or this left the screen after one
    let onSettled: () -> Void

    func makeUIView(context: Context) -> ButtonsView { ButtonsView() }

    func updateUIView(_ view: ButtonsView, context: Context) {
        view.onPress = onPress
        view.onSettled = onSettled
    }

    static func dismantleUIView(_ view: ButtonsView, coordinator: ()) { view.stop() }

    /// Holds the system volume slider, which is the only way for an app to set the volume
    final class ButtonsView: UIView {
        /// As `VolumeButtons.onPress`
        var onPress: ((Bool) -> Void)?
        /// As `VolumeButtons.onSettled`
        var onSettled: (() -> Void)?
        /// The system's slider; iOS only leaves out its own volume indicator while this is in the window and not hidden
        private let volumeView = MPVolumeView(frame: CGRect(x: 0, y: 0, width: 100, height: 20))
        private let session = AVAudioSession.sharedInstance()
        private var running = false
        private var reader: VolumePressReader?
        /// The volume before this started, put back when it stops
        private var userVolume: Float = 0
        /// The outputs `userVolume` is for, since headphones and the speaker each have their own volume
        private var outputs: [String] = []
        private var observation: NSKeyValueObservation?
        private var settling: DispatchWorkItem?

        override init(frame: CGRect) {
            super.init(frame: frame)
            isUserInteractionEnabled = false
            accessibilityElementsHidden = true
            clipsToBounds = true
            volumeView.alpha = 0.001
            addSubview(volumeView)
        }

        required init?(coder: NSCoder) { fatalError("Not made from a storyboard") }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if window != nil { start() }
        }

        private func start() {
            guard !running else { return }
            running = true
            // activating can take a while, which would hold up the scrolling
            DispatchQueue.global(qos: .userInitiated).async { [weak self, session] in
                // iOS only reports volume changes to an active session; ambient leaves the user's music playing
                try? session.setCategory(.ambient, options: [.mixWithOthers])
                try? session.setActive(true)
                DispatchQueue.main.async { self?.watch() }
            }
        }

        private func watch() {
            guard running else { return }
            useCurrentVolume()
            observation = session.observe(\.outputVolume) { [weak self] _, _ in
                DispatchQueue.main.async { self?.volumeChanged() }
            }
        }

        private var currentOutputs: [String] { session.currentRoute.outputs.map(\.uid) }

        private func useCurrentVolume() {
            userVolume = session.outputVolume
            outputs = currentOutputs
            let reader = VolumePressReader(volume: userVolume)
            self.reader = reader
            if reader.baseline != userVolume { setVolume(reader.baseline) }
        }

        private func volumeChanged() {
            guard running else { return }
            // plugging in headphones changes the volume too, and the speaker's could be far too loud in them
            guard currentOutputs == outputs else { return useCurrentVolume() }
            let volume = session.outputVolume
            let faster = reader?.press(volume: volume, at: CACurrentMediaTime())
            if let baseline = reader?.baseline, volume != baseline { setVolume(baseline) }
            guard let faster else { return }
            onPress?(faster)
            settling?.cancel()
            let settle = DispatchWorkItem { [weak self] in
                self?.settling = nil
                self?.onSettled?()
            }
            settling = settle
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5, execute: settle)
        }

        private var slider: UISlider? { volumeView.subviews.lazy.compactMap { $0 as? UISlider }.first }

        private func setVolume(_ volume: Float) {
            // the slider follows a press a moment later, and setting the value it still has would do nothing
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) { [weak self] in
                guard let self, running, currentOutputs == outputs else { return }
                slider?.value = volume
            }
        }

        /// Gives the buttons back to the volume, and puts it back to what it was
        func stop() {
            guard running else { return }
            running = false
            observation = nil
            // the session stays active, since the tuner may have started using it by now
            if reader != nil, currentOutputs == outputs { slider?.value = userVolume }
            if let settling {
                settling.cancel()
                self.settling = nil
                onSettled?()
            }
        }
    }
}
