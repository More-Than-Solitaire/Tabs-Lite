/** Note names as chord names spell them, shared by the modules that read or write chords. */

/** Semitones above C of each natural note */
export const NATURALS: Record<string, number> = { C: 0, D: 2, E: 4, F: 5, G: 7, A: 9, B: 11 };

const SHARPS = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'];
const FLATS = ['C', 'Db', 'D', 'Eb', 'E', 'F', 'Gb', 'G', 'Ab', 'A', 'Bb', 'B'];

/** The twelve notes from C, by semitone, written with flats or with sharps. */
export function noteNames(useFlats: boolean): readonly string[] {
  return useFlats ? FLATS : SHARPS;
}
