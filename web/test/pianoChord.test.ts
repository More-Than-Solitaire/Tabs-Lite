import { describe, expect, it } from 'vitest';
import { noteName, pianoVoicings } from '../src/model/pianoChord';

// Cases ported from the app's PianoChordTest.kt
const notes = (chord: string) => {
  const voicing = pianoVoicings(chord)?.[0];
  expect(voicing, `Couldn't parse ${chord}`).toBeTruthy();
  return voicing!.keys.map((k) => noteName(k, false));
};

describe('pianoVoicings', () => {
  it('builds triads', () => {
    expect(notes('C')).toEqual(['C', 'E', 'G']);
    expect(notes('Am')).toEqual(['A', 'C', 'E']);
    expect(notes('Amin')).toEqual(['A', 'C', 'E']);
    expect(notes('A-')).toEqual(['A', 'C', 'E']);
    expect(notes('Bdim')).toEqual(['B', 'D', 'F']);
    expect(notes('Caug')).toEqual(['C', 'E', 'G#']);
    expect(notes('C+')).toEqual(['C', 'E', 'G#']);
    expect(notes('Dsus4')).toEqual(['D', 'G', 'A']);
    expect(notes('Dsus')).toEqual(['D', 'G', 'A']);
    expect(notes('Gsus2')).toEqual(['G', 'A', 'D']);
    expect(notes('A5')).toEqual(['A', 'E']);
    expect(notes('Cmaj')).toEqual(['C', 'E', 'G']);
  });

  it('builds sevenths', () => {
    expect(notes('E7')).toEqual(['E', 'G#', 'B', 'D']);
    expect(notes('F#m7')).toEqual(['F#', 'A', 'C#', 'E']);
    expect(notes('Bbmaj7')).toEqual(['A#', 'D', 'F', 'A']);
    expect(notes('BbM7')).toEqual(['A#', 'D', 'F', 'A']);
    expect(notes('CΔ')).toEqual(['C', 'E', 'G', 'B']);
    expect(notes('Am7b5')).toEqual(['A', 'C', 'D#', 'G']);
    expect(notes('Bø')).toEqual(['B', 'D', 'F', 'A']);
    expect(notes('Bø7')).toEqual(['B', 'D', 'F', 'A']);
    expect(notes('Bdim7')).toEqual(['B', 'D', 'F', 'G#']);
    expect(notes('CmMaj7')).toEqual(['C', 'D#', 'G', 'B']);
    expect(notes('Cm(maj7)')).toEqual(['C', 'D#', 'G', 'B']);
    expect(notes('G7sus4')).toEqual(['G', 'C', 'D', 'F']);
    expect(notes('C7#5')).toEqual(['C', 'E', 'G#', 'A#']);
    expect(notes('Caug7')).toEqual(['C', 'E', 'G#', 'A#']);
    expect(notes('C+7')).toEqual(['C', 'E', 'G#', 'A#']);
    expect(notes('C+9')).toEqual(['C', 'E', 'G#', 'A#', 'D']);
  });

  it('builds sixths and added notes', () => {
    expect(notes('C6')).toEqual(['C', 'E', 'G', 'A']);
    expect(notes('Am6')).toEqual(['A', 'C', 'E', 'F#']);
    expect(notes('Cadd9')).toEqual(['C', 'E', 'G', 'D']);
    expect(notes('Cadd2')).toEqual(['C', 'D', 'E', 'G']);
    expect(notes('Cmadd9')).toEqual(['C', 'D#', 'G', 'D']);
    expect(notes('C6/9')).toEqual(['C', 'E', 'G', 'A', 'D']);
    expect(notes('C69')).toEqual(['C', 'E', 'G', 'A', 'D']);
    expect(notes('Cadd#11')).toEqual(['C', 'E', 'G', 'F#']);
    expect(notes('Caddb6')).toEqual(['C', 'E', 'G', 'G#']);
    expect(notes('C7/9')).toEqual(['C', 'E', 'G', 'A#', 'D']);
    expect(notes('Cadd9/#11')).toEqual(['C', 'E', 'G', 'D', 'F#']);
  });

  it('builds extended chords', () => {
    expect(notes('D9')).toEqual(['D', 'F#', 'A', 'C', 'E']);
    expect(notes('Cmaj9')).toEqual(['C', 'E', 'G', 'B', 'D']);
    expect(notes('Am9')).toEqual(['A', 'C', 'E', 'G', 'B']);
    expect(notes('G13')).toEqual(['G', 'B', 'D', 'F', 'A', 'E']);
    expect(notes('C7#9')).toEqual(['C', 'E', 'G', 'A#', 'D#']);
    expect(notes('C7b9')).toEqual(['C', 'E', 'G', 'A#', 'C#']);
    // #13 is the note a half step above the natural 13th (A), not the 13th itself
    expect(notes('Cmaj7#13')).toEqual(['C', 'E', 'G', 'B', 'A#']);
    expect(notes('Cmaj7b13')).toEqual(['C', 'E', 'G', 'B', 'G#']);
    expect(notes('C11')).toEqual(['C', 'E', 'G', 'A#', 'D', 'F']);
  });

  it('puts slash chord bass notes below the chord', () => {
    const gOverB = pianoVoicings('G/B')!;
    for (const v of gOverB) {
      expect(v.bassKey).toBe(11);
      expect(v.keys.every((k) => k > 11)).toBe(true);
    }
    expect(noteName(gOverB[0].keys[0], false)).toBe('B');
    expect(gOverB[0].inversion).toBe(1);
    expect(pianoVoicings('D/F#')![0].bassKey).toBe(6);
  });

  it('rejects names it does not understand', () => {
    expect(pianoVoicings('H7')).toBeNull();
    expect(pianoVoicings('Cxyz')).toBeNull();
    expect(pianoVoicings('C/xyz')).toBeNull();
  });

  it('rejects malformed numbers without throwing', () => {
    for (const chord of [
      'C12345678901',
      'C7/8',
      'Cadd#',
      'Cm99999999999999999999',
      'Cmaj12345678901',
      'Cadd12345678901',
      'C7b12345678901',
      'C7#12345678901',
      'C+12345678901',
      'C7b9b12345678901',
      'C٧',
      'Cadd٩',
      'C７',
      'C0',
      'Cadd0',
      'Cb0',
      'C7 9 11',
      'C+-',
      'C/C/C',
      'C#b',
      'Cm-',
      'C\u0000',
    ]) {
      expect(pianoVoicings(chord), chord).toBeNull();
    }
  });
});
