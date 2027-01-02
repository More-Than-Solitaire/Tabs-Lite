import { useMemo, useState } from 'preact/hooks';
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
import { ShapePager } from './ShapePager';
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
  /** What's looked up: another one starts at its first shape, with the note about it hidden */
  const lookup = `${chord} ${instrument} ${tuning?.notes ?? ''}`;
  const [infoFor, setInfoFor] = useState<string | null>(null);
  const infoShown = infoFor === lookup;

  const piano = useMemo(() => (instrument === 'piano' ? (pianoVoicings(chord) ?? []) : null), [chord, instrument]);
  const shapes = state.kind === 'loaded' ? state.shapes : [];
  const diagrams = useMemo(() => (piano ? [] : shapes.map(toDiagram)), [piano, shapes]);
  const missing = !piano && state.kind === 'loaded' && (!shapes.length || state.simplerChord) ? state : null;
  // the chord the diagrams are of; the info icon says which one was asked for
  const drawn = missing?.simplerChord ? displayChord(missing.simplerChord, notation) : shown;
  const stringNames = isStringInstrument(instrument) && tuning ? stringLabels(instrument, tuning) : undefined;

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
            onClick={() => setInfoFor(infoShown ? null : lookup)}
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
      {piano?.length ? (
        <ShapePager key={lookup} labels={piano.map((_, i) => (i === 0 ? 'Root position' : `Inversion ${i}`))}>
          {piano.map((voicing, i) => (
            <PianoKeyboard key={i} voicing={voicing} useFlats={useFlats} notation={notation} label={`${shown} on piano`} />
          ))}
        </ShapePager>
      ) : diagrams.length ? (
        <ShapePager key={lookup} labels={diagrams.map((_, i) => `${i + 1} / ${diagrams.length}`)}>
          {diagrams.map((diagram, i) => (
            <ChordDiagram key={i} diagram={diagram} label={`${drawn} chord diagram`} stringNames={stringNames} />
          ))}
        </ShapePager>
      ) : (
        <div class="diagram-area">
          {piano && <p class="status">This chord name isn't recognized for piano.</p>}
          {!piano && state.kind === 'loading' && <p class="status">Loading…</p>}
          {!piano && state.kind === 'error' && <p class="status error">Couldn't load this chord.</p>}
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
