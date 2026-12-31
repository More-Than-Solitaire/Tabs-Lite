/**
 * Simplifying chords (D7/G → D), ported from the app's `ChordSimplifier.kt`. Keep the two in step:
 * test/chordSimplify.test.ts has the same cases as `ChordSimplifierTest`.
 */
import { ADDED, AUGMENTED, DIMINISHED, HALF_DIMINISHED, lengthAt, majorLength, MINOR } from './chordSpellings';
import { chordTag, nextChord } from './markup';

/** The kinds of chord simplifying knows, in the order the Customize chips list them. */
export const QUALITIES = [
  'MAJOR',
  'MINOR',
  'DOM7',
  'MIN7',
  'MAJ7',
  'SUS4',
  'SUS2',
  'DIM',
  'AUG',
  'POWER',
  'SIX',
  'MINOR_SIX',
  'ADD9',
  'SEVEN_SUS4',
  'MIN_MAJ7',
  'DIM7',
  'HALF_DIM',
] as const;
export type ChordQuality = (typeof QUALITIES)[number];

/** How each kind is written after its root. */
export const SUFFIX: Record<ChordQuality, string> = {
  MAJOR: '',
  MINOR: 'm',
  DOM7: '7',
  MIN7: 'm7',
  MAJ7: 'maj7',
  SUS4: 'sus4',
  SUS2: 'sus2',
  DIM: 'dim',
  AUG: 'aug',
  POWER: '5',
  SIX: '6',
  MINOR_SIX: 'm6',
  ADD9: 'add9',
  SEVEN_SUS4: '7sus4',
  MIN_MAJ7: 'm(maj7)',
  DIM7: 'dim7',
  HALF_DIM: 'm7b5',
};

/** What each kind is called, what it is and how common it is in songs: the app's `chord_quality_*` and `chord_commonness_*` strings. */
export const QUALITY_INFO: Record<ChordQuality, { name: string; description: string; commonness: string }> = {
  MAJOR: {
    name: 'Major',
    description: 'The root, a major third and a fifth. The bright, settled sound most songs are built on. Simplified chords always keep it.',
    commonness: 'Very common: in most songs.',
  },
  MINOR: {
    name: 'Minor',
    description: 'The root, a minor third and a fifth. Darker or sadder than a major chord.',
    commonness: 'Very common: in most songs.',
  },
  DOM7: {
    name: 'Seventh',
    description: 'A major chord with a minor seventh added. It pulls toward the next chord, and is at home in blues, rock and country.',
    commonness: 'Very common: in most songs.',
  },
  MIN7: {
    name: 'Minor seventh',
    description: 'A minor chord with a minor seventh added. A softer, mellow minor, heard in pop, soul and jazz.',
    commonness: 'Common: in many songs.',
  },
  MAJ7: {
    name: 'Major seventh',
    description: 'A major chord with a major seventh added. Dreamy and smooth, heard in jazz, bossa nova and soft pop.',
    commonness: 'Common: in many songs.',
  },
  SUS4: {
    name: 'Suspended fourth',
    description: 'The third is swapped for a fourth. Sounds open and unfinished, and usually moves back to the major chord.',
    commonness: 'Common: in many songs.',
  },
  SUS2: {
    name: 'Suspended second',
    description: 'The third is swapped for a second. Open and airy, neither major nor minor, and popular in pop and worship music.',
    commonness: 'Common: in many songs.',
  },
  DIM: {
    name: 'Diminished',
    description: 'The root, a minor third and a flat fifth. Tense and unstable, usually played briefly on the way to another chord.',
    commonness: 'Uncommon: in some songs.',
  },
  AUG: {
    name: 'Augmented',
    description: 'The root, a major third and a sharp fifth. Tense and dreamlike, mostly a short passing chord.',
    commonness: 'Rare: in few songs.',
  },
  POWER: {
    name: 'Power chord',
    description: "Just the root and the fifth, with no third, so it's neither major nor minor. A staple of rock and metal guitar.",
    commonness: 'Common: in many songs.',
  },
  SIX: {
    name: 'Sixth',
    description: 'A major chord with a sixth added. Sweet and a little old-fashioned, heard in jazz, swing and 50s pop.',
    commonness: 'Uncommon: in some songs.',
  },
  MINOR_SIX: {
    name: 'Minor sixth',
    description: 'A minor chord with a major sixth added. Moody and mysterious, mostly in jazz and film music.',
    commonness: 'Rare: in few songs.',
  },
  ADD9: {
    name: 'Added ninth',
    description: 'A major chord with a ninth added. A richer, shimmering major, heard in pop, rock and worship music.',
    commonness: 'Common: in many songs.',
  },
  SEVEN_SUS4: {
    name: 'Seventh suspended fourth',
    description: 'A seventh chord with the third swapped for a fourth. Usually leads into the seventh or major chord, in rock, funk and gospel.',
    commonness: 'Uncommon: in some songs.',
  },
  MIN_MAJ7: {
    name: 'Minor major seventh',
    description: 'A minor chord with a major seventh added. Dark and dramatic, like a spy film theme, and seldom heard outside jazz.',
    commonness: 'Rare: in few songs.',
  },
  DIM7: {
    name: 'Diminished seventh',
    description: 'A diminished chord with a diminished seventh added. Very tense, used as a passing chord in classical music, jazz and ragtime.',
    commonness: 'Uncommon: in some songs.',
  },
  HALF_DIM: {
    name: 'Half-diminished',
    description: 'A diminished chord with a minor seventh added. Mostly in jazz, on the way to a seventh chord.',
    commonness: 'Uncommon: in some songs.',
  },
};

