import { describe, expect, it } from 'vitest';
import { isNoChord, KINDS, lookupName, simplerNames } from '../src/model/chordLookup';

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

  it('finds chords that were reported as missing', () => {
    lookups({
      'Fadd#11': 'Fadd#11',
      'Dmadd4': 'Dmadd11',
      'Dm7add4': 'Dm7add11',
      'Dadd4add9': 'Dadd9add11',
      'A6sus': 'A6sus4',
      'Dmmaj7add9': 'Dm(maj9)',
      'GmM13': 'Gm(maj13)',
      'E7+5-9': 'E7#5b9',
      'Aaddb6': 'Aaddb6',
      'Em7/9': 'Em9',
      'D7/9': 'D9',
      'Cadd9/#11': 'Cadd9#11',
      'D#ma7': 'D#maj7',
      'Cma7': 'Cmaj7',
      'Cmadd9': 'Cmadd9',
      'A#º': 'A#dim',
      'Dm#5': 'Dm#5',
      'Emmaj9': 'Em(maj9)',
      'F7M': 'Fmaj7',
      'Cm7M': 'Cm(maj7)',
      'GMA7': 'Gmaj7',
      'BAug': 'Baug',
      'CAdd9': 'Cadd9',
      'FAdd9': 'Fadd9',
      'G7add13': 'G13',
      'Fmaj7add13': 'Fmaj13',
      'Dm7#5': 'Dm7#5',
      'G6add11': 'G6add11',
      Cmajor: 'C',
      Cmajor7: 'Cmaj7',
      Aminor: 'Am',
      'C/G*': 'C/G',
      'Am7**': 'Am7',
    });
  });

  it('reads solfège in capitals', () => {
    lookups({ DO: 'C', SOLm: 'Gm', MI7: 'E7', 'FA#m7': 'F#m7', SIb: 'Bb', 'RE/MI': 'D/E', 'E/SOL#': 'E/G#', 'MIm/LA': 'Em/A', Do: 'Ddim' });
  });

  it('keeps bass notes', () => {
    lookups({ 'D/F#': 'D/F#', 'E7sus/B': 'E7sus4/B', 'C/C': 'C', 'C6/9': 'C6/9', 'Amaj7sus2/E': 'Amaj7sus2/E' });
    lookups({ 'F#mmaj7/E#': 'F#m(maj7)/E#', 'D6add9/A': 'D6/9/A', 'Em7/9/D': 'Em9/D' });
  });

  it('looks up names with no kind as written', () => {
    lookups({ 'N.C.': 'N.C.', 'C13#9': 'C13#9', 'Fm#': 'Fm#', Cfoo: 'Cfoo' });
  });
});

describe('isNoChord', () => {
  it('is only true for no chord', () => {
    for (const chord of ['NC', 'N.C.', 'n.c.', ' NC ']) expect(isNoChord(chord), chord).toBe(true);
    for (const chord of ['F  Cm', 'Cfoo', 'C']) expect(isNoChord(chord), chord).toBe(false);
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
