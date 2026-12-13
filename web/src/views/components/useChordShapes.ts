import { useEffect, useState } from 'preact/hooks';
import { fetchChordShapes } from '../../data/chords';
import type { ChordChoice } from '../../model/chordInstruments';
import type { ChordShape } from '../../model/chordDiagram';

export type ChordShapes = { kind: 'loading' } | { kind: 'error' } | { kind: 'loaded'; shapes: ChordShape[] };

/** The shapes of `chord` on a stringed instrument in the chosen tuning. Piano has none: it stays loading. */
export function useChordShapes(chord: string, { instrument, tuning }: ChordChoice): ChordShapes {
  const [state, setState] = useState<ChordShapes>({ kind: 'loading' });
  useEffect(() => {
    setState({ kind: 'loading' });
    if (instrument === 'piano' || !tuning) return;
    let cancelled = false;
    fetchChordShapes(chord, instrument, tuning.notes)
      .then((shapes) => !cancelled && setState({ kind: 'loaded', shapes }))
      .catch(() => !cancelled && setState({ kind: 'error' }));
    return () => {
      cancelled = true;
    };
  }, [chord, instrument, tuning]);
  return state;
}
