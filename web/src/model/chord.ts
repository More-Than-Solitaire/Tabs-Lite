import { transposeTablature } from './tablature';

/**
 * Chord name transposition. Same results as the Android `Chord.transposeChord`: each part of a
 * slash chord (e.g. G/B) is moved by the given number of half steps, then written with sharps or
 * flats as the user prefers.
 */

const SHARPS = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'];
const FLATS = ['C', 'Db', 'D', 'Eb', 'E', 'F', 'Gb', 'G', 'Ab', 'A', 'Bb', 'B'];
const NATURALS: Record<string, number> = { C: 0, D: 2, E: 4, F: 5, G: 7, A: 9, B: 11 };

/**
 * Splits a chord part into its root semitone and the rest (e.g. "F#m7" → 6, "m7"). A German H is
 * read as B, so it transposes and finds chord shapes.
 */
function splitRoot(part: string): { semitone: number; rest: string } | null {
  const natural = part.charAt(0) === 'H' ? NATURALS.B : NATURALS[part.charAt(0).toUpperCase()];
  if (natural === undefined) return null;
  const accidental = part.charAt(1);
  if (accidental === '#') return { semitone: (natural + 1) % 12, rest: part.substring(2) };
  // Lowercase 'b' only: a capital B after the root would be a different chord
  if (accidental === 'b') return { semitone: (natural + 11) % 12, rest: part.substring(2) };
  return { semitone: natural, rest: part.substring(1) };
}

export function transposeChord(chord: string, halfSteps: number, useFlats: boolean): string {
  const names = useFlats ? FLATS : SHARPS;
  return chord
    .split('/')
    .map((part) => {
      const root = splitRoot(part);
      if (!root) return part; // e.g. "N.C." or an empty part
      const semitone = (((root.semitone + halfSteps) % 12) + 12) % 12;
      return names[semitone] + root.rest;
    })
    .join('/');
}

/** The same chord spelled the other way (A#m ↔ Bbm), or null if it has no accidental. */
export function enharmonic(chord: string): string | null {
  const sharp = transposeChord(chord, 0, false);
  const flat = transposeChord(chord, 0, true);
  if (sharp === flat) return null;
  return chord === sharp ? flat : sharp;
}

const CHORD_TAG = /\{ch:([^}]+?)\}/g;

/**
 * Transposes the tablature fret numbers and every `{ch:X}` tag in tab content, like
 * `TabViewModel.transposedContentString`.
 */
export function transposeContent(content: string, halfSteps: number, useFlats: boolean): string {
  return transposeTablature(content, halfSteps).replace(CHORD_TAG,(_, chord: string) => `{ch:${transposeChord(chord, halfSteps, useFlats)}}`);
}

/**
 * How chord and note names are shown, like the app's `ChordNotation`. Only changes what's drawn:
 * tab content, transposing and chord lookups always use English names.
 * - `english`: C D E F G A B
 * - `german`: B is written H, and the note between A and H (Bb or A#) is written B
 * - `solfege`: Do Re Mi Fa Sol La Si, keeping the accidental and the rest (Fa#m7, Sib/Re)
 */
export type ChordNotation = 'english' | 'german' | 'solfege';

const SOLFEGE: Record<string, string> = { C: 'Do', D: 'Re', E: 'Mi', F: 'Fa', G: 'Sol', A: 'La', B: 'Si' };

function displayPart(part: string, notation: ChordNotation): string {
  const letter = part.charAt(0);
  const natural = NATURALS[letter]; // uppercase only, like the app
  if (natural === undefined) return part;
  const accidental = part.charAt(1) === '#' || part.charAt(1) === 'b' ? part.charAt(1) : '';
  const rest = part.substring(1 + accidental.length);
  if (notation === 'solfege') return SOLFEGE[letter] + accidental + rest;
  if (notation === 'german') {
    const semitone = (natural + (accidental === '#' ? 1 : accidental === 'b' ? -1 : 0) + 12) % 12;
    if (semitone === 10) return 'B' + rest; // Bb and A# are both B
    if (letter === 'B' && !accidental) return 'H' + rest;
  }
  return part;
}

/**
 * [chord] (an English chord like Bbm7/D, or a note like F#) written in [notation], like the app's
 * `ChordNotation.display`. Anything that isn't a chord, like N.C., is left as it is.
 */
export function displayChord(chord: string, notation: ChordNotation): string {
  if (notation === 'english') return chord;
  return chord
    .split('/')
    .map((part) => displayPart(part, notation))
    .join('/');
}

/** Keeps the transposition in -11..11, like the app's `% 12`. */
export function normalizeTranspose(halfSteps: number): number {
  return halfSteps % 12;
}
