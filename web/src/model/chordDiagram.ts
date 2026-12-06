/**
 * Chord shapes from Firestore `chordVariations` and the layout of a chord diagram.
 *
 * Firestore stores strings high to low: index 0 is the highest string (high e on guitar). Frets are
 * absolute, -1 is muted and 0 is open. A fretted note with finger 0 is covered by a barre
 * (`listCapos`). Diagrams draw the lowest string on the left, so indexes are flipped here.
 */

export interface Barre {
  fret: number;
  /** Data indexes (0 = highest string), inclusive. */
  startString: number;
  lastString: number;
  finger: number;
}

export interface ChordShape {
  id: string;
  frets: number[];
  fingers: number[];
  barres: Barre[];
}

export interface Diagram {
  strings: number;
  /** Fret shown on the top row. 1 means the nut is drawn. */
  firstFret: number;
  fretCount: number;
  /** Display string indexes: 0 is the lowest (leftmost) string. */
  dots: { string: number; fret: number; finger: number }[];
  barres: { fret: number; from: number; to: number; finger: number }[];
  open: number[];
  muted: number[];
}

const MIN_FRETS = 4;

export function toDiagram(shape: ChordShape): Diagram {
  const strings = shape.frets.length;
  const flip = (i: number) => strings - 1 - i;

  const fretted = [...shape.frets.filter((f) => f > 0), ...shape.barres.map((b) => b.fret)];
  const maxFret = fretted.length ? Math.max(...fretted) : 0;
  const minFret = fretted.length ? Math.min(...fretted) : 0;
  const firstFret = maxFret <= MIN_FRETS ? 1 : minFret;
  const fretCount = Math.max(MIN_FRETS, maxFret - firstFret + 1);

  const coveredByBarre = (i: number, fret: number) =>
    shape.barres.some((b) => b.fret === fret && i >= b.startString && i <= b.lastString);

  const dots: Diagram['dots'] = [];
  const open: number[] = [];
  const muted: number[] = [];
  shape.frets.forEach((fret, i) => {
    if (fret < 0) muted.push(flip(i));
    else if (fret === 0) open.push(flip(i));
    else if (!coveredByBarre(i, fret)) dots.push({ string: flip(i), fret, finger: shape.fingers[i] ?? 0 });
  });

  const barres = shape.barres.map((b) => ({
    fret: b.fret,
    from: flip(b.lastString),
    to: flip(b.startString),
    finger: b.finger,
  }));

  return {
    strings,
    firstFret,
    fretCount,
    dots: dots.sort((a, b) => a.string - b.string),
    barres,
    open: open.sort((a, b) => a - b),
    muted: muted.sort((a, b) => a - b),
  };
}
