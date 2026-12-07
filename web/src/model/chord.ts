import { transposeTablature } from './tablature';

/**
 * Chord name transposition. Same results as the Android `Chord.transposeChord`: each part of a
 * slash chord (e.g. G/B) is moved by the given number of half steps, then written with sharps or
 * flats as the user prefers.
 */

const SHARPS = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'];
const FLATS = ['C', 'Db', 'D', 'Eb', 'E', 'F', 'Gb', 'G', 'Ab', 'A', 'Bb', 'B'];
const NATURALS: Record<string, number> = { C: 0, D: 2, E: 4, F: 5, G: 7, A: 9, B: 11 };

/** Splits a chord part into its root semitone and the rest (e.g. "F#m7" → 6, "m7"). */
function splitRoot(part: string): { semitone: number; rest: string } | null {
  const natural = NATURALS[part.charAt(0).toUpperCase()];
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
 * Transposes the tablature fret numbers, chord chart rows and every `{ch:X}` tag in tab content, like
 * the app's `TabContent.transpose`.
 */
export function transposeContent(content: string, halfSteps: number, useFlats: boolean): string {
  return transposeTablature(content, halfSteps, (chord) => transposeChord(chord, halfSteps, useFlats)).replace(CHORD_TAG, (_, chord: string) => `{ch:${transposeChord(chord, halfSteps, useFlats)}}`);
}

/** Keeps the transposition in -11..11, like the app's `% 12`. */
export function normalizeTranspose(halfSteps: number): number {
  return halfSteps % 12;
}
