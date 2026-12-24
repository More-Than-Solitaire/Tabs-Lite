/**
 * Microphone input and reference tones for the tuner, with Web Audio. Audio is only analyzed in
 * memory; nothing is recorded or sent anywhere.
 */
import { PitchDetector, type PitchResult } from '../model/pitch';

/** New samples between analyses; the same hop the app uses. */
const HOP_SIZE = 1024;

let context: AudioContext | null = null;

function audioContext(): AudioContext {
  if (!context || context.state === 'closed') context = new AudioContext();
  return context;
}

export interface Listener {
  stop(): void;
}

/**
 * Start listening to the microphone and call `onFrame` with each detection, about every 21 ms.
 * Asks for microphone permission the first time.
 */
export async function listen(windowSize: number, onFrame: (result: PitchResult | null, timeMs: number) => void): Promise<Listener> {
  const stream = await navigator.mediaDevices.getUserMedia({
    // processing meant for voice calls distorts pitch, so turn it off where the browser allows
    audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false },
  });
  const release = () => stream.getTracks().forEach((t) => t.stop());
  const ctx = audioContext();
  let source: MediaStreamAudioSourceNode;
  try {
    if (ctx.state === 'suspended') await ctx.resume();
    source = ctx.createMediaStreamSource(stream);
  } catch (e) {
    // the caller has nothing to stop, so the microphone would stay on
    release();
    throw e;
  }
  const analyser = ctx.createAnalyser();
  analyser.fftSize = windowSize;
  source.connect(analyser);

  const detector = new PitchDetector(ctx.sampleRate, windowSize);
  const buffer = new Float32Array(windowSize);
  const intervalMs = (HOP_SIZE / ctx.sampleRate) * 1000;
  const timer = window.setInterval(() => {
    analyser.getFloatTimeDomainData(buffer);
    onFrame(detector.detect(buffer), performance.now());
  }, intervalMs);

  return {
    stop() {
      window.clearInterval(timer);
      source.disconnect();
      release();
    },
  };
}

const TONE_DURATION_MS = 2500;
const TONE_GAIN = 0.45;
const HARMONIC_AMPLITUDES = [1.0, 0.6, 0.4, 0.25, 0.18, 0.12, 0.08, 0.05];
export const TONE_IGNORE_MS = 2600;

let playing: AudioBufferSourceNode | null = null;

/**
 * Play a short plucked-string tone at an exact frequency, built from decaying harmonics like the
 * app's ReferenceTonePlayer.
 */
export function playTone(hz: number): void {
  stopTone();
  const ctx = audioContext();
  void ctx.resume();
  const rate = ctx.sampleRate;
  const count = Math.floor((rate * TONE_DURATION_MS) / 1000);
  const buffer = ctx.createBuffer(1, count, rate);
  const out = buffer.getChannelData(0);
  HARMONIC_AMPLITUDES.forEach((amplitude, h) => {
    const f = hz * (h + 1);
    if (f >= rate / 2) return;
    const decay = (1.2 + (h + 1) * 0.9) / rate; // higher harmonics fade faster
    const step = (2 * Math.PI * f) / rate;
    for (let i = 0; i < count; i++) out[i] += amplitude * Math.exp(-decay * i) * Math.sin(step * i);
  });
  const attack = (rate * 5) / 1000;
  const release = (rate * 80) / 1000;
  for (let i = 0; i < count; i++) {
    out[i] *= Math.min(1, i / attack) * Math.min(1, (count - i) / release) * TONE_GAIN;
  }
  const node = ctx.createBufferSource();
  node.buffer = buffer;
  node.connect(ctx.destination);
  node.start();
  playing = node;
}

export function stopTone(): void {
  try {
    playing?.stop();
  } catch {
    // already stopped
  }
  playing = null;
}