/** The simpler kind a chord becomes when its own kind isn't kept. Every chain ends at MAJOR. */
const FALLBACK: Record<ChordQuality, ChordQuality | null> = {
  MAJOR: null,
  MINOR: 'MAJOR',
  DOM7: 'MAJOR',
  MIN7: 'MINOR',
  MAJ7: 'MAJOR',
  SUS4: 'MAJOR',
  SUS2: 'MAJOR',
  DIM: 'MINOR',
  AUG: 'MAJOR',
  POWER: 'MAJOR',
  SIX: 'MAJOR',
  MINOR_SIX: 'MINOR',
  ADD9: 'MAJOR',
  SEVEN_SUS4: 'SUS4',
  MIN_MAJ7: 'MINOR',
  DIM7: 'DIM',
  HALF_DIM: 'MIN7',
};

/**
 * Which chords simplifying keeps, like the app's `ChordProfile`: kinds not in `kept` become a
 * simpler kind, slash bass notes are dropped unless `keepBass`, extensions and alterations are
 * dropped unless `keepExtras`, and with `removeRepeats` a chord that's the same as the one before
 * it on its line is removed.
 */
export interface ChordProfile {
  kept: ReadonlySet<ChordQuality>;
  keepBass: boolean;
  keepExtras: boolean;
  removeRepeats: boolean;
}

/** The levels of the simplify slider go from 0 (majors only) to this (every chord as written). */
export const ORIGINAL_LEVEL = 4;

export const LEVEL_NAMES = ['Majors only', 'Majors and minors', 'Sevenths and suspended', 'All but rare chords', 'Original chords'];
export const LEVEL_DESCRIPTIONS = [
  "Major chords only. Minor chords become major, so some won't match the song.",
  'Chords become major or minor: Am7 becomes Am, and D7/G becomes D.',
  'Also keeps 7, m7 and sus chords. Bigger chords are cut down (G9 becomes G7) and bass notes are dropped (D7/G becomes D7).',
  'Also keeps the bass notes of slash chords like D/F#.',
  'Chords are shown as written.',
];
/** A couple of words for the button that opens the simplify dialog */
export const LEVEL_SHORT_NAMES = ['Majors only', 'Maj & min', '7ths & sus', 'All but rare', 'Original'];
/** The chord each level but the last adds to the one before it, which labels its stop on the slider */
export const LEVEL_EXAMPLES = ['A', 'Am', 'A7', 'D/F#'];

