/** Note names as chord names spell them, shared by the modules that read or write chords. */

/** Semitones above C of each natural note */
export const NATURALS: Record<string, number> = { C: 0, D: 2, E: 4, F: 5, G: 7, A: 9, B: 11 };

const SHARPS = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'];
const FLATS = ['C', 'Db', 'D', 'Eb', 'E', 'F', 'Gb', 'G', 'Ab', 'A', 'Bb', 'B'];

/** The twelve notes from C, by semitone, written with flats or with sharps. */
export function noteNames(useFlats: boolean): readonly string[] {
  return useFlats ? FLATS : SHARPS;
}

/** `semitones` as a pitch class: from 0 to 11, whole octaves left out, also for a negative number. */
export function mod12(semitones: number): number {
  return ((semitones % 12) + 12) % 12;
}

/** A solfège note in capitals, starting a chord name or its bass; FAug and FAdd9 are F chords */
const SOLFEGE = /(^|\/)(DO|RE|MI|FA(?!ug|dd)|SOL|LA|SI)/g;
const SOLFEGE_LETTERS: Record<string, string> = { DO: 'C', RE: 'D', MI: 'E', FA: 'F', SOL: 'G', LA: 'A', SI: 'B' };

/** A chord name with solfège notes in capitals as letters (SOLm/RE is Gm/D). Only capitals, since Do is a D diminished. */
export function withLetters(chord: string): string {
  return chord.replace(SOLFEGE, (_, before: string, note: string) => before + SOLFEGE_LETTERS[note]);
}
