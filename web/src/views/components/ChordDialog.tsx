import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { fetchChordShapes, type Instrument } from '../../data/chords';
import { toDiagram, type ChordShape } from '../../model/chordDiagram';
import { ChordDiagram } from './ChordDiagram';

type State = { kind: 'loading' } | { kind: 'error' } | { kind: 'loaded'; shapes: ChordShape[] };

interface Props {
  chord: string;
  instrument: Instrument;
  onInstrumentChange: (instrument: Instrument) => void;
  onClose: () => void;
}

/** Modal with the shapes for one chord, like the app's chord bottom sheet. */
export function ChordDialog({ chord, instrument, onInstrumentChange, onClose }: Props) {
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
    fetchChordShapes(chord, instrument)
      .then((shapes) => !cancelled && setState({ kind: 'loaded', shapes }))
      .catch(() => !cancelled && setState({ kind: 'error' }));
    return () => {
      cancelled = true;
    };
  }, [chord, instrument]);

  const shapes = state.kind === 'loaded' ? state.shapes : [];
  const diagram = useMemo(() => (shapes[index] ? toDiagram(shapes[index]) : null), [shapes, index]);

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
          {(['guitar', 'ukulele'] as const).map((i) => (
            <button key={i} type="button" aria-pressed={instrument === i} onClick={() => onInstrumentChange(i)}>
              {i === 'guitar' ? 'Guitar' : 'Ukulele'}
            </button>
          ))}
        </div>
        <div class="diagram-area">
          {state.kind === 'loading' && <p class="status">Loading…</p>}
          {state.kind === 'error' && <p class="status error">Couldn't load this chord.</p>}
          {state.kind === 'loaded' && !diagram && <p class="status">No diagrams for this chord.</p>}
          {diagram && <ChordDiagram diagram={diagram} label={`${chord} chord diagram`} />}
        </div>
        {shapes.length > 1 && (
          <div class="pager">
            <button type="button" disabled={index === 0} onClick={() => setIndex(index - 1)} aria-label="Previous shape">
              ‹
            </button>
            <span>
              {index + 1} / {shapes.length}
            </span>
            <button
              type="button"
              disabled={index === shapes.length - 1}
              onClick={() => setIndex(index + 1)}
              aria-label="Next shape"
            >
              ›
            </button>
          </div>
        )}
      </div>
    </dialog>
  );
}
