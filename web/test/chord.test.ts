import { describe, expect, it } from 'vitest';
import { enharmonic, normalizeTranspose, transposeChord, transposeContent } from '../src/model/chord';

describe('transposeChord', () => {
  it('moves the root and keeps the chord quality', () => {
    expect(transposeChord('Em7', 2, false)).toBe('F#m7');
    expect(transposeChord('Dsus4', -3, false)).toBe('Bsus4');
    expect(transposeChord('A7sus4', 1, false)).toBe('A#7sus4');
  });

  it('wraps around the octave in both directions', () => {
    expect(transposeChord('B', 1, false)).toBe('C');
    expect(transposeChord('C', -1, false)).toBe('B');
    expect(transposeChord('G', 12, false)).toBe('G');
    expect(transposeChord('G', -13, false)).toBe('F#');
  });

  it('transposes both parts of a slash chord', () => {
    expect(transposeChord('G/B', 2, false)).toBe('A/C#');
    expect(transposeChord('D/F#', 1, true)).toBe('Eb/G');
  });

  it('spells with sharps or flats as asked, even without moving', () => {
    expect(transposeChord('A#m', 0, true)).toBe('Bbm');
    expect(transposeChord('Bbm', 0, false)).toBe('A#m');
    expect(transposeChord('Ab', 1, false)).toBe('A');
    expect(transposeChord('Db', -1, true)).toBe('C');
  });

  it('leaves things that are not chords alone', () => {
    expect(transposeChord('N.C.', 3, false)).toBe('N.C.');
    expect(transposeChord('', 3, false)).toBe('');
  });
});

describe('enharmonic', () => {
  it('swaps sharp and flat spellings', () => {
    expect(enharmonic('A#m')).toBe('Bbm');
    expect(enharmonic('Bbm')).toBe('A#m');
    expect(enharmonic('Am')).toBeNull();
  });
});

describe('transposeContent', () => {
  it('rewrites every chord tag and nothing else', () => {
    expect(transposeContent('[tab]{ch:Em7}  Today {ch:G}is[/tab] G', 2, false)).toBe(
      '[tab]{ch:F#m7}  Today {ch:A}is[/tab] G',
    );
  });

  it('moves tablature fret numbers along with the chords', () => {
    expect(transposeContent('Intro {ch:Am}\n[tab]e|--9--|\nB|--8--|[/tab]', 2, false)).toBe(
      'Intro {ch:Bm}\n[tab]e|--11--|\nB|--10--|[/tab]',
    );
  });

  it('moves chord chart names with the song\'s chords', () => {
    // the chart and the song's chords both move up 3 half steps, with flats
    expect(transposeContent('[tab]Gm      3-5-5-3-3-3\nBbm     4-6-6-4-4-4[/tab]\n{ch:Gm} {ch:Bbm}', 3, true)).toBe(
      '[tab]Bbm     6-8-8-6-6-6\nDbm     7-9-9-7-7-7[/tab]\n{ch:Bbm} {ch:Dbm}',
    );
  });
});

describe('normalizeTranspose', () => {
  it('keeps values within an octave', () => {
    expect(normalizeTranspose(12)).toBe(0);
    expect(normalizeTranspose(-13)).toBe(-1);
    expect(normalizeTranspose(5)).toBe(5);
  });
});
