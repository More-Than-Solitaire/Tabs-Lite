/**
 * How chord names spell each quality, shared by `pianoChord.ts` and `chordSimplify.ts` so both read the same names. Longer
 * spellings come before those they start with. Ported from the app's `ChordSpellings.kt`.
 */

/** Major, or a major seventh; `majorLength` also knows `ma` */
const MAJOR = ['major', 'Major', 'maj', 'Maj', 'MAJ', 'Ma', 'M', 'Δ', '^'];
/** Minor */
export const MINOR = ['minor', 'min', 'mi', 'm', '-'];
/** Diminished */
export const DIMINISHED = ['dim', '°', 'º', 'o'];
/** Half-diminished (m7b5) */
export const HALF_DIMINISHED = ['ø'];
/** Augmented, besides a `+`, which can also raise the number after it */
export const AUGMENTED = ['aug', 'Aug'];
/** An added note, before its number */
export const ADDED = ['add', 'Add'];

/** How many characters of `suffix` say "major" at `start`, or 0 if it doesn't say so there. */
export function majorLength(suffix: string, start: number): number {
  // "ma" only counts before a number (Cma7), or Cmadd9 would be read as major
  if (/^(ma|MA)[0-9]/.test(suffix.slice(start))) return 2;
  // the "a" of CMadd9 and CMaug isn't part of "Ma"
  if (/^M(add|aug)/.test(suffix.slice(start))) return 1;
  return lengthAt(MAJOR, suffix, start);
}

/** The length of the first of `spellings` that `suffix` has at `start`, or 0 if it has none of them there. */
export function lengthAt(spellings: readonly string[], suffix: string, start: number): number {
  return spellings.find((spelling) => suffix.startsWith(spelling, start))?.length ?? 0;
}
