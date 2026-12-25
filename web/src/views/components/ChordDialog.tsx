import { useEffect, useMemo, useState } from 'preact/hooks';
import { displayChord, type ChordNotation } from '../../model/chord';
import { pianoVoicings } from '../../model/pianoChord';
import { isStringInstrument, stringLabels, type ChordChoice } from '../../model/chordInstruments';
import type { Preferences } from '../../store/settings';
import { ChordInstrumentPicker } from './ChordInstrumentPicker';
import { Modal } from './Modal';
import { PianoKeyboard } from './PianoKeyboard';
import { toDiagram } from '../../model/chordDiagram';
import { isReporting } from '../../sentry';
import { ChordDiagram } from './ChordDiagram';
import { useChordShapes } from './useChordShapes';

interface Props {
  chord: string;
  /** The chord the tab has, if `chord` is a simpler one shown in its place: the dialog can switch to it */
  original?: string;
  /** The instrument and tuning shown, after the Pro fallback (`chordChoice`). */
  choice: ChordChoice;
  chordTunings: Preferences['chordTunings'];
  isPlus: boolean;
  useFlats: boolean;
  /** How the chord and note names are drawn; `chord` stays English for the lookups. */
  notation?: ChordNotation;
  /** Called with the preferences to save when another instrument or tuning is picked. */
  onChoiceChange: (change: Partial<Preferences>) => void;
  onClose: () => void;
}

/** Modal with the shapes for one chord, like the app's chord bottom sheet. */
export function ChordDialog({
  chord: tapped,
  original,
  choice,
  chordTunings,
  isPlus,
  useFlats,
  notation = 'english',
  onChoiceChange,
  onClose,
}: Props) {
  const [showsOriginal, setShowsOriginal] = useState(false);
  const chord = (showsOriginal && original) || tapped;
  const shown = displayChord(chord, notation);
  const { instrument, tuning } = choice;
  const state = useChordShapes(chord, choice);
  const [index, setIndex] = useState(0);
  const [infoShown, setInfoShown] = useState(false);
  useEffect(() => {
    setIndex(0);
    setInfoShown(false);
  }, [chord, instrument, tuning]);

  const piano = useMemo(() => (instrument === 'piano' ? (pianoVoicings(chord) ?? []) : null), [chord, instrument]);
  const shapes = state.kind === 'loaded' ? state.shapes : [];
  const diagram = useMemo(() => (!piano && shapes[index] ? toDiagram(shapes[index]) : null), [piano, shapes, index]);
  const missing = !piano && state.kind === 'loaded' && (!shapes.length || state.simplerChord) ? state : null;
  // the chord the diagrams are of; the info icon says which one was asked for
  const drawn = missing?.simplerChord ? displayChord(missing.simplerChord, notation) : shown;
  const stringNames = isStringInstrument(instrument) && tuning ? stringLabels(instrument, tuning) : undefined;
  const count = piano ? piano.length : shapes.length;

  return (
    <Modal
      title={drawn}
      titleAction={
        missing?.simplerChord && (
          <button
            type="button"
            class="icon-button chord-info"
            aria-label="Why this chord is simplified"
            title="Why this chord is simplified"
            aria-expanded={infoShown}
            onClick={() => setInfoShown(!infoShown)}
          >
            <InfoIcon />
          </button>
        )
      }
      class="chord-dialog"
      onClose={onClose}
    >
      {original && (
        <div class="segmented chord-versions" role="group" aria-label="Chord shown">
          <button type="button" aria-pressed={!showsOriginal} onClick={() => setShowsOriginal(false)}>
            <strong>{displayChord(tapped, notation)}</strong>
            <small>Simplified</small>
          </button>
          <button type="button" aria-pressed={showsOriginal} onClick={() => setShowsOriginal(true)}>
            <strong>{displayChord(original, notation)}</strong>
            <small>In the tab</small>
          </button>
        </div>
      )}
      {missing && (infoShown || !missing.simplerChord) && (
        <p class="status chord-missing">
          {missing.simplerChord
            ? `We don't have ${shown} yet, so here's ${drawn}, a simpler version.`
            : `We don't have shapes for ${shown} yet.`}
          {isReporting && ' The missing chord has been reported to the developer.'}
        </p>
      )}
      <ChordInstrumentPicker choice={choice} isPlus={isPlus} chordTunings={chordTunings} onChange={onChoiceChange} />
      <div class="diagram-area">
        {piano ? (
          piano[index] ? (
            <PianoKeyboard voicing={piano[index]} useFlats={useFlats} notation={notation} label={`${shown} on piano`} />
          ) : (
            <p class="status">This chord name isn't recognized for piano.</p>
          )
        ) : (
          <>
            {state.kind === 'loading' && <p class="status">Loading…</p>}
            {state.kind === 'error' && <p class="status error">Couldn't load this chord.</p>}
            {diagram && <ChordDiagram diagram={diagram} label={`${drawn} chord diagram`} stringNames={stringNames} />}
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
    </Modal>
  );
}

function InfoIcon() {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <circle cx="12" cy="12" r="9" />
      <path d="M12 11v5.5M12 7.5v.01" />
    </svg>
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
