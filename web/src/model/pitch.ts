/**
 * Pitch detection and tracking for the tuner. Port of the app's `audio/Fft.kt`,
 * `PitchDetector.kt` and `PitchTracker.kt`; keep both in step. No DOM or Web Audio here, so it's
 * unit tested in Node.
 */
import { DEFAULT_A4_HZ, frequency, midiFromFrequency, type TunerMode } from './tuner';

/** In-place iterative radix-2 complex FFT for a fixed power-of-two size. */
export class Fft {
  private readonly cosTable: Float64Array;
  private readonly sinTable: Float64Array;
  private readonly bitReversed: Uint32Array;

  constructor(readonly size: number) {
    if (size < 2 || (size & (size - 1)) !== 0) throw new Error('FFT size must be a power of two');
    this.cosTable = new Float64Array(size / 2);
    this.sinTable = new Float64Array(size / 2);
    for (let i = 0; i < size / 2; i++) {
      this.cosTable[i] = Math.cos((2 * Math.PI * i) / size);
      this.sinTable[i] = Math.sin((2 * Math.PI * i) / size);
    }
    const bits = Math.log2(size);
    this.bitReversed = new Uint32Array(size);
    for (let i = 0; i < size; i++) {
      let r = 0;
      for (let b = 0; b < bits; b++) if (i & (1 << b)) r |= 1 << (bits - 1 - b);
      this.bitReversed[i] = r;
    }
  }

  /** Transform in place. The inverse is scaled by 1/size, so forward then inverse round-trips. */
  transform(re: Float64Array, im: Float64Array, inverse = false): void {
    const n = this.size;
    for (let i = 0; i < n; i++) {
      const j = this.bitReversed[i];
      if (j > i) {
        let tmp = re[i];
        re[i] = re[j];
        re[j] = tmp;
        tmp = im[i];
        im[i] = im[j];
        im[j] = tmp;
      }
    }
    const sign = inverse ? 1 : -1;
    for (let half = 1; half < n; half *= 2) {
      const step = n / (half * 2);
      for (let start = 0; start < n; start += half * 2) {
        let k = 0;
        for (let offset = 0; offset < half; offset++) {
          const wr = this.cosTable[k];
          const wi = sign * this.sinTable[k];
          const a = start + offset;
          const b = a + half;
          const tr = re[b] * wr - im[b] * wi;
          const ti = re[b] * wi + im[b] * wr;
          re[b] = re[a] - tr;
          im[b] = im[a] - ti;
          re[a] += tr;
          im[a] += ti;
          k += step;
        }
      }
    }
    if (inverse) {
      for (let i = 0; i < n; i++) {
        re[i] /= n;
        im[i] /= n;
      }
    }
  }
}

export interface PitchResult {
  hz: number;
  /** How periodic the signal is, from 0 (noise) to 1 (a pure tone) */
  clarity: number;
  rms: number;
}

/** About -54 dBFS. Quieter blocks are treated as silence. */
export const DEFAULT_MIN_RMS = 0.002;
const PEAK_THRESHOLD = 0.9;

/**
 * Detects the fundamental frequency of a block of audio with the McLeod Pitch Method, using an
 * FFT-based autocorrelation. Not reentrant: buffers are reused between calls.
 */
export class PitchDetector {
  private readonly fft: Fft;
  private readonly re: Float64Array;
  private readonly im: Float64Array;
  private readonly nsdf: Float64Array;
  private readonly window: Float64Array;

  constructor(
    readonly sampleRate: number,
    readonly windowSize: number,
    private readonly minHz = 25,
    private readonly maxHz = 2100,
    private readonly minRms = DEFAULT_MIN_RMS,
  ) {
    this.fft = new Fft(windowSize * 2);
    this.re = new Float64Array(windowSize * 2);
    this.im = new Float64Array(windowSize * 2);
    this.nsdf = new Float64Array(windowSize / 2);
    this.window = new Float64Array(windowSize);
  }

