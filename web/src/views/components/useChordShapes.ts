import { useEffect, useState } from 'preact/hooks';
import { fetchChordShapes, type FetchedShapes } from '../../data/chords';
import type { ChordChoice } from '../../model/chordInstruments';

export type ChordShapes = { kind: 'loading' } | { kind: 'error' } | ({ kind: 'loaded' } & FetchedShapes);

/** The shapes of `chord` on a stringed instrument in the chosen tuning. Piano has none: it stays loading. */
export function useChordShapes(chord: string, { instrument, tuning }: ChordChoice): ChordShapes {
  const [state, setState] = useState<ChordShapes>({ kind: 'loading' });
  useEffect(() => {
    setState({ kind: 'loading' });
    if (instrument === 'piano' || !tuning) return;
    let cancelled = false;
    fetchChordShapes(chord, instrument, tuning.notes)
      .then((fetched) => !cancelled && setState({ kind: 'loaded', ...fetched }))
      .catch(() => !cancelled && setState({ kind: 'error' }));
    return () => {
      cancelled = true;
    };
  }, [chord, instrument, tuning]);
  return state;
}
