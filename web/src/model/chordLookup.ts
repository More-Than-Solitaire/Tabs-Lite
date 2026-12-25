/**
 * Which names to look a chord up under on the server, ported from the app's `ChordLookup.kt`. Keep
 * the two in step: test/chordLookup.test.ts has the same cases as `ChordLookupTest`. The server has
 * shapes for a fixed list of chord kinds (`functions/src/chords/chordName.ts` in the backend), each
 * under one spelling, while tabs spell the same chord many ways (C7sus, C7sus4).
 */
import { parseChord, simplerQualities, SUFFIX } from './chordSimplify';
import { withLetters } from './noteNames';
import { chordNotes } from './pianoChord';

/** The kinds of chord the server has, most useful first. */
export const KINDS = [
  // plain and over every bass note
  ...['', 'm', '7', 'm7', 'maj7', 'sus4', 'sus2', '6', 'm6', 'add9', '9', 'm9', 'maj9', '7sus4'],
  ...['dim', 'dim7', 'm7b5', 'aug', 'aug7', '11', '13', '5'],
  // plain and over their own notes and the minor 7th
  ...['madd9', '7sus2', '9sus4', '13sus4', 'maj7sus2', 'maj7sus4', '6/9', 'add11', 'm(maj7)', 'm11', 'm13', 'maj11', 'maj13'],
  ...['6sus2', '6sus4', 'm6/9', 'madd11', 'm7add11', '7add11', 'add#11', '6#11', 'add9add11', 'add9#11', 'm(maj9)', 'm(maj13)'],
  ...['m#5', 'm7#5', 'addb6', '6add11', '7#9b13', '7#5b9'],
  ...['(b5)', '7b5', '7b9', '7#9', '7#11', '7b13', 'maj7b5', 'maj7#5', 'maj7#11'],
];

/** A chord's notes as a set of semitones above its root */
const pitches = (intervals: number[]) => new Set(intervals.map((i) => i % 12));
const setKey = (notes: ReadonlySet<number>) => [...notes].sort((a, b) => a - b).join(' ');

const NOTES_BY_KIND = KINDS.map((kind) => ({ kind, notes: pitches(chordNotes(`C${kind}`)!.intervals) }));
/** Kinds that are looked up as another: a 13th's shapes don't need its 9th, which is all these leave out */
const SAME_SHAPES = { '7add13': '13', m7add13: 'm13', maj7add13: 'maj13' };
const KIND_BY_NOTES = new Map([
  ...NOTES_BY_KIND.map(({ kind, notes }) => [setKey(notes), kind] as const),
  ...Object.entries(SAME_SHAPES).map(([written, kind]) => [setKey(pitches(chordNotes(`C${written}`)!.intervals)), kind] as const),
]);

interface Parsed {
  root: string;
  bass: string | null;
  third: number | undefined;
  notes: Set<number>;
  /** Its kind as the server spells it, or undefined if the server has none like it */
  kind: string | undefined;
}

function parse(chord: string): Parsed | null {
  const name = withLetters(chord.trim());
  const parsed = chordNotes(name);
  if (!parsed) return null;
  const bass = parsed.bass === null || parsed.bass === parsed.root ? null : noteName(name.slice(name.lastIndexOf('/') + 1));
  const notes = pitches(parsed.intervals);
  return { root: noteName(name), bass, third: parsed.intervals[1], notes, kind: KIND_BY_NOTES.get(setKey(notes)) };
}

/** The note name `text` starts with, with the plain # and b the server uses. */
function noteName(text: string): string {
  return /^[A-G][#♯b♭]?/.exec(text)![0].replace('♯', '#').replace('♭', 'b');
}

/**
 * Whether `chord` could be one chord's name, so that having no shapes for it is worth reporting: tabs also mark
 * several chords at once, or "no chord" (N.C.)
 */
export function mayBeChord(chord: string): boolean {
  const name = chord.trim();
  return !/\s/.test(name) && !/^N\.?C\.?$/i.test(name);
}

/**
 * The name the server has the chord's shapes under: the same root, notes and bass, spelled its way
 * (C7sus and C7sus4 are both C7sus4). A chord it has no kind for is looked up as it's written.
 */
export function lookupName(chord: string): string {
  const parsed = parse(chord);
  if (parsed?.kind === undefined) return chord.trim();
  return parsed.root + parsed.kind + (parsed.bass ? `/${parsed.bass}` : '');
}

/**
 * Simpler chords to show when there are no shapes for `chord`, best first: without its bass note,
 * then the biggest chords made only of its own notes (Amaj7sus2 → Asus2), then what simplifying
 * chords would make it. Empty if it isn't a chord name.
 */
export function simplerNames(chord: string): string[] {
  const names: string[] = [];
  const parsed = parse(chord);
  if (parsed) {
    const { root, kind, third, notes } = parsed;
    if (kind !== undefined) names.push(root + kind);
    const hasThird = (other: ReadonlySet<number>) => (third !== undefined && other.has(third) ? 1 : 0);
    const inside = NOTES_BY_KIND.filter((other) => other.notes.size < notes.size && [...other.notes].every((n) => notes.has(n)));
    // the sort is stable, so equally good ones stay in the order of KINDS
    inside.sort((a, b) => b.notes.size - a.notes.size || hasThird(b.notes) - hasThird(a.notes));
    names.push(...inside.map((other) => root + other.kind));
  }
  const simplified = parseChord(chord);
  if (simplified) names.push(...simplerQualities(simplified.quality).map((quality) => lookupName(simplified.root + SUFFIX[quality])));
  const own = lookupName(chord);
  return [...new Set(names)].filter((name) => name !== own);
}
