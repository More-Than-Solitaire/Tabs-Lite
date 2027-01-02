/**
 * How chord following reads the microphone, and the chroma it expects of each chord. Port of the app's
 * `audio/ChordFollowCalibration.kt` and `audio/ChordTemplate.kt`; keep both in step.
 */
import { DEFAULT_MIN_RMS } from './pitch';

/** The defaults, or what calibrating fitted to one player's instrument, room and phone. */
export interface ChordFollowCalibration {
  /** Blocks quieter than this RMS level (samples on a -1..1 scale) are silence */
  minRms: number;
  /** Frames with a higher spectral flatness than this (0..1) are noise, not notes; white noise is about 0.85 */
  maxFlatness: number;
  /** Frames that match no chord in the song better than this (a correlation, -1..1) are ignored */
  minMatch: number;
  /** How sharply the chord match separates positions; higher trusts each frame more */
  sharpness: number;
  /** A chord template's weight for the chord's root and slash bass */
  rootWeight: number;
  /** A chord template's weight for the chord's third and fifth (or a sus chord's 2nd or 4th) */
  toneWeight: number;
  /** A chord template's weight for notes added to the triad (6ths, 7ths, 9ths, 11ths, 13ths), which players often leave out */
  extensionWeight: number;
  /** How much each note adds to the note a fifth above it (its 3rd harmonic) */
  fifthAboveWeight: number;
  /** How much each note adds to the note a major third above it (its 5th harmonic) */
  majorThirdAboveWeight: number;
}

/** Which version of `DEFAULT_CALIBRATION` a report was made with; the same as the app's `DEFAULTS_VERSION` */
export const DEFAULTS_VERSION = 2;

/** What chord following uses until the player calibrates it; the same as the app's `DEFAULT` */
export const DEFAULT_CALIBRATION: Readonly<ChordFollowCalibration> = {
  minRms: DEFAULT_MIN_RMS,
  maxFlatness: 0.5,
  minMatch: 0.45,
  sharpness: 5,
  rootWeight: 1,
  toneWeight: 0.8,
  extensionWeight: 0.5,
  fifthAboveWeight: 0.25,
  majorThirdAboveWeight: 0.1,
};

/** The notes of a chord: what a template needs of a `ChordEvent` */
export interface ChordTones {
  /** As in `ChordEvent` */
  pitchClasses: number;
  /** As in `ChordEvent` */
  root: number;
  /** As in `ChordEvent` */
  bass: number | null;
}

/** `value` modulo 12, from 0 to 11 also for negative values */
export const mod12 = (value: number): number => ((value % 12) + 12) % 12;

/** Whether `pitchClass` is in `set` */
const has = (set: number, pitchClass: number): boolean => (set & (1 << pitchClass)) !== 0;

/**
 * The chroma a chord is expected to produce, C = 0, shifted up by `offset` semitones (for a capo or a different tuning).
 * Real strings also sound each note's 3rd and 5th harmonics, which the calibration weighs.
 */
export function chordTemplate({ pitchClasses, root, bass }: ChordTones, offset = 0, calibration = DEFAULT_CALIBRATION): Float64Array {
  const notes = new Float64Array(12);
  for (let p = 0; p < 12; p++) {
    if (!has(pitchClasses, p)) continue;
    if (p === root || p === bass) notes[p] = calibration.rootWeight;
    else notes[p] = isExtension(p, pitchClasses, root) ? calibration.extensionWeight : calibration.toneWeight;
  }
  const template = notes.slice();
  for (let p = 0; p < 12; p++) {
    template[(p + 7) % 12] += notes[p] * calibration.fifthAboveWeight;
    template[(p + 4) % 12] += notes[p] * calibration.majorThirdAboveWeight;
  }
  return Float64Array.from(template, (_, p) => template[mod12(p - offset)]);
}

/**
 * Whether `pitchClass` is added to the chord's triad (a 6th, 7th, 9th, 11th or 13th), which players often leave out (G for G9).
 * A 2nd or 4th without a third, and a b5 or #5 without a 7th, are part of a triad instead.
 */
export function isExtension(pitchClass: number, pitchClasses: number, root: number): boolean {
  const hasInterval = (interval: number) => has(pitchClasses, (root + interval) % 12);
  switch (mod12(pitchClass - root)) {
    case 0:
    case 3:
    case 4:
    case 7:
      return false;
    case 2:
    case 5:
      return hasInterval(3) || hasInterval(4);
    case 6:
    case 8:
      return (hasInterval(10) || hasInterval(11)) && hasInterval(7);
    default:
      return true;
  }
}

/** `pitchClasses` without the notes `isExtension` says are added to the triad (A for A6); the same set if there are none */
export function simplified(pitchClasses: number, root: number): number {
  let simpler = pitchClasses;
  for (let p = 0; p < 12; p++) if (p !== root && has(pitchClasses, p) && isExtension(p, pitchClasses, root)) simpler &= ~(1 << p);
  return simpler;
}

/** How alike two chromas are, from -1 to 1 (Pearson correlation, so a flat chroma from noise doesn't match anything) */
export function chordMatch(chroma: Float64Array, template: Float64Array): number {
  let meanA = 0;
  let meanB = 0;
  for (let p = 0; p < 12; p++) {
    meanA += chroma[p];
    meanB += template[p];
  }
  meanA /= 12;
  meanB /= 12;
  let product = 0;
  let lengthA = 0;
  let lengthB = 0;
  for (let p = 0; p < 12; p++) {
    const a = chroma[p] - meanA;
    const b = template[p] - meanB;
    product += a * b;
    lengthA += a * a;
    lengthB += b * b;
  }
  return lengthA === 0 || lengthB === 0 ? 0 : product / Math.sqrt(lengthA * lengthB);
}
