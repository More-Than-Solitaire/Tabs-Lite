import { collection, getDocs, limit, query, where, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { enharmonic } from '../model/chord';
import type { ChordShape } from '../model/chordDiagram';
import { getSavedChordShapes, saveChordShapes } from '../store/offline';

export type Instrument = 'guitar' | 'ukulele';

/** Firestore path segments, same as `BackendConnection.updateChordVariations`. */
const TUNINGS: Record<Instrument, string> = {
  guitar: 'E A D G B E',
  ukulele: 'G C E A',
};

const cache = new Map<string, Promise<ChordShape[]>>();

export const chordKey = (chord: string, instrument: Instrument) => `${instrument}:${chord}`;

/**
 * Shapes for a chord, trying the other spelling (A#m ↔ Bbm) if the first has none. Shapes are saved
 * on this device so chord diagrams work offline.
 */
export function fetchChordShapes(chord: string, instrument: Instrument): Promise<ChordShape[]> {
  const key = chordKey(chord, instrument);
  let result = cache.get(key);
  if (!result) {
    result = (async () => {
      const saved = await getSavedChordShapes(key);
      if (saved) return saved;
      let shapes = await queryShapes(chord, instrument);
      const other = enharmonic(chord);
      if (!shapes.length && other) shapes = await queryShapes(other, instrument);
      await saveChordShapes(key, shapes);
      return shapes;
    })();
    result.catch(() => cache.delete(key)); // don't cache failures
    cache.set(key, result);
  }
  return result;
}

async function queryShapes(chord: string, instrument: Instrument): Promise<ChordShape[]> {
  const q = query(
    collection(db, 'chordVariations', instrument, TUNINGS[instrument]),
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