const ORIGINAL: ChordProfile = { kept: new Set(QUALITIES), keepBass: true, keepExtras: true, removeRepeats: false };

/** The chords a level of the simplify slider keeps. */
export function profileForLevel(level: number): ChordProfile {
  const majorsAndMinors: ChordQuality[] = ['MAJOR', 'MINOR'];
  const sevenths: ChordQuality[] = [...majorsAndMinors, 'DOM7', 'MIN7', 'SUS4', 'SEVEN_SUS4'];
  const profile = (kept: ChordQuality[], keepBass: boolean): ChordProfile => ({ kept: new Set(kept), keepBass, keepExtras: false, removeRepeats: true });
  switch (level) {
    case 0:
      return profile(['MAJOR'], false);
    case 1:
      return profile(majorsAndMinors, false);
    case 2:
      return profile(sevenths, false);
    case 3:
      return profile(sevenths, true);
    default:
      return ORIGINAL;
  }
}

/** A Pro user's changes to the chords a slider level keeps, like the app's `ChordCustomization`. */
export interface ChordCustomization {
  added: ChordQuality[];
  removed: ChordQuality[];
  /** Whether to keep slash bass notes, or null to do what the slider level does. */
  keepBass: boolean | null;
  /** Whether to keep repeated chords, or null to do what the slider level does (only every chord as written keeps them). */
  keepRepeats: boolean | null;
}

export const NO_CUSTOMIZATION: ChordCustomization = { added: [], removed: [], keepBass: null, keepRepeats: null };

export function applyCustomization(customization: ChordCustomization, base: ChordProfile): ChordProfile {
  const kept = new Set(base.kept);
  customization.added.forEach((q) => kept.add(q));
  customization.removed.forEach((q) => kept.delete(q));
  kept.add('MAJOR');
  const keepBass = customization.keepBass ?? base.keepBass;
  const removeRepeats = customization.keepRepeats === null ? base.removeRepeats : !customization.keepRepeats;
  return { ...base, kept, keepBass, removeRepeats };
}

/** Whether these change what slider `level` keeps, like the app's `ChordCustomization.changes`. */
export function customizes(customization: ChordCustomization, level: number): boolean {
  const base = profileForLevel(level);
  return !sameProfile(applyCustomization(customization, base), base);
}

/** These changes, with `quality` kept or not. */
export function withQuality(customization: ChordCustomization, quality: ChordQuality, keep: boolean): ChordCustomization {
  const added = customization.added.filter((q) => q !== quality);
  const removed = customization.removed.filter((q) => q !== quality);
  return keep ? { ...customization, added: [...added, quality], removed } : { ...customization, added, removed: [...removed, quality] };
}

/** The chords to show for a slider level, with the user's changes if they have them (and Pro). Null means every chord as written. */
export function effectiveProfile(level: number, customization: ChordCustomization | null): ChordProfile | null {
  const base = profileForLevel(level);
  const profile = customization ? applyCustomization(customization, base) : base;
  return sameProfile(profile, ORIGINAL) ? null : profile;
}

function sameSet<T>(a: ReadonlySet<T>, b: ReadonlySet<T>): boolean {
  return a.size === b.size && [...a].every((x) => b.has(x));
}

function sameProfile(a: ChordProfile, b: ChordProfile): boolean {
  return sameSet(a.kept, b.kept) && a.keepBass === b.keepBass && a.keepExtras === b.keepExtras && a.removeRepeats === b.removeRepeats;
}

export interface ParsedChord {
  root: string;
  suffix: string;
  quality: ChordQuality;
  bass: string | null;
  /** False when the name has more than its kind says (extensions, alterations, added notes). */
  exact: boolean;
}

/** `quality` and the simpler kinds it falls back to, in order. */
export function simplerQualities(quality: ChordQuality): ChordQuality[] {
  const next = FALLBACK[quality];
  return next ? [quality, ...simplerQualities(next)] : [quality];
}

