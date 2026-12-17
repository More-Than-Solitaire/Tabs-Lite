import { describe, expect, it } from 'vitest';
import { toDiagram } from '../src/model/chordDiagram';

// Shapes copied from Firestore chordVariations documents.
describe('toDiagram', () => {
  it('draws an F barre chord from the nut with the barre replacing covered dots', () => {
    const d = toDiagram({
      id: '133211',
      frets: [1, 1, 2, 3, 3, 1],
      fingers: [0, 0, 2, 4, 3, 0],
      barres: [{ fret: 1, startString: 0, lastString: 5, finger: 1 }],
    });
    expect(d.firstFret).toBe(1);
    expect(d.fretCount).toBe(4);
    expect(d.barres).toEqual([{ fret: 1, from: 0, to: 5, finger: 1 }]);
    // low E is display string 0: A string (3rd fret, finger 3), D (3rd, finger 4), G (2nd, finger 2)
    expect(d.dots).toEqual([
      { string: 1, fret: 3, finger: 3 },
      { string: 2, fret: 3, finger: 4 },
      { string: 3, fret: 2, finger: 2 },
    ]);
    expect(d.open).toEqual([]);
    expect(d.muted).toEqual([]);
  });

  it('starts higher up the neck for shapes past the 4th fret and marks muted strings', () => {
    const d = toDiagram({
      id: 'xx3565',
      frets: [5, 6, 5, 3, -1, -1],
      fingers: [3, 4, 2, 1, 0, 0],
      barres: [],
    });
    expect(d.firstFret).toBe(3);
    expect(d.fretCount).toBe(4);
    expect(d.muted).toEqual([0, 1]);
    expect(d.dots.map((dot) => dot.string)).toEqual([2, 3, 4, 5]);
  });

  it('handles ukulele shapes with open strings and a partial barre', () => {
    const d = toDiagram({
      id: '0433',
      frets: [3, 3, 4, 0],
      fingers: [0, 0, 2, 0],
      barres: [{ fret: 3, startString: 0, lastString: 1, finger: 1 }],
    });
    expect(d.strings).toBe(4);
    expect(d.open).toEqual([0]);
    expect(d.barres).toEqual([{ fret: 3, from: 2, to: 3, finger: 1 }]);
    expect(d.dots).toEqual([{ string: 1, fret: 4, finger: 2 }]);
  });

  it('draws the 5-string banjo with its short g string leftmost', () => {
    // C in open G: strings 1–4 are D B G D, string 5 is the short g, muted when g isn't in the chord
    const d = toDiagram({ id: 'banjo:C:x-2-0-1-2', frets: [2, 1, 0, 2, 0], fingers: [3, 1, 0, 2, 0], barres: [] });
    expect(d.strings).toBe(5);
    expect(d.firstFret).toBe(1);
    expect(d.open).toEqual([0, 2]);
    expect(d.dots).toEqual([
      { string: 1, fret: 2, finger: 2 },
      { string: 3, fret: 1, finger: 1 },
      { string: 4, fret: 2, finger: 3 },
    ]);
  });

  it('draws bass shapes on four strings, low E leftmost', () => {
    const d = toDiagram({ id: 'bass:C:x-3-2-0', frets: [0, 2, 3, -1], fingers: [0, 1, 2, 0], barres: [] });
    expect(d.strings).toBe(4);
    expect(d.muted).toEqual([0]);
    expect(d.open).toEqual([3]);
    expect(d.dots).toEqual([
      { string: 1, fret: 3, finger: 2 },
      { string: 2, fret: 2, finger: 1 },
    ]);
  });

  it('draws tenor banjo shapes on four strings', () => {
    const d = toDiagram({ id: 'tenor banjo:G:0-0-0-2', frets: [2, 0, 0, 0], fingers: [1, 0, 0, 0], barres: [] });
    expect(d.strings).toBe(4);
    expect(d.open).toEqual([0, 1, 2]);
    expect(d.dots).toEqual([{ string: 3, fret: 2, finger: 1 }]);
  });
});
