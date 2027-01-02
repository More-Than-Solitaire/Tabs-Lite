/**
 * Which notes a block of audio has, for following chords. Port of the app's `audio/ChromaExtractor.kt`; keep both in step.
 */
import { DEFAULT_MIN_RMS, Fft } from './pitch';

/** What was heard in a block of audio */
export interface ChromaFrame {
  /** How strongly each pitch class sounds (C = 0 … B = 11), scaled to unit length; all zeros for silence */
  chroma: Float64Array;
  /** The block's RMS level, with samples on a -1..1 scale */
  rms: number;
  /** How much louder the spectrum got since the previous block, averaged over the bins */
  flux: number;
  /** Spectral flatness, low for clear notes and high for noise; 1 for silence */
  flatness: number;
  /** The lowest strong note heard, in Hz (75 Hz up), or 0 for silence or none */
  lowestHz: number;
  /** The highest strong note heard, in Hz (up to 2200 Hz), or 0 for silence or none */
  highestHz: number;
  /** The share of the sound in each of `OCTAVE_BANDS` octaves from 30 Hz, summing to 1; all zeros for silence */
  octaveEnergy: Float64Array;
}

/** Whether the frame has no notes at all, as for silence */
export const isSilent = (frame: ChromaFrame): boolean => frame.chroma.every((v) => v === 0);

/** Samples in each block analyzed: about 170 ms at 48 kHz */
export const WINDOW_SIZE = 8192;

/** `ChromaFrame.octaveEnergy` has this many octaves, from `LOWEST_OCTAVE_HZ` (30 Hz to 3840 Hz) */
export const OCTAVE_BANDS = 7;
/** Just under a 5-string bass's low B (30.9 Hz), so every instrument's lowest note is counted */
const LOWEST_OCTAVE_HZ = 30;

/** The lowest frequency counted */
const MIN_HZ = 75;
/** The highest frequency counted */
const MAX_HZ = 2200;
/** At most this many spectral peaks are counted per block */
const MAX_PEAKS = 256;
/** The harmonics checked for, each landing on a different pitch class from its fundamental */
const OVERTONES = [3, 5, 6];
/** How far a frequency ratio may be from a harmonic, as a fraction of it, and still count as that harmonic */
const OVERTONE_TOLERANCE = 0.025;
/** How much a peak that's probably an overtone counts towards its pitch class */
const OVERTONE_WEIGHT = 0.25;
/** Peaks at least this fraction of the strongest one's level count as strong notes */
const STRONG_PEAK = 0.5;
/** Each level is ln(1 + COMPRESSION × magnitude): higher boosts quiet peaks more relative to loud ones */
const COMPRESSION = 10;
/** Peaks quieter than this fraction of the loudest one are ignored as noise */
const PEAK_FLOOR = 0.02;
/** How far each block moves a bin's noise floor up towards its magnitude: a time constant of about 4 s of sound */
const NOISE_RISE = 0.01;
/** How far each block moves a bin's noise floor down towards its magnitude, so it drops when the room gets quieter */
const NOISE_FALL = 0.3;

