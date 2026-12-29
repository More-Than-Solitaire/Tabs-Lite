/**
 * Works out which key a tab is played and heard in, with any capo, ported from the app's `KeyCalculator.kt`. Keep the
 * two in step: test/keyCalculator.test.ts has the same cases as `KeyCalculatorTest`.
 */
import { splitRoot, transposeChord } from './chord';
import { parseChord, type ChordQuality } from './chordSimplify';
import { countNames } from './keyChoices';
import { CHORD_TAG } from './markup';
import { mod12, noteNames } from './noteNames';

/** A major or minor key */
export interface MusicalKey {
  /** The key's note, in half steps above C from 0 to 11 */
  pitchClass: number;
  /** Whether it's a minor key rather than a major one */
  isMinor: boolean;
}

/** What can follow the note in the name of a minor key, in lowercase */
const MINOR = ['m', 'min', 'minor'];
/** What can follow the note in the name of a major key, in lowercase */
const MAJOR = ['', 'maj', 'major'];

/** Every major and minor key */
const ALL_KEYS: MusicalKey[] = Array.from({ length: 24 }, (_, i) => ({ pitchClass: i >> 1, isMinor: i % 2 === 1 }));

/** The key a tab calls `name` (such as Bb or F#m), or null if it isn't a major or minor key. */
export function parseKey(name: string): MusicalKey | null {
  const root = splitRoot(name.trim());
  if (!root) return null;
  const rest = root.rest.trim().toLowerCase();
  if (MINOR.includes(rest)) return { pitchClass: root.semitone, isMinor: true };
  if (MAJOR.includes(rest)) return { pitchClass: root.semitone, isMinor: false };
  return null;
}

/** The minor key with the same notes as this major one, or the other way around. */
export function relativeKey(key: MusicalKey): MusicalKey {
  return { pitchClass: mod12(key.pitchClass + (key.isMinor ? 3 : -3)), isMinor: !key.isMinor };
}

/** `key` moved `halfSteps` higher, or lower if negative. */
export function raiseKey(key: MusicalKey, halfSteps: number): MusicalKey {
  return { ...key, pitchClass: mod12(key.pitchClass + halfSteps) };
}

/** The key's note in English, without whether it's minor. */
export function keyNote(key: MusicalKey, useFlats: boolean): string {
  return noteNames(useFlats)[key.pitchClass];
}

/** Whether `a` and `b` are the same key. */
export function isEqualKey(a: MusicalKey, b: MusicalKey): boolean {
  return a.pitchClass === b.pitchClass && a.isMinor === b.isMinor;
}

/** Whether `a` is `b` or its relative, which have the same notes. */
export function hasSameNotes(a: MusicalKey, b: MusicalKey): boolean {
  return isEqualKey(a, b) || isEqualKey(a, relativeKey(b));
}

/** How well a song's chords fit a key */
interface Fit {
  key: MusicalKey;
  /** The share of the chords played that belong to the key, from 0 to 1 */
  belonging: number;
  /** `belonging`, and more the more the song treats the key's own chord as home */
  total: number;
}

/** The keys a song's chords fit, worked out from how often each is played */
export interface ChordKeys {
  /** How well each key fits, the best first */
  ranked: Fit[];
  /** The key the chords fit best */
  best: MusicalKey;
  /** Up to `MOST_OTHERS` keys the chords fit nearly as well as `best`; usually empty */
  others: MusicalKey[];
  /** Whether there are too few different chords to be sure */
  isGuess: boolean;
}

/** What of a chord tells its key; `isMinor` is null for one that's neither, such as a power or sus chord */
interface Played {
  root: number;
  isMinor: boolean | null;
  isDim: boolean;
}

/** The most keys in `others` */
const MOST_OTHERS = 2;
/** A total this close to the best one is as likely */
const CLOSE = 0.12;
/** Fewer different chords than this fit too many keys */
const ENOUGH_CHORDS = 3;

// set so that, of 131 tabs of well-known songs, only the 5 whose key looks wrong are ruled out
/** How far below the best total a key is ruled out */
const CLEARLY_WORSE = 0.3;
/** How far below the best `belonging` a key is ruled out: chords that all belong to two keys rule out neither */
const CLEARLY_FEWER = 0.12;