/** `chord` simplified to what `profile` keeps. Names that aren't chords (N.C., text) are returned as they are. */
export function simplifyChord(chord: string, profile: ChordProfile): string {
  const parsed = parseChord(chord);
  if (!parsed) return chord;
  let quality = parsed.quality;
  while (!profile.kept.has(quality)) {
    const next = FALLBACK[quality];
    if (!next) break;
    quality = next;
  }
  const bass = profile.keepBass ? parsed.bass : null;
  const asWritten = quality === parsed.quality && (parsed.exact || profile.keepExtras);
  if (asWritten && bass === parsed.bass) return chord;
  return parsed.root + (asWritten ? parsed.suffix : SUFFIX[quality]) + (bass ? `/${bass}` : '');
}

/** The note name (C, F#, Bb) at the start of `text`, or null if it doesn't start with one. */
function noteAt(text: string): string | null {
  const letter = text.charAt(0);
  if (letter < 'A' || letter > 'G' || letter === '') return null;
  const accidental = text.charAt(1);
  return accidental !== '' && '#b♯♭'.includes(accidental) ? text.substring(0, 2) : letter;
}

/** The root, kind and bass note of `chord`, or null if it isn't a chord name this understands. */
export function parseChord(chord: string): ParsedChord | null {
  const name = chord.trim();
  const root = noteAt(name);
  if (!root) return null;
  let suffix = name.substring(root.length);
  let bass: string | null = null;
  const slash = suffix.lastIndexOf('/');
  if (slash >= 0) {
    const after = suffix.substring(slash + 1).trim();
    if (after !== '' && noteAt(after)?.length === after.length) {
      bass = after;
      suffix = suffix.substring(0, slash);
    }
  }
  const classified = classify(suffix);
  if (!classified) return null;
  return { root, suffix, quality: classified.quality, bass, exact: classified.exact };
}

type Triad = 'major' | 'minor' | 'dim' | 'halfDim' | 'aug' | 'power';