  /** The pitch of the `windowSize` samples starting at `offset`, or null if silent or unclear. */
  detect(samples: ArrayLike<number>, offset = 0): PitchResult | null {
    const { windowSize, window, re, im, nsdf, sampleRate } = this;
    if (samples.length - offset < windowSize) throw new Error(`Need ${windowSize} samples, got ${samples.length - offset}`);

    let mean = 0;
    for (let i = 0; i < windowSize; i++) mean += samples[offset + i];
    mean /= windowSize;
    let sumSquares = 0;
    for (let i = 0; i < windowSize; i++) {
      const v = samples[offset + i] - mean;
      window[i] = v;
      sumSquares += v * v;
    }
    const rms = Math.sqrt(sumSquares / windowSize);
    if (rms < this.minRms) return null;

    re.fill(0);
    im.fill(0);
    re.set(window);
    this.fft.transform(re, im);
    for (let i = 0; i < re.length; i++) {
      re[i] = re[i] * re[i] + im[i] * im[i];
      im[i] = 0;
    }
    this.fft.transform(re, im, true);

    const maxTau = Math.min(nsdf.length - 1, Math.trunc(sampleRate / this.minHz));
    const minTau = Math.max(2, Math.trunc(sampleRate / this.maxHz));
    let m = 2 * sumSquares;
    for (let tau = 0; tau <= maxTau; tau++) {
      if (tau > 0) {
        const a = window[tau - 1];
        const b = window[windowSize - tau];
        m -= a * a + b * b;
      }
      nsdf[tau] = m > 1e-12 ? (2 * re[tau]) / m : 0;
    }

    let peakTaus: number[] = [];
    let tau = 1;
    while (tau < maxTau && nsdf[tau] > 0) tau++; // skip the zero-lag lobe
    let bestInRegion = -1;
    while (tau < maxTau) {
      if (nsdf[tau] > 0) {
        if (bestInRegion < 0 || nsdf[tau] > nsdf[bestInRegion]) bestInRegion = tau;
      } else if (bestInRegion >= 0) {
        peakTaus.push(bestInRegion);
        bestInRegion = -1;
      }
      tau++;
    }
    if (bestInRegion >= 0 && bestInRegion < maxTau) peakTaus.push(bestInRegion);
    peakTaus = peakTaus.filter((p) => p >= minTau);
    if (peakTaus.length === 0) return null;

    // the first peak nearly as high as the highest avoids octave errors
    const highest = Math.max(...peakTaus.map((p) => nsdf[p]));
    const chosen = peakTaus.find((p) => nsdf[p] >= PEAK_THRESHOLD * highest)!;

    const [refinedTau, refinedValue] = this.interpolate(chosen);
    if (refinedTau <= 0) return null;
    const hz = sampleRate / refinedTau;
    if (hz < this.minHz || hz > this.maxHz) return null;
    return { hz, clarity: Math.min(1, Math.max(0, refinedValue)), rms };
  }

  private interpolate(tau: number): [number, number] {
    const nsdf = this.nsdf;
    if (tau <= 0 || tau >= nsdf.length - 1) return [tau, nsdf[tau]];
    const left = nsdf[tau - 1];
    const center = nsdf[tau];
    const right = nsdf[tau + 1];
    const denominator = left - 2 * center + right;
    if (denominator === 0) return [tau, center];
    const shift = (0.5 * (left - right)) / denominator;
    return [tau + shift, center - 0.25 * (left - right) * shift];
  }
}

export interface TunerReading {
  /** The smoothed frequency */
  hz: number;
  targetMidi: number;
  /** Distance from the target; positive is sharp */
  cents: number;
  /** Index of the target string, or null in chromatic mode */
  stringIndex: number | null;
  /** Whether the pitch has stayed close to the target long enough */
  inTune: boolean;
}

export const DEFAULT_MIN_CLARITY = 0.85;
const DEFAULT_HOLD_MS = 400;
const DEFAULT_IN_TUNE_CENTS = 3;
const DEFAULT_IN_TUNE_HOLD_MS = 600;
const MEDIAN_SIZE = 5;
const SMOOTHING = 0.35;
const NOTE_HYSTERESIS = 0.6;
const STRING_HYSTERESIS = 0.5;

/**
 * Turns raw per-frame detections into a steady reading: drops unclear frames, rejects one-off
 * octave jumps with a median filter, picks the target with hysteresis and smooths the cents.
 */
export class PitchTracker {
  a4Hz = DEFAULT_A4_HZ;
  private _mode: TunerMode = 'Auto';
  private _strings: number[] = [];
  private _selectedString = 0;

  private recentMidi: number[] = [];
  private lastReading: TunerReading | null = null;
  private lastValidMs: number | null = null;
  private currentTarget: number | null = null;
  private currentStringIndex: number | null = null;
  private smoothedCents = 0;
  private inTuneSinceMs: number | null = null;
  /** Backs `tunedStrings` */
  private readonly tuned = new Set<number>();
  /**
   * In Manual mode, the note heard may be the last selected string, tuned to the same note; it can't tune this one until
   * it has stopped, or until the note is out of tune.
   */
  private stillRinging = false;

  constructor(
    private readonly minClarity = DEFAULT_MIN_CLARITY,
    private readonly holdMs = DEFAULT_HOLD_MS,
    private readonly inTuneCents = DEFAULT_IN_TUNE_CENTS,
    private readonly inTuneHoldMs = DEFAULT_IN_TUNE_HOLD_MS,
  ) {}

  get mode(): TunerMode {
    return this._mode;
  }
  set mode(value: TunerMode) {
    if (this._mode !== value) this.reset();
    this._mode = value;
  }
  get strings(): number[] {
    return this._strings;
  }
  set strings(value: number[]) {
    if (!sameNumbers(this._strings, value)) {
      this.reset();
      this.tuned.clear();
    }
    this._strings = value;
  }
  get selectedString(): number {
    return this._selectedString;
  }
  set selectedString(value: number) {
    if (this._selectedString !== value) {
      // the other string of a pair on the same note may still be ringing
      this.stillRinging = this.tuned.has(this._selectedString) && this._strings[this._selectedString] === this._strings[value];
      this.reset();
    }
    this._selectedString = value;
  }

