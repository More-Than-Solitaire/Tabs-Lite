import { describe, expect, it } from 'vitest';
import { chordKeys, hasSameNotes, keyCalculator, parseKey, relativeKey, soundingKey } from '../src/model/keyCalculator';

// Ported from the app's KeyCalculatorTest; keep them in step.

/** The markup of a song with these `chords`, where `G*3` is a G played three times */
const song = (chords: string) =>
  chords
    .split(' ')
    .map((chord) => {
      const [name, times = '1'] = chord.split('*');
      return `{ch:${name}}la `.repeat(Number(times));
    })
    .join('');
/** The calculator for a song with these `chords` */
const calculator = (chords: string, { key = '', capo = 0, transpose = 0 } = {}) => keyCalculator(song(chords), key, capo, transpose, true)!;
/** The key called `name` */
const key = (name: string) => {
  const parsed = parseKey(name);
  expect(parsed, name).not.toBeNull();
  return parsed!;
};
/** The key these `chords` fit best */
const best = (chords: string) => chordKeys(song(chords))!.best;

describe('keys', () => {
  it('reads key names', () => {
    expect(key('Bb')).toEqual({ pitchClass: 10, isMinor: false });
    expect(key(' F#m ')).toEqual({ pitchClass: 6, isMinor: true });
    expect(key('A minor')).toEqual(key('Am'));
    expect(key('C Major')).toEqual(key('C'));
    expect(key('H')).toEqual(key('B'));
    for (const name of ['', '?', 'C7', 'Drop D']) expect(parseKey(name), name).toBeNull();
  });

  it('gives relative keys the same notes', () => {
    expect(relativeKey(key('C'))).toEqual(key('Am'));
    expect(relativeKey(key('Am'))).toEqual(key('C'));
    expect(hasSameNotes(key('G'), key('Em'))).toBe(true);
    expect(hasSameNotes(key('G'), key('Gm'))).toBe(false);
  });
});

describe('chordKeys', () => {
  it('tells the key from the chords', () => {
    expect(best('G D Em C G D C G')).toEqual(key('G'));
    expect(best('C G Am F C G F C')).toEqual(key('C'));
    expect(best('Bb F Gm Eb Bb')).toEqual(key('Bb'));
    // a blues, whose chords are all sevenths
    expect(best('A7*4 D7*2 A7*2 E7 D7 A7*2')).toEqual(key('A'));
    expect(best('E5*4 A5*2 B5 E5')).toEqual(key('E'));
    expect(best('H E F# G#m H')).toEqual(key('B'));
  });

  it('tells a minor key from its relative major', () => {
    expect(best('Am G F G Am')).toEqual(key('Am'));
    // the major fifth chord isn't in C
    expect(best('Am E7 G D F C Dm E7')).toEqual(key('Am'));
    expect(best('C Am F G C Am F G C')).toEqual(key('C'));
  });

  it('has other keys for an ambiguous song', () => {
    const keys = chordKeys(song('Em C G D Em C G D'))!;
    const all = [keys.best, ...keys.others];
    expect(all).toHaveLength(2);
    expect(all).toEqual(expect.arrayContaining([key('Em'), key('G')]));
    expect(chordKeys(song('C F G C Am F G C'))!.others).toEqual([]);
  });
});

describe('keyCalculator', () => {
  it('follows the capo and transposition', () => {
    const asWritten = calculator('G D Em C G', { key: 'G' });
    expect(asWritten.shapes).toEqual(key('G'));
    expect(soundingKey(asWritten, 0)).toEqual(key('G'));
    expect(soundingKey(asWritten, 2)).toEqual(key('A'));
    const transposed = calculator('Bb F Gm Eb Bb', { key: 'Bb', transpose: -3 });
    expect(transposed.shapes).toEqual(key('G'));
    expect(transposed.chords).toEqual(['G', 'D', 'Em', 'C']);
    expect(transposed.chordsKeys[0]).toEqual(key('G'));
    expect(transposed.capoForOriginalKey).toBe(3);
    expect(soundingKey(transposed, 3)).toEqual(key('Bb'));
  });

  it('takes a key with a capo as the one heard or the shapes', () => {
    for (const written of ['A', 'G']) {
      const keys = calculator('G D Em C G', { key: written, capo: 2 });
      expect(keys.isWrittenKeyWrong, written).toBe(false);
      expect(keys.shapes, written).toEqual(key('G'));
      expect(soundingKey(keys, 2), written).toEqual(key('A'));
    }
  });

  it('keeps a relative key, which is not wrong', () => {
    const keys = calculator('Em C G D Em', { key: 'G' });
    expect(keys.isWrittenKeyWrong).toBe(false);
    expect(keys.shapes).toEqual(key('G'));
  });

  it('calls a key the chords are not in wrong', () => {
    // chords as in tabs of Tears in Heaven, Free Fallin' and Shallow that give the recording's key
    for (const [chords, written, found] of [
      ['C*31 G*37 Am*18 Dm*17 A7*9 E7*4 E*3 C', 'A', 'C'],
      ['F*88 Fsus4*84 Csus4*42 Bb*4 C*2', 'A', 'F'],
      ['Gm*11 F*16 Eb*3 Ebmaj7*10 Cm*7 D*5 Bb*27', 'Eb', 'Bb'],
    ]) {
      const keys = calculator(chords, { key: written });
      expect(keys.isWrittenKeyWrong, written).toBe(true);
      expect(keys.writtenChordsKey).toEqual(key(found));
      expect(keys.shapes).toEqual(key(found));
    }
    expect(calculator('Am E7 G D F C Dm E7', { key: 'A', capo: 2 }).isWrittenKeyWrong).toBe(true);
  });

  it('does not call a key that could be right wrong', () => {
    // every chord belongs to E minor too
    expect(calculator('Cadd9*50 Em7*49 Cmaj7*47 C G D', { key: 'Em' }).isWrittenKeyWrong).toBe(false);
    // the major fourth chord isn't in E minor, but songs in it use it
    expect(calculator('Em*30 G*10 D*9 A*30 Dm F C', { key: 'Fm', capo: 1 }).isWrittenKeyWrong).toBe(false);
    expect(calculator('C*51 G*50 D*49 F*10 A*3 Bb*2', { key: 'D' }).isWrittenKeyWrong).toBe(false);
    // two chords fit too many keys
    const few = calculator('G C G C', { key: 'A' });
    expect(few.isGuess).toBe(true);
    expect(few.isWrittenKeyWrong).toBe(false);
  });

  it('uses the chords of a tab without a key', () => {
    const keys = calculator('D A Bm G D', { capo: 2 });
    expect(keys.written).toBeNull();
    expect(keys.isWrittenKeyWrong).toBe(false);
    expect(soundingKey(keys, 2)).toEqual(key('E'));
  });

  it('uses the key of a tab without chords', () => {
    const keys = keyCalculator('{ch:N.C.}la la', 'A', 2, 0, true)!;
    expect(keys.chords).toEqual([]);
    expect(keys.chordsKeys).toEqual([]);
    expect(keys.shapes).toEqual(key('G'));
    expect(soundingKey(keys, 2)).toEqual(key('A'));
  });

  it('has nothing for a tab with neither', () => {
    expect(keyCalculator('la la', '', 0, 0, true)).toBeNull();
  });
});