/** What the home chord adds each time it's played, as songs return to it */
const HOME = 0.2;
/** What the home chord adds as the first chord */
const HOME_FIRST = 0.1;
/** What the home chord adds as the last chord */
const HOME_LAST = 0.15;
/** How much a chord songs often borrow from outside the key belongs */
const BORROWED = 0.3;
/** How much a minor key's major fifth chord belongs, like E in A minor; its relative major doesn't have it */
const MINOR_KEY_FIFTH = 0.8;

/** Half steps from a major key's note to its major chords */
const MAJOR_CHORDS = [0, 5, 7];
/** Half steps from a major key's note to its minor chords */
const MINOR_CHORDS = [2, 4, 9];
/** Half steps from a major key's note to its diminished chord */
const DIM_CHORD = 11;
/** Half steps from a major key's note to the major chords it often borrows */
const BORROWED_MAJOR_CHORDS = [2, 4, 10];
/** Half steps from a major key's note to the minor chord it often borrows */
const BORROWED_MINOR_CHORD = 5;

/** Chords with a major third */
const MAJOR_QUALITIES: ChordQuality[] = ['MAJOR', 'DOM7', 'MAJ7', 'SIX', 'ADD9'];
/** Chords with a minor third that aren't diminished */
const MINOR_QUALITIES: ChordQuality[] = ['MINOR', 'MIN7', 'MINOR_SIX', 'MIN_MAJ7'];
/** Diminished chords */
const DIM_QUALITIES: ChordQuality[] = ['DIM', 'DIM7', 'HALF_DIM'];

/** Every chord name in `content`, in order. */
function chordNames(content: string): string[] {
  return [...content.matchAll(CHORD_TAG)].map((m) => m[1]);
}

/** `chord` as it counts towards a key, or null if it isn't a chord. */
function playedChord(chord: string): Played | null {
  const parsed = parseChord(transposeChord(chord.trim(), 0, true));
  const root = parsed && splitRoot(parsed.root);
  if (!root) return null;
  const isMinor = MAJOR_QUALITIES.includes(parsed.quality) ? false : MINOR_QUALITIES.includes(parsed.quality) ? true : null;
  return { root: root.semitone, isMinor, isDim: DIM_QUALITIES.includes(parsed.quality) };
}

/** Whether `chord` can be the home chord of `key`. */
function isHomeOf(chord: Played, key: MusicalKey): boolean {
  return chord.root === key.pitchClass && !chord.isDim && (chord.isMinor ?? key.isMinor) === key.isMinor;
}

/** How much `chord` belongs to `key`, from 0 to 1. */
function belongingOf(chord: Played, key: MusicalKey): number {
  const major = key.isMinor ? relativeKey(key) : key;
  const steps = mod12(chord.root - major.pitchClass);
  if (chord.isDim) return steps === DIM_CHORD ? 1 : 0;
  if (MAJOR_CHORDS.includes(steps) && chord.isMinor !== true) return 1;
  if (MINOR_CHORDS.includes(steps) && chord.isMinor !== false) return 1;
  if (key.isMinor && chord.isMinor === false && mod12(chord.root - key.pitchClass) === 7) return MINOR_KEY_FIFTH;
  if (chord.isMinor === false && BORROWED_MAJOR_CHORDS.includes(steps)) return BORROWED;
  if (chord.isMinor === true && steps === BORROWED_MINOR_CHORD) return BORROWED;
  return 0;
}

/** The keys the chords in `content` fit, or null if it has none. */
export function chordKeys(content: string): ChordKeys | null {
  const played = chordNames(content)
    .map(playedChord)
    .filter((chord) => chord !== null);
  if (played.length === 0) return null;
  const first = played[0];
  const last = played[played.length - 1];
  const ranked = ALL_KEYS.map((key): Fit => {
    const belonging = played.reduce((sum, chord) => sum + belongingOf(chord, key), 0) / played.length;
    const home = played.filter((chord) => isHomeOf(chord, key)).length / played.length;
    const total = belonging + home * HOME + (isHomeOf(first, key) ? HOME_FIRST : 0) + (isHomeOf(last, key) ? HOME_LAST : 0);
    return { key, belonging, total };
  }).sort((a, b) => b.total - a.total);
  return {
    ranked,
    best: ranked[0].key,
    others: ranked
      .slice(1)
      .filter((fit) => ranked[0].total - fit.total <= CLOSE)
      .slice(0, MOST_OTHERS)
      .map((fit) => fit.key),
    isGuess: new Set(played.map((chord) => `${chord.root} ${chord.isMinor} ${chord.isDim}`)).size < ENOUGH_CHORDS,
  };
}

