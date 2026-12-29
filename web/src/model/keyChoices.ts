/**
 * How easy a tab is to play in each key, ported from the app's `KeyChoices.kt`. Keep the two in step:
 * test/keyChoices.test.ts has the same cases as `KeyChoicesTest`.
 */
import { splitRoot, transposeChord } from './chord';
import { parseChord, simplifyChord, type ChordProfile, type ChordQuality } from './chordSimplify';
import { CHORD_TAG } from './markup';
import { mod12 } from './noteNames';
import { tablatureShift } from './tablature';

/** A key a tab can be transposed to. Chord and key names are English. */
export interface KeyChoice {
  /** Half steps from how the tab is written */
  transpose: number;
  /** The key's name, or blank if the tab doesn't say its key */
  key: string;
  /** The tab's chords in this key, each once, most played first */
  chords: string[];
  /** Those of `chords` without an easy open shape on a guitar in standard tuning */
  harderChords: string[];
  /** The fret from 0 (no capo) to 11 where a capo makes this sound in the tab's original key */
  capo: number;
}

/** The key a tab is shown in, and the keys that are easier to play it in */
export interface KeyChoices {
  /** The key the tab is written in; its capo is the tab's own */
  written: KeyChoice;
  /** The key the tab is shown in */
  current: KeyChoice;
  /** Keys clearly easier than `written` on a guitar in standard tuning, the easiest first; can be empty */
  easier: KeyChoice[];
  /** All twelve keys, from the lowest transposition to the highest */
  every: KeyChoice[];
  /** Whether the tab is shown in another key than it's written in */
  isTransposed: boolean;
  /** What to choose from: as written, the key shown if it's neither that nor in `easier`, then `easier` */
  all: KeyChoice[];
}

/** The most keys in `easier` */
const MOST_EASIER = 3;
/** Every key once: transposing further than this is the same key as transposing the other way */
const STEPS = [-5, -4, -3, -2, -1, 0, 1, 2, 3, 4, 5, 6];

/** How much easier than as written a key has to be, as a share of the chords played */
const LEAST_IMPROVEMENT = 0.1;
/** What each half step away costs, so a key near the original wins over one that's barely easier */
const COST_PER_STEP = 0.02;
/** The least a chord costs to count as harder; one without any easy shape costs 1 */
const HARDER = 0.5;
/** F has an easier shape than a full barre, and beginners learn it early */
const COST_OF_F = 0.75;

/** The roots with an easy open shape for each kind of chord; other kinds have none */
const OPEN_SHAPES: Partial<Record<ChordQuality, string[]>> = {
  MAJOR: ['C', 'A', 'G', 'E', 'D'],
  MINOR: ['A', 'E', 'D'],
  DOM7: ['C', 'A', 'G', 'E', 'D', 'B'],
  MIN7: ['A', 'E', 'D'],
  MAJ7: ['C', 'A', 'G', 'E', 'D', 'F'],
  SUS4: ['C', 'A', 'G', 'E', 'D'],
  SUS2: ['C', 'A', 'G', 'D'],
  SEVEN_SUS4: ['A', 'G', 'E', 'D'],
  ADD9: ['C', 'G', 'D'],
  SIX: ['C', 'A', 'G', 'E', 'D'],
  MINOR_SIX: ['A', 'E', 'D'],
};

/** Whether `a` and `b` are the same number of half steps from the written key, or whole octaves apart. */
export function isSameKey(a: KeyChoice, b: KeyChoice): boolean {
  return mod12(a.transpose - b.transpose) === 0;
}

/** How often each of `names` comes up, the most often first. */
export function countNames(names: string[]): [name: string, times: number][] {
  const counts = new Map<string, number>();
  for (const name of names) counts.set(name, (counts.get(name) ?? 0) + 1);
  return [...counts].sort((a, b) => b[1] - a[1]);
}

/**
 * The keys for a tab with this `content`, written in `key` (blank if unknown) with a capo on `capo`, now shown
 * `transpose` half steps away with chords simplified to `simplify`. Null if it has no chords.
 */
export function keyChoices(
  content: string,
  key: string,
  capo: number,
  transpose: number,
  useFlats: boolean,
  simplify: ChordProfile | null,
): KeyChoices | null {
  // transposing by nothing reads a German H as B
  const played = countNames([...content.matchAll(CHORD_TAG)].map((m) => m[1]).filter((chord) => parseChord(transposeChord(chord, 0, useFlats))));
  if (played.length === 0) return null;
  const total = played.reduce((sum, [, times]) => sum + times, 0);

  const chordIn = (steps: number, chord: string) => {
    const transposed = transposeChord(chord, steps, useFlats);
    return simplify ? simplifyChord(transposed, simplify) : transposed;
  };
  const choice = (steps: number): KeyChoice => {
    const chords = [...new Set(played.map(([chord]) => chordIn(steps, chord)))];
    return {
      transpose: steps,
      key: transposeChord(key.trim(), steps, useFlats),
      chords,
      harderChords: chords.filter((chord) => cost(chord) >= HARDER),
      capo: mod12(capo - steps),
    };
  };
  const costOf = (steps: number) => played.reduce((sum, [chord, times]) => sum + cost(chordIn(steps, chord)) * times, 0) / total;

  const written = { ...choice(0), capo };
  const mostCost = costOf(0) - LEAST_IMPROVEMENT;
  const easier = STEPS.filter((steps) => steps !== 0 && tablatureShift(content, steps) === steps)
    .map((steps) => ({ steps, cost: costOf(steps) }))
    .filter((k) => k.cost <= mostCost)
    .map((k) => ({ steps: k.steps, cost: k.cost + Math.abs(k.steps) * COST_PER_STEP }))
    .sort((a, b) => a.cost - b.cost)
    .slice(0, MOST_EASIER)
    .map((k) => choice(k.steps));
  const isTransposed = mod12(transpose) !== 0;
  const current = isTransposed ? choice(transpose) : written;
  const isListed = [written, ...easier].some((k) => isSameKey(k, current));
  return {
    written,
    current,
    easier,
    every: STEPS.map((steps) => (steps === 0 ? written : choice(steps))),
    isTransposed,
    all: [written, ...(isListed ? [] : [current]), ...easier],
  };
}

/** How hard `chord`'s easiest shape is, from 0 for an open one to 1; the bass of a slash chord doesn't count. */
function cost(chord: string): number {
  const parsed = parseChord(chord);
  if (!parsed) return 0;
  // a power chord is the same two or three fingers anywhere
  if (parsed.quality === 'POWER') return 0;
  const root = splitRoot(parsed.root)?.semitone;
  if (OPEN_SHAPES[parsed.quality]?.some((open) => splitRoot(open)?.semitone === root)) return 0;
  return parsed.quality === 'MAJOR' && parsed.root === 'F' ? COST_OF_F : 1;
}