/** The kind of chord the suffix after a root describes, and whether it describes nothing more. */
function classify(suffix: string): { quality: ChordQuality; exact: boolean } | null {
  const s = suffix.replace(/[() ,]/g, '');
  let i = 0;
  const skip = (length: number): boolean => {
    i += length;
    return length > 0;
  };
  const eat = (...tokens: string[]): boolean => skip(lengthAt(tokens, s, i));
  const eatMajor = (): boolean => skip(majorLength(s, i));
  const number = (): number | null => {
    const start = i;
    while (i < s.length && s[i] >= '0' && s[i] <= '9') i++;
    return i > start ? Number(s.substring(start, i)) : null;
  };
  const isDigit = (c: string | undefined) => c !== undefined && c >= '0' && c <= '9';

  let triad: Triad = 'major';
  let majorSeventh = false;
  let extension: number | null = null;
  let six = false;
  let sus: number | null = null;
  let add9 = false;
  let flatFive = false;
  let extras = false;

  if (eatMajor()) majorSeventh = true;
  else if (eat(...MINOR)) triad = 'minor';
  else if (eat(...DIMINISHED)) triad = 'dim';
  else if (eat(...HALF_DIMINISHED)) triad = 'halfDim';
  else if (eat(...AUGMENTED, '+')) triad = 'aug';
  // a minor chord's major seventh: m(maj7), mM7
  if (triad === 'minor' && eatMajor()) majorSeventh = true;

  while (i < s.length) {
    if (isDigit(s[i])) {
      const n = number();
      if (n === 7 || n === 9 || n === 11 || n === 13) {
        if (extension === null) {
          extension = n;
          if (n !== 7) extras = true;
        } else extras = true;
      } else if (n === 6) six = true;
      else if (n === 69) {
        six = true;
        extras = true;
      } else if (n === 5) {
        if (triad === 'major' && !majorSeventh && extension === null && !six && i === s.length) triad = 'power';
        else extras = true;
      } else if (n === 2) add9 = true;
      else if (n === 4) sus = 4;
      else return null;
    } else if (eat('sus')) sus = number() ?? 4;
    else if (eat(...ADDED)) {
      const altered = eat('b', '#');
      const n = number();
      if (n === null) return null;
      if (!altered && (n === 9 || n === 2)) add9 = true;
      else extras = true;
    } else if (eat('no', 'omit')) {
      if (number() === null) return null;
      extras = true;
    } else if (eat('alt', 'aug')) extras = true;
    else if (eatMajor()) {
      majorSeventh = true;
      if (!isDigit(s[i])) extension = extension ?? 7;
    } else if (eat('b', '-', '♭')) {
      const n = number();
      if (n === null) return null;
      if (n === 5) flatFive = true;
      else extras = true;
    } else if (eat('#', '♯')) {
      if (number() === null) return null;
      extras = true;
    } else if (eat('+')) {
      // without a number it means augmented (C7+)
      number();
      extras = true;
    } else if (eat('/')) {
      // an altered number (the #11 of Cadd9/#11) is read as it is without the slash
      if (number() !== null) extras = true;
      else if (!/^[#b+-][0-9]/.test(s.slice(i))) return null;
    } else return null;
  }

  // "Cmaj" and "CM" are plain major chords; "CΔ" and "C^" are major sevenths
  if (majorSeventh && triad === 'major' && extension === null && !six && (s.startsWith('Δ') || s.startsWith('^'))) extension = 7;
  if (add9 && (extension !== null || six || sus !== null || triad !== 'major')) extras = true;

  let quality: ChordQuality;
  if (triad === 'halfDim' || (triad === 'minor' && extension !== null && flatFive)) quality = 'HALF_DIM';
  else if (triad === 'dim') quality = extension !== null ? 'DIM7' : 'DIM';
  else if (triad === 'aug') quality = extension === null ? 'AUG' : majorSeventh ? 'MAJ7' : 'DOM7';
  else if (sus !== null) quality = extension !== null ? 'SEVEN_SUS4' : sus === 2 ? 'SUS2' : 'SUS4';
  else if (triad === 'minor') quality = majorSeventh && extension !== null ? 'MIN_MAJ7' : extension !== null ? 'MIN7' : six ? 'MINOR_SIX' : 'MINOR';
  else if (triad === 'power') quality = 'POWER';
  else if (extension !== null) quality = majorSeventh ? 'MAJ7' : 'DOM7';
  else if (six) quality = 'SIX';
  else if (add9) quality = 'ADD9';
  else quality = 'MAJOR';

  if (flatFive && quality !== 'HALF_DIM') extras = true;
  if (triad === 'aug' && quality !== 'AUG') extras = true; // C+7 is more than a C7
  if (sus === 2 && quality === 'SEVEN_SUS4') extras = true;
  if (six && quality !== 'SIX' && quality !== 'MINOR_SIX') extras = true;
  return { quality, exact: !extras };
}

/** Tab content with simpler chords */
export interface SimplifiedContent {
  content: string;
  /** For each chord in `content` in order, the chord it's shown in place of, or null if it's as written */
  originals: (string | null)[];
}

/**
 * Simplifies the chords in tab content, like the app's `TabContent.simplify`. With
 * `profile.removeRepeats`, a chord that's the same as the chord before it on its line is removed.
 */
export function simplifyContent(content: string, profile: ChordProfile): SimplifiedContent {
  const originals: (string | null)[] = [];
  const simplifyLine = (line: string) => {
    let previous: string | null = null;
    let text = '';
    let i = 0;
    // found as parseTabContent finds them, so `originals` has one for each it finds
    for (let m = nextChord(line, i); m; m = nextChord(line, i)) {
      text += line.substring(i, m.start);
      i = m.end;
      const chord = simplifyChord(m.chord, profile);
      if (profile.removeRepeats && chord === previous) continue;
      previous = chord;
      originals.push(chord === m.chord ? null : m.chord);
      text += chordTag(chord);
    }
    return text + line.substring(i);
  };
  return { content: content.split('\n').map(simplifyLine).join('\n'), originals };
}
