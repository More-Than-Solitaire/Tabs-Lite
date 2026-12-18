import { describe, expect, it } from 'vitest';
import { KINDS, lookupName, simplerNames } from '../src/model/chordLookup';

// The same cases as the app's ChordLookupTest.kt
const lookups = (expected: Record<string, string>) => {
  expect(Object.fromEntries(Object.keys(expected).map((chord) => [chord, lookupName(chord)]))).toEqual(expected);
};

describe('lookupName', () => {
  it('keeps every kind the server has', () => {
    // two kinds with the same notes would be looked up as one of them, and Ab5 is an Ab power chord
    for (const root of ['C', 'F#', 'Ab']) {
      for (const kind of KINDS) expect(lookupName(root + kind)).toBe(root + kind);
    }
  });

  it('spells chords as the server does', () => {
    lookups({
      E7sus: 'E7sus4',
      Csus: 'Csus4',
      CM7: 'Cmaj7',
      'CΔ': 'Cmaj7',
      Cmaj: 'C',
      'C-7': 'Cm7',
      Bbmin7: 'Bbm7',
      D2: 'Dadd9',
      'C°7': 'Cdim7',
      'Cø': 'Cm7b5',
      'C+': 'Caug',
      'C7#5': 'Caug7',
      'C+7': 'Caug7',
      'Cm(maj7)': 'Cm(maj7)',
      CmM7: 'Cm(maj7)',
      C69: 'C6/9',
      'D#b5': 'D#(b5)',
      Amaj7sus2: 'Amaj7sus2',
      'F♯m': 'F#m',
    });
  });

  it('keeps bass notes', () => {
    lookups({ 'D/F#': 'D/F#', 'E7sus/B': 'E7sus4/B', 'C/C': 'C', 'C6/9': 'C6/9', 'Amaj7sus2/E': 'Amaj7sus2/E' });
  });

  it('looks up names with no kind as written', () => {
    lookups({ 'N.C.': 'N.C.', 'C7#9b13': 'C7#9b13', Cfoo: 'Cfoo' });
  });
});

describe('simplerNames', () => {
  it("starts with chords that only have the chord's own notes", () => {
    const simplest = (chord: string) => simplerNames(chord)[0];
    expect(simplest('Amaj7sus2')).toBe('Asus2');
    expect(simplest('Amaj7sus2/E')).toBe('Amaj7sus2');
    expect(simplest('C7#9')).toBe('C7');
    expect(simplest('C7#9b13')).toBe('C7#9');
    expect(simplest('Cm(maj7)')).toBe('Cm');
    expect(simplest('D/F#')).toBe('D');
    expect(simplest('C9sus4')).toBe('C7sus4');
  });

  it('simplifies as a last resort', () => {
    // no chord fits inside C(b5), so it's what the simplify slider makes it
    expect(simplerNames('C(b5)')).toEqual(['C']);
    expect(simplerNames('N.C.')).toEqual([]);
    expect(simplerNames('C')).toEqual(['C5']);
  });
});