/** Works out what's heard in successive blocks of `WINDOW_SIZE` samples; buffers are reused between calls. */
export class ChromaExtractor {
  /** Transforms the windowed block */
  private readonly fft = new Fft(WINDOW_SIZE);
  /** The real parts the FFT works on */
  private readonly re = new Float64Array(WINDOW_SIZE);
  /** The imaginary parts the FFT works on */
  private readonly im = new Float64Array(WINDOW_SIZE);
  /** The Hann window applied to each block before the FFT */
  private readonly hann = Float64Array.from({ length: WINDOW_SIZE }, (_, i) => 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / WINDOW_SIZE));
  /** FFT magnitude of a full-scale sine with this window, so levels are on a 0..1 scale */
  private readonly fullScale = this.hann.reduce((sum, v) => sum + v, 0) / 2;
  /** The lowest FFT bin counted */
  private readonly minBin: number;
  /** The highest FFT bin counted */
  private readonly maxBin: number;
  /** Each bin's log-compressed magnitude in this block */
  private readonly level: Float64Array;
  /**
   * Each bin's steady background (a fan, hum, a room's chatter), on the magnitudes' scale: it falls fast and rises slowly, so
   * held chords stay well above it. Subtracted before finding notes, so noise doesn't blur them.
   */
  private readonly noiseFloor: Float64Array;
  /** `level` in the previous block, for the flux; zeros after silence */
  private readonly previousLevel: Float64Array;
  /** The frequencies of this block's spectral peaks, interpolated between bins, in Hz */
  private readonly peakHz = new Float64Array(MAX_PEAKS);
  /** How far each of this block's peaks rises above the noise floor */
  private readonly peakLevel = new Float64Array(MAX_PEAKS);
  /** How many of `peakHz` and `peakLevel` this block filled */
  private peakCount = 0;

  /** `sampleRate` is in Hz; blocks with a lower RMS level than `minRms` are silence */
  constructor(
    private readonly sampleRate: number,
    private readonly minRms = DEFAULT_MIN_RMS,
  ) {
    this.minBin = Math.max(2, Math.trunc((MIN_HZ * WINDOW_SIZE) / sampleRate));
    this.maxBin = Math.min(WINDOW_SIZE / 2 - 2, Math.trunc((MAX_HZ * WINDOW_SIZE) / sampleRate) + 1);
    this.level = new Float64Array(this.maxBin + 2);
    this.noiseFloor = new Float64Array(this.maxBin + 2);
    this.previousLevel = new Float64Array(this.maxBin + 2);
  }

  /** What's heard in the `WINDOW_SIZE` samples of `samples` starting at `offset` */
  process(samples: Float32Array, offset = 0): ChromaFrame {
    const { re, im, hann, level, noiseFloor, previousLevel, minBin, maxBin, peakHz, peakLevel } = this;
    if (samples.length - offset < WINDOW_SIZE) throw new Error(`Need ${WINDOW_SIZE} samples, got ${samples.length - offset}`);

    let mean = 0;
    for (let i = 0; i < WINDOW_SIZE; i++) mean += samples[offset + i];
    mean /= WINDOW_SIZE;
    let sumSquares = 0;
    for (let i = 0; i < WINDOW_SIZE; i++) {
      const v = samples[offset + i] - mean;
      sumSquares += v * v;
      re[i] = v * hann[i];
    }
    const rms = Math.sqrt(sumSquares / WINDOW_SIZE);
    if (rms < this.minRms) {
      previousLevel.fill(0);
      return { chroma: new Float64Array(12), rms, flux: 0, flatness: 1, lowestHz: 0, highestHz: 0, octaveEnergy: new Float64Array(OCTAVE_BANDS) };
    }
    im.fill(0);
    this.fft.transform(re, im);

    let loudest = 0;
    let sumMagnitude = 0;
    let sumLogMagnitude = 0;
    for (let k = minBin - 1; k <= maxBin + 1; k++) {
      const raw = Math.sqrt(re[k] * re[k] + im[k] * im[k]) / this.fullScale;
      // flatness is of what was heard, noise included, so noise frames are still told apart by it
      sumMagnitude += raw;
      sumLogMagnitude += Math.log(raw + 1e-12);
      const background = noiseFloor[k];
      noiseFloor[k] = background + (raw < background ? NOISE_FALL : NOISE_RISE) * (raw - background);
      const magnitude = Math.max(0, raw - background);
      if (magnitude > loudest) loudest = magnitude;
      level[k] = Math.log(1 + COMPRESSION * magnitude);
    }
    const binCount = maxBin - minBin + 3;
    const flatness = sumMagnitude > 0 ? Math.exp(sumLogMagnitude / binCount) / (sumMagnitude / binCount) : 1;
    let flux = 0;
    for (let k = minBin; k <= maxBin; k++) {
      const rise = level[k] - previousLevel[k];
      if (rise > 0) flux += rise;
      previousLevel[k] = level[k];
    }
    flux /= maxBin - minBin + 1;

    this.findPeaks(Math.log(1 + COMPRESSION * loudest * PEAK_FLOOR));
    const chroma = new Float64Array(12);
    let strongest = 0;
    for (let p = 0; p < this.peakCount; p++) if (peakLevel[p] > strongest) strongest = peakLevel[p];
    let lowestHz = 0;
    let highestHz = 0;
    for (let p = 0; p < this.peakCount; p++) {
      const midi = 69 + 12 * Math.log2(peakHz[p] / 440);
      const nearest = Math.round(midi);
      // peaks between two notes are less likely to be a played note
      const inTune = Math.cos(Math.PI * (midi - nearest));
      const overtone = this.isOvertone(p);
      chroma[((nearest % 12) + 12) % 12] += peakLevel[p] * inTune * inTune * (overtone ? OVERTONE_WEIGHT : 1);
      if (overtone || peakLevel[p] < strongest * STRONG_PEAK) continue;
      // peaks are in order of frequency, so the first strong one is the lowest
      if (lowestHz === 0) lowestHz = peakHz[p];
      highestHz = peakHz[p];
    }
    const length = Math.sqrt(chroma.reduce((sum, v) => sum + v * v, 0));
    if (length > 0) for (let p = 0; p < 12; p++) chroma[p] /= length;
    return { chroma, rms, flux, flatness, lowestHz, highestHz, octaveEnergy: this.octaveEnergy() };
  }

  /** The share of this block's sound in each octave, as in `ChromaFrame` */
  private octaveEnergy(): Float64Array {
    const { re, im, sampleRate } = this;
    const energy = new Float64Array(OCTAVE_BANDS);
    const binOf = (hz: number) => Math.trunc((hz * WINDOW_SIZE) / sampleRate);
    const end = Math.min(WINDOW_SIZE / 2, binOf(LOWEST_OCTAVE_HZ * 2 ** OCTAVE_BANDS));
    for (let k = Math.max(1, binOf(LOWEST_OCTAVE_HZ)); k < end; k++) {
      const band = Math.trunc(Math.log2((k * sampleRate) / WINDOW_SIZE / LOWEST_OCTAVE_HZ));
      if (band >= 0 && band < OCTAVE_BANDS) energy[band] += re[k] * re[k] + im[k] * im[k];
    }
    const total = energy.reduce((sum, v) => sum + v, 0);
    return total > 0 ? energy.map((v) => v / total) : energy;
  }

  /** Fills `peakHz` and `peakLevel` with this block's peaks above `floor`, lowest first */
  private findPeaks(floor: number): void {
    const { level, peakHz, peakLevel } = this;
    this.peakCount = 0;
    for (let k = this.minBin; k <= this.maxBin && this.peakCount < MAX_PEAKS; k++) {
      const y = level[k];
      const a = level[k - 1];
      const c = level[k + 1];
      if (y <= floor || y <= a || y < c) continue;
      const denominator = a - 2 * y + c;
      const shift = denominator !== 0 ? Math.min(0.5, Math.max(-0.5, (0.5 * (a - c)) / denominator)) : 0;
      peakHz[this.peakCount] = ((k + shift) * this.sampleRate) / WINDOW_SIZE;
      peakLevel[this.peakCount] = y - floor;
      this.peakCount++;
    }
  }

  /**
   * Whether peak `p` is probably a harmonic of a lower one. The 3rd, 5th and 6th land on a different pitch class (a fifth or a
   * major third up), so counting them in full makes an E minor chord look like E major.
   */
  private isOvertone(p: number): boolean {
    const { peakHz, peakLevel } = this;
    for (let q = 0; q < p; q++) {
      if (peakLevel[q] < peakLevel[p] * 0.5) continue;
      const ratio = peakHz[p] / peakHz[q];
      for (const harmonic of OVERTONES) if (Math.abs(ratio - harmonic) < harmonic * OVERTONE_TOLERANCE) return true;
    }
    return false;
  }
}

/** Turns a stream of samples into overlapping windows of `windowSize` samples, each `hopSize` after the last. */
export class SlidingWindows {
  /** The most recent `windowSize` samples */
  private readonly window: Float32Array;
  /** The samples since the last window was emitted */
  private readonly hop: Float32Array;
  /** How many of `hop`'s samples are filled */
  private filled = 0;

  /** `emit` gets each window, which is only valid until the next one */
  constructor(
    windowSize: number,
    private readonly hopSize: number,
    private readonly emit: (window: Float32Array) => void,
  ) {
    this.window = new Float32Array(windowSize);
    this.hop = new Float32Array(hopSize);
  }

  /** Adds `samples`, emitting a window each time `hopSize` more have arrived */
  add(samples: Float32Array): void {
    let read = 0;
    while (read < samples.length) {
      const count = Math.min(this.hopSize - this.filled, samples.length - read);
      this.hop.set(samples.subarray(read, read + count), this.filled);
      this.filled += count;
      read += count;
      if (this.filled < this.hopSize) continue;
      this.window.copyWithin(0, this.hopSize);
      this.window.set(this.hop, this.window.length - this.hopSize);
      this.filled = 0;
      this.emit(this.window);
    }
  }
}
