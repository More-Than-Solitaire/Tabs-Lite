/** Made-up sound for testing chord following without recordings. Port of the app's `SyntheticGuitar.kt`. */
import { chordSequence, type ChordSequence } from '../src/model/chordSequence';
import { parseTabContent } from '../src/model/tabContent';
import { frequency } from '../src/model/tuner';

/** Seeded random numbers from `min` to `max`, the same every run */
export type Random = (min?: number, max?: number) => number;

/** Random numbers starting from `seed` (mulberry32) */
export function seededRandom(seed: number): Random {
  let a = seed;
  return (min = 0, max = 1) => {
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return min + (((t ^ (t >>> 14)) >>> 0) / 2 ** 32) * (max - min);
  };
}

/** The chord sequence of the tab `content` */
export const sequenceOf = (content: string): ChordSequence => chordSequence(parseTabContent(content).blocks);

/** `values` scaled to unit length */
export function unitLength(values: Float64Array): Float64Array {
  const length = Math.sqrt(values.reduce((sum, v) => sum + v * v, 0));
  return values.map((v) => v / length);
}

/** Open chord shapes in standard tuning, as MIDI notes */
export const SHAPES: Record<string, number[]> = {
  G: [43, 47, 50, 55, 59, 67],
  C: [48, 52, 55, 60, 64],
  Am: [45, 52, 57, 60, 64],
  D: [50, 57, 62, 66],
  Em: [40, 47, 52, 55, 59, 64],
  E: [40, 47, 52, 56, 59, 64],
  F: [41, 48, 53, 57, 60, 65],
};

/** Strummed guitar chords from Karplus-Strong plucked strings */
export class SyntheticGuitar {
  /** The noise each plucked string starts from */
  private readonly random: Random;

  constructor(
    private readonly sampleRate: number,
    seed = 1,
  ) {
    this.random = seededRandom(seed);
  }

  /**
   * Adds `midiNotes` strummed in the order given, 5 ms apart, into `out` from sample `start`; they ring until `length` samples
   * after it, fading out over the last 5 ms
   */
  strum(out: Float32Array, start: number, midiNotes: number[], length = out.length - start, amplitude = 0.1): void {
    const end = Math.min(out.length, start + length);
    const fade = this.sampleRate / 200;
    midiNotes.forEach((midi, string) => {
      const period = Math.trunc(this.sampleRate / frequency(midi));
      const buffer = Float64Array.from({ length: period }, () => this.random(-1, 1));
      let index = 0;
      for (let i = start + Math.trunc((string * this.sampleRate) / 200); i < end; i++) {
        const next = (index + 1) % period;
        out[i] += buffer[index] * amplitude * Math.min(1, (end - i) / fade);
        buffer[index] = 0.996 * 0.5 * (buffer[index] + buffer[next]);
        index = next;
      }
    });
  }
}
