import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks';
import { fetchChordShapes } from '../../data/chords';
import { displayChord, type ChordNotation } from '../../model/chord';
import { toDiagram, type Diagram } from '../../model/chordDiagram';
import { pianoVoicings } from '../../model/pianoChord';
import { chordRailColumns } from '../../model/tabLayout';
import type { ChordChoice } from '../../model/chordInstruments';
import { ChordDiagram } from './ChordDiagram';
import { PianoKeyboard } from './PianoKeyboard';

interface Props {
  chords: string[];
  /** The instrument and tuning shown, after the Pro fallback (`chordChoice`). */
  choice: ChordChoice;
  useFlats: boolean;
  /** How chord names are drawn; `chords` and clicks stay English. */
  notation?: ChordNotation;
  pinned: boolean;
  onPinnedChange: (pinned: boolean) => void;
  onChord: (chord: string) => void;
  /** Shown as a column at the side of the tab (pinned, in landscape) instead of a row above it. */
  rail?: boolean;
  /** In the rail, the most diagrams across it can be; it only goes wider than one if they don't fit on screen. */
  railMaxColumns?: number;
}

/** A row (or, pinned in landscape, a rail at the side) with a diagram of every chord in the tab; tapping one opens its dialog. */
export function ChordStrip({ chords, choice, useFlats, notation = 'english', pinned, onPinnedChange, onChord, rail = false, railMaxColumns = 1 }: Props) {
  const pinLabel = pinned ? 'Unpin chord diagrams' : 'Pin chord diagrams to the top';
  const list = useRef<HTMLUListElement>(null);
  const railColumns = useRailColumns(list, rail ? railMaxColumns : 1, chords);
  return (
    <div class={rail ? 'chord-strip chord-rail' : 'chord-strip'}>
      <ul class="chord-strip-list" aria-label="Chords in this tab" ref={list} style={rail ? { '--rail-diagrams': railColumns } : undefined}>
        {chords.map((chord) => (
          <li key={chord}>
            <button type="button" class="chord-strip-item" onClick={() => onChord(chord)} title={`Show ${displayChord(chord, notation)} shapes`}>
              <span class="chord-strip-name">{displayChord(chord, notation)}</span>
              <ChordPreview chord={chord} choice={choice} useFlats={useFlats} notation={notation} />
            </button>
          </li>
        ))}
      </ul>
      <button
        type="button"
        class="icon-button pin-button"
        aria-pressed={pinned}
        aria-label={pinLabel}
        title={pinLabel}
        onClick={() => onPinnedChange(!pinned)}
      >
        <PinIcon filled={pinned} />
      </button>
    </div>
  );
}

/**
 * How many diagrams across the rail's list is: one while they all fit in its height (its max-height,
 * under the toolbar), or up to `maxColumns` when they don't. Measured again as diagrams load and the
 * window resizes.
 */
function useRailColumns(list: { current: HTMLUListElement | null }, maxColumns: number, chords: string[]): number {
  const [columns, setColumns] = useState(1);
  useLayoutEffect(() => {
    const el = list.current;
    if (!el || maxColumns <= 1) {
      setColumns(1);
      return;
    }
    const fit = () => {
      const style = getComputedStyle(el);
      const items = [...el.children] as HTMLElement[];
      const gap = parseFloat(style.rowGap) || 0;
      const oneColumn = items.reduce((sum, item) => sum + item.offsetHeight, 0) + gap * Math.max(0, items.length - 1);
      const available = parseFloat(style.maxHeight) || el.clientHeight;
      setColumns(chordRailColumns(maxColumns, oneColumn, available));
    };
    fit();
    // diagrams change height as their shapes load; the available height changes with the window
    const observer = new ResizeObserver(fit);
    for (const item of el.children) observer.observe(item);
    window.addEventListener('resize', fit);
    return () => {
      observer.disconnect();
      window.removeEventListener('resize', fit);
    };
  }, [maxColumns, chords]);
  return columns;
}

/** The first shape of a chord, or its root-position voicing on piano. */
function ChordPreview({
  chord,
  choice,
  useFlats,
  notation,
}: {
  chord: string;
  choice: ChordChoice;
  useFlats: boolean;
  notation: ChordNotation;
}) {
  const shown = displayChord(chord, notation);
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
      <PianoKeyboard voicing={voicing} useFlats={useFlats} notation={notation} label={`${shown} on piano`} />
    ) : (
      <span class="chord-strip-missing">?</span>
    );
  }
  if (diagram === undefined) return <span class="chord-strip-missing" aria-label="Loading" />;
  if (diagram === null) return <span class="chord-strip-missing">?</span>;
  return <ChordDiagram diagram={diagram} label={`${shown} chord diagram`} />;
}

function PinIcon({ filled }: { filled: boolean }) {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true" class={filled ? 'pin-icon filled' : 'pin-icon'}>
      <path d="M16 3H8v2l1 1v5l-3 3v2h5v5l1 1 1-1v-5h5v-2l-3-3V6l1-1z" />
    </svg>
  );
}
