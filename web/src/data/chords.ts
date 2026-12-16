import { collection, getDocs, limit, query, where, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { enharmonic } from '../model/chord';
import { lookupName, simplerNames } from '../model/chordLookup';
import type { ChordShape } from '../model/chordDiagram';
import { FIRESTORE_IDS, standardTuning, type StringInstrument } from '../model/chordInstruments';
import { getSavedChordShapes, saveChordShapes } from '../store/offline';
import { reportChordFetch } from '../sentry';

/** How many simpler chords to look for in place of one with no shapes */
const MAX_SIMPLER_CHORDS = 3;

export interface FetchedShapes {
  /** The chord's shapes, or `simplerChord`'s. Empty if there are none for either. */
  shapes: ChordShape[];
  /** The simpler chord the shapes are for, because the server has none for the chord itself, or null */
  simplerChord: string | null;
}

const cache = new Map<string, Promise<ChordShape[]>>();
const reported = new Set<string>();

/**
 * The key a chord's shapes are saved under: `instrument:chord` in the standard tuning (the key from
 * before tunings could be chosen, so shapes saved then still work), `instrument:tuning:chord`
 * otherwise.
 */
export function chordKey(chord: string, instrument: StringInstrument, tuning: string = standardTuning(instrument).notes): string {
  return tuning === standardTuning(instrument).notes ? `${instrument}:${chord}` : `${instrument}:${tuning}:${chord}`;
}

/**
 * Shapes for a chord in `tuning` (the instrument's standard tuning by default), however it's
 * spelled, or those of a simpler chord if the server has none, which is reported.
 */
export async function fetchChordShapes(
  chord: string,
  instrument: StringInstrument,
  tuning: string = standardTuning(instrument).notes,
): Promise<FetchedShapes> {
  const name = lookupName(chord);
  const shapes = await shapesNamed(name, instrument, tuning);
  if (shapes.length) return { shapes, simplerChord: null };

  const key = chordKey(name, instrument, tuning);
  if (!reported.has(key)) {
    reported.add(key);
    reportChordFetch(name, FIRESTORE_IDS[instrument], tuning);
  }
  for (const simplerChord of simplerNames(chord).slice(0, MAX_SIMPLER_CHORDS)) {
    const simpler = await shapesNamed(simplerChord, instrument, tuning);
    if (simpler.length) return { shapes: simpler, simplerChord };
  }
  return { shapes: [], simplerChord: null };
}

/**
 * The shapes the server has under a chord's name, or under its other spelling (A#m ↔ Bbm) if it has
 * none there. They're saved on this device so chord diagrams work offline. That there are none is
 * only remembered until the page is closed, since they may be added.
 */
function shapesNamed(chord: string, instrument: StringInstrument, tuning: string): Promise<ChordShape[]> {
  const key = chordKey(chord, instrument, tuning);
  let result = cache.get(key);
  if (!result) {
    result = (async () => {
      const saved = await getSavedChordShapes(key);
      if (saved?.length) return saved;
      let shapes: ChordShape[];
      try {
        shapes = await queryShapes(chord, instrument, tuning);
        const other = enharmonic(chord);
        if (!shapes.length && other) shapes = await queryShapes(other, instrument, tuning);
      } catch (error) {
        reportChordFetch(chord, FIRESTORE_IDS[instrument], tuning, error);
        throw error;
      }
      if (shapes.length) await saveChordShapes(key, shapes);
      return shapes;
    })();
    result.catch(() => cache.delete(key)); // don't cache failures
    cache.set(key, result);
  }
  return result;
}

async function queryShapes(chord: string, instrument: StringInstrument, tuning: string): Promise<ChordShape[]> {
  const q = query(
    collection(db, 'chordVariations', FIRESTORE_IDS[instrument], tuning),
    where('chord', '==', chord),
    limit(1),
  );
  const snapshot = await getDocs(q);
  if (snapshot.empty) return [];
  const variations: unknown = snapshot.docs[0].data().variations;
  return Array.isArray(variations) ? variations.map(toShape) : [];
}

function toShape(v: DocumentData): ChordShape {
  const ints = (a: unknown): number[] => (Array.isArray(a) ? a.map((n) => Number(n)) : []);
  return {
    id: String(v.id ?? ''),
    frets: ints(v.frets),
    fingers: ints(v.fingers),
    barres: (Array.isArray(v.listCapos) ? v.listCapos : [])
      .map((b: DocumentData) => ({
        fret: Number(b.fret),
        startString: Number(b.startString),
        lastString: Number(b.lastString),
        finger: Number(b.finger),
      }))
      // Some documents have empty barre entries
      .filter((b: { fret: number }) => b.fret > 0),
  };
}
