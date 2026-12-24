import { describe, expect, it } from 'vitest';
import { chordColumns, chordSuggestions, shiftChords } from '../src/model/tabDocument';

// Ported from the app's tests.

describe('tabDocument', () => {
  it('shifts a chord when typing before it', () => {
    expect(shiftChords('hello world', 'hello big world', [{ offset: 6, name: 'G' }])).toEqual([{ offset: 10, name: 'G' }]);
  });

  it('keeps a chord when typing after it', () => {
    expect(shiftChords('hello world', 'hello world!', [{ offset: 0, name: 'C' }])).toEqual([{ offset: 0, name: 'C' }]);
  });

  it('puts text typed at the end under a trailing chord', () => {
    expect(shiftChords('Even if the ', 'Even if the s', [{ offset: 12, name: 'F' }])).toEqual([{ offset: 12, name: 'F' }]);
  });

  it('moves chords over deleted characters to the edit start', () => {
    const chords = [
      { offset: 3, name: 'G' },
      { offset: 5, name: 'D' },
    ];
    expect(shiftChords('abcdef', 'abf', chords)).toEqual([
      { offset: 2, name: 'G' },
      { offset: 2, name: 'D' },
    ]);
  });

  it('suggests used chords first, then common ones, by prefix', () => {
    expect(chordSuggestions('', ['Am', 'F']).slice(0, 4)).toEqual(['Am', 'F', 'C', 'D']);
    expect(chordSuggestions('', [])).toHaveLength(18);
    expect(chordSuggestions('bb', [])).toEqual(['Bb', 'Bbm', 'Bb7', 'Bbm7', 'Bbmaj7', 'Bbsus2', 'Bbsus4', 'Bbadd9', 'Bbdim', 'Bbaug']);
    expect(chordSuggestions(' f#m', ['F#m7b5'])).toEqual(['F#m7b5', 'F#m', 'F#m7', 'F#maj7']);
  });
});

describe('chordColumns', () => {
  it('keeps chords above their offsets when there is room', () => {
    expect(chordColumns([{ offset: 0, name: 'Em7' }, { offset: 10, name: 'G' }])).toEqual([0, 10]);
  });

  it('moves crowded chords right so they do not overlap', () => {
    // {ch:Em7}   {ch:G}   {ch:Dsus4}   {ch:A7sus4}  x4
    const chords = [
      { offset: 0, name: 'Em7' },
      { offset: 3, name: 'G' },
      { offset: 6, name: 'Dsus4' },
      { offset: 9, name: 'A7sus4' },
    ];
    expect(chordColumns(chords)).toEqual([0, 4, 6, 12]);
  });

  it('follows characters wider than a column', () => {
    // Japanese lyrics, each character about 1.8 columns wide
    const chords = [{ offset: 0, name: 'C' }, { offset: 5, name: 'Am' }, { offset: 6, name: 'G' }];
    expect(chordColumns(chords, (offset) => offset * 1.8)).toEqual([0, 9, 12]);
  });

  it('answers by index even when chords are out of order', () => {
    expect(chordColumns([{ offset: 5, name: 'D' }, { offset: 0, name: 'Cadd9' }])).toEqual([6, 0]);
  });
});
