import { collection, getDocs, limit, query, where, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { enharmonic } from '../model/chord';
import type { ChordShape } from '../model/chordDiagram';
import { FIRESTORE_IDS, standardTuning, type StringInstrument } from '../model/chordInstruments';
import { getSavedChordShapes, saveChordShapes } from '../store/offline';
import { reportChordFetch } from '../sentry';

export type Instrument = StringInstrument;

const cache = new Map<string, Promise<ChordShape[]>>();

/**
 * The key a chord's shapes are saved under: `instrument:chord` in the standard tuning (the key from
 * before tunings could be chosen, so shapes saved then still work), `instrument:tuning:chord`
 * otherwise.
 */
export function chordKey(chord: string, instrument: Instrument, tuning: string = standardTuning(instrument).notes): string {
  return tuning === standardTuning(instrument).notes ? `${instrument}:${chord}` : `${instrument}:${tuning}:${chord}`;
}

/**
 * Shapes for a chord in `tuning` (the instrument's standard tuning by default), trying the other
 * spelling (A#m ↔ Bbm) if the first has none. Shapes are saved on this device so chord diagrams
 * work offline.
 */
export function fetchChordShapes(
  chord: string,
  instrument: Instrument,
  tuning: string = standardTuning(instrument).notes,
): Promise<ChordShape[]> {
  const key = chordKey(chord, instrument, tuning);
  let result = cache.get(key);
  if (!result) {
    result = (async () => {
      const saved = await getSavedChordShapes(key);
      if (saved) return saved;
      let shapes: ChordShape[];
      try {
        shapes = await queryShapes(chord, instrument, tuning);
        const other = enharmonic(chord);
        if (!shapes.length && other) shapes = await queryShapes(other, instrument, tuning);
      } catch (error) {
        reportChordFetch(chord, FIRESTORE_IDS[instrument], tuning, error);
        throw error;
      }
      if (!shapes.length) reportChordFetch(chord, FIRESTORE_IDS[instrument], tuning);
      await saveChordShapes(key, shapes);
      return shapes;
    })();
    result.catch(() => cache.delete(key)); // don't cache failures
    cache.set(key, result);
  }
  return result;
}

async function queryShapes(chord: string, instrument: Instrument, tuning: string): Promise<ChordShape[]> {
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