  /**
   * Since `strings` last changed. In Auto mode, of several strings tuned to the same note, the tracker picks one that
   * isn't tuned yet, so each of them can be tuned.
   */
  get tunedStrings(): ReadonlySet<number> {
    return this.tuned;
  }

  /** Forget the current note, e.g. after the tuning or mode changes. */
  reset(): void {
    this.recentMidi = [];
    this.lastReading = null;
    this.currentTarget = null;
    this.currentStringIndex = null;
    this.inTuneSinceMs = null;
  }

  /** Process one frame. Returns the reading to show, or null for silence. */
  process(result: PitchResult | null, timeMs: number): TunerReading | null {
    if (!result || result.clarity < this.minClarity) {
      if (this.isStale(timeMs)) this.startAfresh();
      this.inTuneSinceMs = null;
      return this.lastReading ? { ...this.lastReading, inTune: false } : null;
    }
    if (this.isStale(timeMs)) this.startAfresh();
    this.lastValidMs = timeMs;

    this.recentMidi.push(midiFromFrequency(result.hz, this.a4Hz));
    while (this.recentMidi.length > MEDIAN_SIZE) this.recentMidi.shift();
    const midi = [...this.recentMidi].sort((a, b) => a - b)[Math.floor(this.recentMidi.length / 2)];

    const previousTarget = this.currentTarget;
    let stringIndex: number | null;
    let target: number;
    const strings = this._strings;
    if (this._mode === 'Chromatic' || strings.length === 0) {
      const kept = this.currentTarget;
      target =
        kept !== null && this.currentStringIndex === null && Math.abs(midi - kept) < NOTE_HYSTERESIS ? kept : Math.round(midi);
      stringIndex = null;
    } else if (this._mode === 'Manual') {
      stringIndex = Math.min(Math.max(this._selectedString, 0), strings.length - 1);
      target = strings[stringIndex];
    } else {
      stringIndex = this.nearestString(midi);
      target = strings[stringIndex];
    }

    const c = (midi - target) * 100;
    if (target !== previousTarget || stringIndex !== this.currentStringIndex) {
      this.smoothedCents = c;
      this.inTuneSinceMs = null;
    } else {
      this.smoothedCents += SMOOTHING * (c - this.smoothedCents);
    }
    this.currentTarget = target;
    this.currentStringIndex = stringIndex;

    if (Math.abs(this.smoothedCents) > this.inTuneCents) {
      this.inTuneSinceMs = null;
      this.stillRinging = false;
    } else if (this.inTuneSinceMs === null && !this.stillRinging) {
      this.inTuneSinceMs = timeMs;
    }
    const inTune = this.inTuneSinceMs !== null && timeMs - this.inTuneSinceMs >= this.inTuneHoldMs;
    if (inTune && stringIndex !== null) this.tuned.add(stringIndex);

    const reading: TunerReading = {
      hz: frequency(target + this.smoothedCents / 100, this.a4Hz),
      targetMidi: target,
      cents: this.smoothedCents,
      stringIndex,
      inTune,
    };
    this.lastReading = reading;
    return reading;
  }

  /** Forgets the last note, which has stopped */
  private startAfresh(): void {
    this.reset();
    this.stillRinging = false;
  }

  private isStale(timeMs: number): boolean {
    return this.lastValidMs === null || timeMs - this.lastValidMs > this.holdMs;
  }

  /**
   * The string closest to `midi`, preferring the current one unless another is clearly closer. A string that keeps
   * ringing in tune never marks another on the same note tuned, since the tuner can't tell them apart.
   */
  private nearestString(midi: number): number {
    const strings = this._strings;
    const distance = (i: number) => Math.abs(midi - strings[i]);
    const bestDistance = Math.min(...strings.map((_, i) => distance(i)));
    const nearest = strings.flatMap((_, i) => (distance(i) === bestDistance ? [i] : []));
    const current = this.currentStringIndex !== null && this.currentStringIndex < strings.length ? this.currentStringIndex : null;
    const isNearest = current !== null && nearest.includes(current);
    const best =
      isNearest && (!this.tuned.has(current) || this.inTuneSinceMs !== null)
        ? current
        : (nearest.find((i) => !this.tuned.has(i)) ?? (isNearest ? current : nearest[0]));
    if (current !== null && strings[current] !== strings[best] && distance(current) - bestDistance < STRING_HYSTERESIS) return current;
    return best;
  }
}

function sameNumbers(a: number[], b: number[]): boolean {
  return a.length === b.length && a.every((v, i) => v === b[i]);
}

/** Bass notes need a longer window to fit two periods of the fundamental. */
export function windowSizeFor(strings: number[]): number {
  return frequency(Math.min(...strings)) < 50 ? 8192 : 4096;
}
