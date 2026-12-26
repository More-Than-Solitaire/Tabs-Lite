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
  /** Chords on one row, as `[column, name]` */
  const row = (...chords: [number, string][]) => chords.map(([column, name]) => ({ row: 0, column, name }));

  it('keeps chords above their letters when there is room', () => {
    expect(chordColumns(row([0, 'Em7'], [10, 'G']), 40)).toEqual([0, 10]);
  });

  it('moves crowded chords right so they do not overlap', () => {
    // {ch:Em7}   {ch:G}   {ch:Dsus4}   {ch:A7sus4}  x4
    expect(chordColumns(row([0, 'Em7'], [3, 'G'], [6, 'Dsus4'], [9, 'A7sus4']))).toEqual([0, 4, 6, 12]);
  });

  it('answers by index even when chords are out of order', () => {
    expect(chordColumns(row([5, 'D'], [0, 'Cadd9']))).toEqual([6, 0]);
  });

  it('only spaces out chords on the same row', () => {
    expect(chordColumns([{ row: 0, column: 30, name: 'Em7' }, { row: 45, column: 2, name: 'G' }])).toEqual([30, 2]);
  });

  it('keeps chords at the end of a row on the screen, pushing the ones before them back', () => {
    expect(chordColumns(row([10, 'C'], [36, 'Am'], [37, 'G']), 38)).toEqual([10, 34, 37]);
  });

  it('lets a row with more chords than fit run past the edge', () => {
    expect(chordColumns(row([0, 'Em7'], [1, 'Dsus4'], [2, 'G']), 8)).toEqual([0, 4, 10]);
  });
});
