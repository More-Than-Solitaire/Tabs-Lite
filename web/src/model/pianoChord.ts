/**
 * Piano voicings worked out from chord names, ported from the app's `PianoChord.kt` so piano
 * chords need no backend data.
 */
import { NATURALS, noteNames, withLetters } from './noteNames';

export interface PianoVoicing {
  chord: string;
  /** Keys to press, as semitones from the C at the left edge of the keyboard, ascending */
  keys: number[];
  /** Bass note for slash chords, below every key in `keys`, or null */
  bassKey: number | null;
  /** 0 for root position, 1 for first inversion, … */
  inversion: number;
}

/** How a chord says "major", as in the app's `PianoChord`; `ma` counts too, before a number */
const MAJOR_MARKS = ['major', 'Major', 'maj', 'Maj', 'MAJ', 'Ma', 'M', 'Δ', '^'];
/** The semitones above the root of a number after "add" or a slash */
const ADDED: Record<number, number> = { 2: 2, 4: 5, 6: 9, 9: 14, 11: 17, 13: 9 };
const MAX_NOTES_FOR_INVERSIONS = 4;

export function allKeys(v: PianoVoicing): number[] {
  return v.bassKey === null ? v.keys : [v.bassKey, ...v.keys];
}

export interface ChordNotes {
  /** The root's semitone above C */
  root: number;
  /** The bass note of a slash chord, or null */
  bass: number | null;
  /** The chord's notes in semitones above its root, starting with 0 for the root */
  intervals: number[];
}

