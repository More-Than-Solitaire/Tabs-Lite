import { useEffect, useMemo, useState } from 'preact/hooks';
import { fetchChordShapes } from '../../data/chords';
import { toDiagram, type Diagram } from '../../model/chordDiagram';
import { pianoVoicings } from '../../model/pianoChord';
import type { ChordChoice } from '../../model/chordInstruments';
import { ChordDiagram } from './ChordDiagram';
import { PianoKeyboard } from './PianoKeyboard';

interface Props {
  chords: string[];
  /** The instrument and tuning shown, after the Pro fallback (`chordChoice`). */
  choice: ChordChoice;
  useFlats: boolean;
  pinned: boolean;
  onPinnedChange: (pinned: boolean) => void;
  onChord: (chord: string) => void;
}

/** A row with a diagram of every chord in the tab; tapping one opens its dialog. */
export function ChordStrip({ chords, choice, useFlats, pinned, onPinnedChange, onChord }: Props) {
  return (
    <div class="chord-strip">
      <ul class="chord-strip-list" aria-label="Chords in this tab">
        {chords.map((chord) => (
          <li key={chord}>
            <button type="button" class="chord-strip-item" onClick={() => onChord(chord)} title={`Show ${chord} shapes`}>
              <span class="chord-strip-name">{chord}</span>
              <ChordPreview chord={chord} choice={choice} useFlats={useFlats} />
            </button>
          </li>
        ))}
      </ul>
      <button
        type="button"
        class="icon-button pin-button"
        aria-pressed={pinned}
        aria-label={pinned ? 'Unpin chord diagrams' : 'Pin chord diagrams to the top'}
        title={pinned ? 'Unpin chord diagrams' : 'Pin chord diagrams to the top'}
        onClick={() => onPinnedChange(!pinned)}
      >
        <PinIcon filled={pinned} />
      </button>
    </div>
  );
}

/** The first shape of a chord, or its root-position voicing on piano. */
function ChordPreview({ chord, choice, useFlats }: { chord: string; choice: ChordChoice; useFlats: boolean }) {
  const { instrument, tuning } = choice;
  const [diagram, setDiagram] = useState<Diagram | null | undefined>(undefined);

  useEffect(() => {
    if (instrument === 'piano' || !tuning) return;
    let cancelled = false;
    setDiagram(undefined);
    fetchChordShapes(chord, instrument, tuning.notes)
      .then((shapes) => !cancelled && setDiagram(shapes[0] ? toDiagram(shapes[0]) : null))
      .catch(() => !cancelled && setDiagram(null));
    return () => {
      cancelled = true;
    };
  }, [chord, instrument, tuning]);

  const voicing = useMemo(() => (instrument === 'piano' ? pianoVoicings(chord)?.[0] : undefined), [chord, instrument]);

  if (instrument === 'piano') {
    return voicing ? (
      <PianoKeyboard voicing={voicing} useFlats={useFlats} label={`${chord} on piano`} />
    ) : (
      <span class="chord-strip-missing">?</span>
    );
  }
  if (diagram === undefined) return <span class="chord-strip-missing" aria-label="Loading" />;
  if (diagram === null) return <span class="chord-strip-missing">?</span>;
  return <ChordDiagram diagram={diagram} label={`${chord} chord diagram`} />;
}

function PinIcon({ filled }: { filled: boolean }) {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true" class={filled ? 'pin-icon filled' : 'pin-icon'}>
      <path d="M16 3H8v2l1 1v5l-3 3v2h5v5l1 1 1-1v-5h5v-2l-3-3V6l1-1z" />
    </svg>
  );
}
