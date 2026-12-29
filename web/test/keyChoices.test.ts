import { describe, expect, it } from 'vitest';
import { profileForLevel, type ChordProfile } from '../src/model/chordSimplify';
import { keyChoices } from '../src/model/keyChoices';

// Ported from the app's KeyChoicesTest; keep them in step.

/** The key choices of a tab with these `chords` and the `extra` text after them */
function choices(
  chords: string,
  { key = '', capo = 0, transpose = 0, useFlats = true, simplify = null as ChordProfile | null, extra = '' } = {},
) {
  const content = chords.split(' ').map((c) => `{ch:${c}}la`).join(' ') + extra;
  return keyChoices(content, key, capo, transpose, useFlats, simplify)!;
}
const steps = (keys: { transpose: number }[]) => keys.map((k) => k.transpose);

describe('keyChoices', () => {
  it('gives easier keys with the capo for the original key', () => {
    const { easier } = choices('Bb F Gm Eb', { key: 'Bb' });
    expect(easier.map((k) => k.key)).toEqual(['G', 'C', 'A']);
    expect(steps(easier)).toEqual([-3, 2, -1]);
    expect(easier.map((k) => k.capo)).toEqual([3, 10, 1]);
    expect(easier[0].chords).toEqual(['G', 'D', 'Em', 'C']);
    expect(choices('Bb F Gm Eb', { useFlats: false }).easier.map((k) => k.harderChords)).toEqual([[], ['F'], ['F#m']]);
  });

  it('counts from the capo of a tab with one', () => {
    const keys = choices('C G Am F', { capo: 2 });
    expect(keys.written.capo).toBe(2);
    expect(keys.easier.filter((k) => k.harderChords.length === 0).map((k) => [k.transpose, k.capo])).toEqual([[-5, 7]]);
    // up to where the capo was is no capo
    expect(choices('C G Am F', { capo: 2, transpose: 2 }).current.capo).toBe(0);
    expect(choices('C G Am F', { capo: 2, transpose: 3 }).current.capo).toBe(11);
  });

  it('finds nothing easier than open chords', () => {
    expect(choices('G D Em C').easier).toEqual([]);
    expect(choices('G D7 Em7 Cadd9 D/F#').easier).toEqual([]);
  });

  it('rates chords as simplified', () => {
    expect(choices('Gmaj9').written.chords).toEqual(['Gmaj9']);
    expect(choices('C#m7b5 Em', { simplify: profileForLevel(1) }).written.chords).toEqual(['Dbm', 'Em']);
  });

  it('makes the key shown a choice too', () => {
    const keys = choices('Bb F Gm Eb', { key: 'Bb', transpose: 1 });
    expect(keys.current.key).toBe('B');
    expect(keys.current.capo).toBe(11);
    expect(steps(keys.all)).toEqual([0, 1, -3, 2, -1]);
    expect(keys.isTransposed).toBe(true);
  });

  it('keeps the order when a key is chosen', () => {
    for (const transpose of [0, -3, 2, -1]) expect(steps(choices('Bb F Gm Eb', { transpose }).all)).toEqual([0, -3, 2, -1]);
  });

  it('counts an octave from a choice as that choice', () => {
    const keys = choices('Bb F Gm Eb', { transpose: 9 });
    expect(keys.current.capo).toBe(3);
    expect(steps(keys.all)).toEqual([0, -3, 2, -1]);
    expect(choices('Bb F Gm Eb', { transpose: -12 }).isTransposed).toBe(false);
  });

  it('leaves out keys that would move tablature up the neck', () => {
    const low = choices('Bb F Gm Eb', { extra: '\ne|--1--3--|\nB|--------|' });
    expect(steps(low.easier).filter((t) => t !== 4)).toEqual([2, -1]);
    const high = choices('Bb F Gm Eb', { extra: '\ne|--5--3--|\nB|--------|' });
    expect(high.easier[0].transpose).toBe(-3);
  });

  it('counts a German H as B', () => {
    const keys = choices('E A H');
    expect(keys.written.chords).toEqual(['E', 'A', 'B']);
    expect(keys.written.harderChords).toEqual(['B']);
  });

  it('has no keys for a tab without chords', () => {
    expect(keyChoices('{ch:N.C.}la la', 'C', 0, 0, false, null)).toBeNull();
  });
});
