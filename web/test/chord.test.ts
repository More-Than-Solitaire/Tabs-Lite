import { describe, expect, it } from 'vitest';
import { displayChord, enharmonic, normalizeTranspose, transposeChord, transposeContent } from '../src/model/chord';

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
});

describe('normalizeTranspose', () => {
  it('keeps values within an octave', () => {
    expect(normalizeTranspose(12)).toBe(0);
    expect(normalizeTranspose(-13)).toBe(-1);
    expect(normalizeTranspose(-12)).toBe(0);
    expect(normalizeTranspose(5)).toBe(5);
  });
});

describe('reading a German H', () => {
  it('reads H as B, so it transposes and finds chord shapes', () => {
    expect(transposeChord('H', 0, false)).toBe('B');
    expect(transposeChord('Hm7', 1, false)).toBe('Cm7');
    expect(transposeChord('G/H', 0, false)).toBe('G/B');
    expect(transposeChord('B', 0, false)).toBe('B');
  });
});

// Cases ported from the app's ChordNotationTest.kt
describe('displayChord', () => {
  it('shows chords as written in English', () => {
    for (const chord of ['C', 'Bbm7', 'A#', 'G/B', 'N.C.', '']) expect(displayChord(chord, 'english')).toBe(chord);
  });

  it('writes B as H in German', () => {
    expect(displayChord('B', 'german')).toBe('H');
    expect(displayChord('Bm7', 'german')).toBe('Hm7');
    expect(displayChord('Bsus4', 'german')).toBe('Hsus4');
  });

  it('writes the note between A and H as B in German, either way it is spelled', () => {
    expect(displayChord('Bb', 'german')).toBe('B');
    expect(displayChord('Bbm', 'german')).toBe('Bm');
    expect(displayChord('A#7', 'german')).toBe('B7');
  });

  it('leaves other chords as written in German', () => {
    for (const chord of ['C', 'C#m', 'Db', 'Eb7', 'F#', 'Ab', 'Am', 'Cb']) expect(displayChord(chord, 'german')).toBe(chord);
  });

  it('keeps the accidental and the rest of the chord in solfège', () => {
    expect(displayChord('C', 'solfege')).toBe('Do');
    expect(displayChord('D', 'solfege')).toBe('Re');
    expect(displayChord('Em', 'solfege')).toBe('Mim');
    expect(displayChord('F#m7', 'solfege')).toBe('Fa#m7');
    expect(displayChord('Gmaj7', 'solfege')).toBe('Solmaj7');
    expect(displayChord('A', 'solfege')).toBe('La');
    expect(displayChord('Bb', 'solfege')).toBe('Sib');
    expect(displayChord('B', 'solfege')).toBe('Si');
  });

  it('transposes chords written with sharp and flat signs', () => {
    expect(transposeChord('F♯m', 1, false)).toBe('Gm');
    expect(transposeChord('E♭', 1, false)).toBe('E');
  });

  it('converts both the chord and the bass note of a slash chord', () => {
    expect(displayChord('G/B', 'german')).toBe('G/H');
    expect(displayChord('Bb/D', 'german')).toBe('B/D');
    expect(displayChord('G/B', 'solfege')).toBe('Sol/Si');
    expect(displayChord('Dm/C', 'solfege')).toBe('Rem/Do');
  });

  it("leaves things that aren't chords alone", () => {
    for (const notation of ['english', 'german', 'solfege'] as const) {
      expect(displayChord('N.C.', notation)).toBe('N.C.');
      expect(displayChord('x', notation)).toBe('x');
      expect(displayChord('', notation)).toBe('');
    }
  });
});
