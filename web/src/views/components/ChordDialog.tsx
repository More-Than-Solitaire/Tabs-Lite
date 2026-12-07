import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { fetchChordShapes } from '../../data/chords';
import { pianoVoicings } from '../../model/pianoChord';
import type { ChordInstrument } from '../../store/settings';
import { PianoKeyboard } from './PianoKeyboard';
import { toDiagram, type ChordShape } from '../../model/chordDiagram';
import { ChordDiagram } from './ChordDiagram';

type State = { kind: 'loading' } | { kind: 'error' } | { kind: 'loaded'; shapes: ChordShape[] };

interface Props {
  chord: string;
  instrument: ChordInstrument;
  useFlats: boolean;
  onInstrumentChange: (instrument: ChordInstrument) => void;
  onClose: () => void;
}

/** Modal with the shapes for one chord, like the app's chord bottom sheet. */
export function ChordDialog({ chord, instrument, useFlats, onInstrumentChange, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [state, setState] = useState<State>({ kind: 'loading' });
  const [index, setIndex] = useState(0);

  useEffect(() => {
    dialog.current?.showModal();
  }, []);

  useEffect(() => {
    let cancelled = false;
    setState({ kind: 'loading' });
    setIndex(0);
    if (instrument === 'piano') return;
    fetchChordShapes(chord, instrument)
      .then((shapes) => !cancelled && setState({ kind: 'loaded', shapes }))
      .catch(() => !cancelled && setState({ kind: 'error' }));
    return () => {
      cancelled = true;
    };
  }, [chord, instrument]);

  const piano = useMemo(() => (instrument === 'piano' ? (pianoVoicings(chord) ?? []) : null), [chord, instrument]);
  const shapes = state.kind === 'loaded' ? state.shapes : [];
  const diagram = useMemo(() => (!piano && shapes[index] ? toDiagram(shapes[index]) : null), [piano, shapes, index]);
  const count = piano ? piano.length : shapes.length;

  return (
    <dialog
      ref={dialog}
      class="chord-dialog"
      onClose={onClose}
      // clicking the backdrop (the dialog element itself, outside its content) closes it
      onClick={(e) => e.target === dialog.current && dialog.current?.close()}
    >
      <div class="chord-dialog-content">
        <header>
          <h2>{chord}</h2>
          <button type="button" class="icon-button" aria-label="Close" onClick={() => dialog.current?.close()}>
            ✕
          </button>
        </header>
        <div class="segmented" role="group" aria-label="Instrument">
          {(['guitar', 'ukulele', 'piano'] as const).map((i) => (
            <button key={i} type="button" aria-pressed={instrument === i} onClick={() => onInstrumentChange(i)}>
              {i.charAt(0).toUpperCase() + i.slice(1)}
            </button>
          ))}
        </div>
        <div class="diagram-area">
          {piano ? (
            piano[index] ? (
              <PianoKeyboard voicing={piano[index]} useFlats={useFlats} label={`${chord} on piano`} />
            ) : (
              <p class="status">This chord name isn't recognized for piano.</p>
            )
          ) : (
            <>
              {state.kind === 'loading' && <p class="status">Loading…</p>}
              {state.kind === 'error' && <p class="status error">Couldn't load this chord.</p>}
              {state.kind === 'loaded' && !diagram && <p class="status">No diagrams for this chord.</p>}
              {diagram && <ChordDiagram diagram={diagram} label={`${chord} chord diagram`} />}
            </>
          )}
        </div>
        {count > 1 && (
          <div class="pager">
            <button type="button" disabled={index === 0} onClick={() => setIndex(index - 1)} aria-label="Previous shape">
              <Chevron points="15 5 8 12 15 19" />
            </button>
            <span>
              {piano ? (index === 0 ? 'Root position' : `Inversion ${index}`) : `${index + 1} / ${count}`}
            </span>
            <button
              type="button"
              disabled={index === count - 1}
              onClick={() => setIndex(index + 1)}
              aria-label="Next shape"
            >
              <Chevron points="9 5 16 12 9 19" />
            </button>
          </div>
        )}
      </div>
    </dialog>
  );
}

/** A centred chevron; a ‹ or › character sits low and off-centre in a round button. */
function Chevron({ points }: { points: string }) {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <polyline points={points} />
    </svg>
  );
}