/** How well the chords fit `key`, or its relative if they fit that better. */
function fitOf(keys: ChordKeys, key: MusicalKey): Fit {
  return keys.ranked.find((fit) => hasSameNotes(fit.key, key))!;
}

/** Whether the chords clearly aren't in `key`, nor in its relative. */
function ruleOut(keys: ChordKeys, key: MusicalKey): boolean {
  const fit = fitOf(keys, key);
  const best = keys.ranked[0];
  return !keys.isGuess && best.total - fit.total >= CLEARLY_WORSE && best.belonging - fit.belonging >= CLEARLY_FEWER;
}

/** Which key a tab is played in, and what its key and chords say about it */
export interface KeyCalculator {
  /** The key the tab says it's in, or null if it doesn't */
  written: MusicalKey | null;
  /** The tab's own capo fret, or 0 */
  tabCapo: number;
  /** Half steps the tab is transposed by */
  transpose: number;
  /** The tab's chords as transposed, each once, the most played first; empty if it has none */
  chords: string[];
  /** Whether keys are named with flats rather than sharps */
  useFlats: boolean;
  /** Whether the chords clearly aren't in `written`, which the results then ignore */
  isWrittenKeyWrong: boolean;
  /** The key the chords fit best as the tab is written, or null if it has none */
  writtenChordsKey: MusicalKey | null;
  /** The keys the transposed chords fit, the best first; empty if the tab has none */
  chordsKeys: MusicalKey[];
  /** Whether there are too few different chords to be sure of `chordsKeys` */
  isGuess: boolean;
  /** The key of the chord shapes to play, transposed */
  shapes: MusicalKey;
  /** The fret from 0 (no capo) to 11 where a capo makes the transposed tab sound as it does untransposed with its own capo */
  capoForOriginalKey: number;
}

/**
 * For a tab with this `content` that says it's in `key` (blank if it doesn't) with a capo on `capo`, shown
 * `transpose` half steps away. Null if it has neither a key nor chords.
 */
export function keyCalculator(content: string, key: string, capo: number, transpose: number, useFlats: boolean): KeyCalculator | null {
  const written = parseKey(key);
  const fits = chordKeys(content);
  // with a capo, most tabs say the key that's heard but some say the shapes' key, so the chords decide which
  const readings = written ? [raiseKey(written, -capo), written] : [];
  let reading: MusicalKey | undefined = readings[0];
  if (fits && readings.length > 0 && fitOf(fits, readings[1]).total > fitOf(fits, readings[0]).total) reading = readings[1];
  const isWrittenKeyWrong = fits !== null && readings.length > 0 && readings.every((k) => ruleOut(fits, k));
  const shapes = isWrittenKeyWrong ? fits.best : (reading ?? fits?.best);
  if (!shapes) return null;
  return {
    written,
    tabCapo: capo,
    transpose,
    chords: countNames(
      chordNames(content)
        .filter((chord) => parseChord(transposeChord(chord, 0, useFlats)))
        .map((chord) => transposeChord(chord, transpose, useFlats)),
    ).map(([chord]) => chord),
    useFlats,
    isWrittenKeyWrong,
    writtenChordsKey: fits?.best ?? null,
    chordsKeys: fits ? [fits.best, ...fits.others].map((k) => raiseKey(k, transpose)) : [],
    isGuess: fits?.isGuess === true,
    shapes: raiseKey(shapes, transpose),
    capoForOriginalKey: mod12(capo - transpose),
  };
}

/** The key heard when the calculator's `shapes` are played with a capo on fret `capo`. */
export function soundingKey(calculator: KeyCalculator, capo: number): MusicalKey {
  return raiseKey(calculator.shapes, capo);
}
