/**
 * Microphone input (also Smart Scroll's) and reference tones for the tuner, with Web Audio. Audio is only analyzed in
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

/** Listeners using the microphone, or about to */
const capturing = new Set<object>();

/**
 * Tells iOS what the audio is for: by default the ring/silent switch mutes Web Audio, and a session
 * only for playback can't use the microphone. Other browsers don't have this.
 */
function updateAudioSession() {
  const session = (navigator as { audioSession?: { type: string } }).audioSession;
  if (session) session.type = capturing.size > 0 ? 'play-and-record' : playing ? 'playback' : 'auto';
}

/** Lets go of the audio once nothing is heard or played, so other apps' music can carry on. */
function releaseWhenIdle() {
  if (capturing.size > 0 || playing) return;
  void context?.suspend().catch(() => {});
  updateAudioSession();
}

/** How long the audio may take to start, in ms: without a tap, a browser can leave it waiting for one for good */
const START_TIMEOUT_MS = 3000;

/** Starts the audio, which may be new, let go of, or "interrupted" on iOS by a call or another app. Fails if it doesn't start. */
async function resume(ctx: AudioContext) {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const timeout = new Promise<never>((_, reject) => (timer = setTimeout(() => reject(new Error("The audio didn't start")), START_TIMEOUT_MS)));
  try {
    // even if it says it's running, since letting go of it may be under way
    await Promise.race([ctx.resume(), timeout]);
  } finally {
    clearTimeout(timer);
  }
}

export interface Listener {
  stop(): void;
}

/** How long the microphone may be silenced before it counts as taken away, in ms: some interruptions pass by themselves */
const INTERRUPTED_AFTER_MS = 1000;

/** The microphone, open until it's closed */
export interface Microphone {
  /** What it hears */
  source: MediaStreamAudioSourceNode;
  /** Turns it off, and lets go of the audio if nothing else uses it */
  close(): void;
}

/**
 * Opens the microphone, asking for permission the first time. `onInterrupted` is called once if a call, Siri or another app
 * takes it, after which nothing more is heard; it still has to be closed.
 */
export async function openMicrophone(onInterrupted: () => void = () => {}): Promise<Microphone> {
  const capture = {};
  capturing.add(capture);
  updateAudioSession(); // first, or iOS has the microphone opened by a session that can't record
  let stream: MediaStream | undefined;
  const release = () => {
    stream?.getTracks().forEach((t) => t.stop());
    capturing.delete(capture);
    updateAudioSession();
    releaseWhenIdle();
  };
  let ctx: AudioContext;
  let source: MediaStreamAudioSourceNode;
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      // processing meant for voice calls distorts pitch, so turn it off where the browser allows
      audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false },
    });
    ctx = audioContext();
    await resume(ctx);
    source = ctx.createMediaStreamSource(stream);
  } catch (e) {
    // the caller has nothing to close, so the microphone would stay on
    release();
    throw e;
  }

  const tracks = stream.getTracks();
  let check: number | undefined;
  const onChange = () => {
    window.clearTimeout(check);
    check = window.setTimeout(() => {
      if (ctx.state === 'running' && tracks.every((t) => t.readyState === 'live' && !t.muted)) return;
      unwatch();
      onInterrupted();
    }, INTERRUPTED_AFTER_MS);
  };
  const unwatch = () => {
    window.clearTimeout(check);
    ctx.removeEventListener('statechange', onChange);
    for (const t of tracks) for (const type of ['ended', 'mute']) t.removeEventListener(type, onChange);
  };
  ctx.addEventListener('statechange', onChange);
  for (const t of tracks) for (const type of ['ended', 'mute']) t.addEventListener(type, onChange);

  return {
    source,
    close() {
      unwatch(); // first, since letting go of the audio changes its state too
      source.disconnect();
      release();
    },
  };
}

/**
 * Start listening to the microphone and call `onFrame` with each detection, about every 21 ms. `onInterrupted` is as in
 * `openMicrophone`; the listener still has to be stopped.
 */
export async function listen(
  windowSize: number,
  onFrame: (result: PitchResult | null, timeMs: number) => void,
  onInterrupted?: () => void,
): Promise<Listener> {
  const { source, close } = await openMicrophone(onInterrupted);
  const { context: ctx } = source;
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
      close();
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
  const node = ctx.createBufferSource();
  playing = node;
  updateAudioSession();
  // refused during a call, for one, which leaves the tone silent as the phone wants it
  resume(ctx).catch(() => {});
  // a finger still holding a string doesn't count as a tap yet, so the first tone may have to wait until it lets go
  if (ctx.state !== 'running') window.addEventListener('touchend', () => playing === node && void resume(ctx).catch(() => {}), { once: true, capture: true });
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
  node.buffer = buffer;
  node.connect(ctx.destination);
  node.onended = () => {
    if (playing !== node) return; // another tone took over
    playing = null;
    releaseWhenIdle();
  };
  node.start();
}

export function stopTone(): void {
  try {
    playing?.stop();
  } catch {
    // already stopped
  }
  playing = null;
  releaseWhenIdle();
}