/** The notes of a chord name like Am7, G/B or F#m7b5, or null if not understood. */
export function chordNotes(chordName: string): ChordNotes | null {
  // tabs mark a chord with a trailing * to point to a note about it, which isn't part of its name
  const name = withLetters(chordName.trim()).replace(/\*+$/, '').replace('6/9', '69');
  // a slash before a number adds to the chord (Em7/9, Cadd9/#11), so only one before anything else is a bass note's
  const slash = name.search(/\/(?![#b+-]?[0-9])/);
  const chordPart = slash >= 0 ? name.slice(0, slash) : name;

  let bass: number | null = null;
  if (slash >= 0) {
    const note = parseNote(name, slash + 1);
    if (!note || slash + 1 + note[1] !== name.length) return null;
    bass = note[0];
  }

  const root = parseNote(chordPart, 0);
  if (!root) return null;
  const intervals = parseIntervals(chordPart.slice(root[1]));
  if (!intervals) return null;
  return { root: root[0], bass, intervals };
}

/** Voicings for a chord name (root position first), or null if not understood. */
export function pianoVoicings(chordName: string): PianoVoicing[] | null {
  const notes = chordNotes(chordName);
  if (!notes) return null;
  const { root, bass, intervals } = notes;

  const chordOffset = bass !== null ? 12 : 0;
  const rootPosition = intervals.map((i) => i + root + chordOffset).sort((a, b) => a - b);
  const inversionCount = rootPosition.length <= MAX_NOTES_FOR_INVERSIONS ? rootPosition.length : 1;

  const voicings: PianoVoicing[] = [];
  for (let inversion = 0; inversion < inversionCount; inversion++) {
    let keys = [...rootPosition.slice(inversion), ...rootPosition.slice(0, inversion).map((k) => k + 12)].sort((a, b) => a - b);
    if (bass === null) {
      const shift = Math.floor(keys[0] / 12) * 12;
      keys = keys.map((k) => k - shift);
    }
    voicings.push({ chord: chordName, keys, bassKey: bass, inversion });
  }

  if (bass !== null) {
    const match = voicings.findIndex((v) => v.keys[0] % 12 === bass);
    if (match > 0) return [voicings[match], ...voicings.filter((_, i) => i !== match)];
  }
  return voicings;
}

export function noteName(key: number, useFlats: boolean): string {
  return noteNames(useFlats)[((key % 12) + 12) % 12];
}

function parseNote(text: string, start: number): [number, number] | null {
  const natural = NATURALS[text.charAt(start)];
  if (natural === undefined) return null;
  const accidental = text.charAt(start + 1);
  if (accidental === '#' || accidental === '♯') return [(natural + 1) % 12, 2];
  if (accidental === 'b' || accidental === '♭') return [(natural + 11) % 12, 2];
  return [natural, 1];
}

function parseIntervals(rawSuffix: string): number[] | null {
  const suffix = rawSuffix.replace(/[() ,]/g, '');
  let third: number | null = 4;
  let fifth: number | null = 7;
  let seventh: number | null = null;
  let diminished = false;
  let hasExtension = false;
  const extras: number[] = [];
  let i = 0;
  const at = (token: string) => suffix.startsWith(token, i);
  const seventhInterval = (major: boolean) => (major ? 11 : diminished ? 9 : 10);

  const applyExtension = (n: number, major: boolean): boolean => {
    switch (n) {
      case 2:
        extras.push(2);
        break;
      case 4:
        third = 5;
        break;
      case 5:
        third = null;
        break;
      case 6:
        extras.push(9);
        break;
      case 69:
        extras.push(9, 14);
        break;
      case 7:
        seventh = seventhInterval(major);
        break;
      case 9:
        seventh = seventhInterval(major);
        extras.push(14);
        break;
      case 11:
        seventh = seventhInterval(major);
        extras.push(14, 17);
        break;
      case 13:
        seventh = seventhInterval(major);
        extras.push(14, 21);
        break;
      default:
        return false;
    }
    hasExtension = true;
    return true;
  };

  const readNumber = (): number | null => {
    const digits = /^\d+/.exec(suffix.slice(i))?.[0];
    if (!digits) return null;
    i += digits.length;
    return Number(digits);
  };

  // "ma" only counts before a number (Cma7), or Cmadd9 would be read as major
  const atMa = () => /^(ma|MA)[0-9]/.test(suffix.slice(i));

  if (atMa() || MAJOR_MARKS.some(at)) {
    // major extension, handled in the loop
  } else if (at('minor')) {
    third = 3;
    i += 5;
  } else if (at('min')) {
    third = 3;
    i += 3;
  } else if (at('mi')) {
    third = 3;
    i += 2;
  } else if (at('m') || at('-')) {
    third = 3;
    i += 1;
  } else if (at('dim')) {
    third = 3;
    fifth = 6;
    diminished = true;
    i += 3;
  } else if (at('°') || at('º') || at('o')) {
    third = 3;
    fifth = 6;
    diminished = true;
    i += 1;
  } else if (at('ø')) {
    third = 3;
    fifth = 6;
    seventh = 10;
    i += 1;
  } else if (at('aug') || at('Aug')) {
    fifth = 8;
    i += 3;
  } else if (at('+') && ['', '7', '9', '11', '13'].includes(/^\d*/.exec(suffix.slice(i + 1))![0])) {
    // augmented, or an augmented seventh, ninth, ... (C+7 is Caug7). C+5 is read in the loop.
    fifth = 8;
    i += 1;
  }

  while (i < suffix.length) {
    if (at('add') || at('Add')) {
      i += 3;
      const shift = at('b') ? -1 : at('#') ? 1 : 0;
      if (shift) i += 1;
      const added = ADDED[readNumber() ?? -1];
      if (added === undefined) return null;
      extras.push(added + shift);
    } else if (at('/')) {
      i += 1;
      // an altered number (the #11 of Cadd9/#11) is read as it is without the slash
      if (/\d/.test(suffix.charAt(i))) {
        const added = ADDED[readNumber()!];
        if (added === undefined) return null;
        extras.push(added);
      }
    } else if (at('sus')) {
      i += 3;
      const c = suffix.charAt(i);
      if (c === '2') {
        i += 1;
        third = 2;
      } else if (c === '4') {
        i += 1;
        third = 5;
      } else third = 5;
    } else if (at('no3')) {
      third = null;
      i += 3;
    } else if (at('no5')) {
      fifth = null;
      i += 3;
    } else if (!hasExtension && (atMa() || MAJOR_MARKS.some(at))) {
      const isDelta = at('Δ') || at('^');
      i += atMa() ? 2 : MAJOR_MARKS.find(at)!.length;
      const n = readNumber();
      if (n !== null) {
        if (!applyExtension(n, true)) return null;
      } else if (isDelta) applyExtension(7, true);
    } else if (!hasExtension && /\d/.test(suffix.charAt(i))) {
      const n = readNumber()!;
      // a major seventh is also written after its number (C7M)
      const major = at('M');
      if (major) i += 1;
      if (!applyExtension(n, major)) return null;
    } else if (at('b') || at('-') || at('#') || at('+')) {
      const sign = suffix.charAt(i);
      const flat = sign === 'b' || sign === '-';
      i += 1;
      const n = readNumber();
      if (n === 5) fifth = flat ? 6 : 8;
      else if (n === 9) extras.push(flat ? 13 : 15);
      else if (n === 11) extras.push(flat ? 16 : 18);
      else if (n === 13) extras.push(flat ? 20 : 22);
      else if (n === null) {
        // a trailing + means augmented; a trailing # is a misplaced sharp (Fm# for F#m)
        if (sign === '+') fifth = 8;
        else return null;
      } else return null;
    } else if (at('aug')) {
      fifth = 8;
      i += 3;
    } else return null;
  }

  const intervals = [0, third, fifth, seventh, ...extras].filter((x): x is number => x !== null);
  const seen = new Set<number>();
  return intervals.filter((x) => {
    const pc = x % 12;
    if (seen.has(pc)) return false;
    seen.add(pc);
    return true;
  });
}
