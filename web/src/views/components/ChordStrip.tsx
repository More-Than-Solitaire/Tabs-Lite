import { useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks';
import { displayChord, type ChordNotation } from '../../model/chord';
import { toDiagram } from '../../model/chordDiagram';
import { pianoVoicings } from '../../model/pianoChord';
import { chordRailColumns, draggedChordRailColumns, widestChordRail } from '../../model/tabLayout';
import type { ChordChoice } from '../../model/chordInstruments';
import { ChordDiagram } from './ChordDiagram';
import { PianoKeyboard } from './PianoKeyboard';
import { useChordShapes } from './useChordShapes';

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
  /** Whether the diagrams say which finger plays each note */
  fingers?: boolean;
  /** Whether the pin button is left out, where something else pins the diagrams */
  hidePin?: boolean;
  /** Shown as a column at the side of the tab (pinned, in landscape) instead of a row above it. */
  rail?: boolean;
  /** In the rail, the most diagrams across it can be until the user chooses; it only goes wider than one if they don't fit on screen. */
  railMaxColumns?: number;
  /** In the rail, how many diagrams across the user made it, or null if they haven't. */
  railColumns?: number | null;
  onRailColumnsChange?: (columns: number) => void;
}

/** A row (or, pinned in landscape, a rail at the side) with a diagram of every chord in the tab; tapping one opens its dialog. */
export function ChordStrip({
  chords,
  choice,
  useFlats,
  notation = 'english',
  pinned,
  onPinnedChange,
  onChord,
  fingers = true,
  hidePin = false,
  rail = false,
  railMaxColumns = 1,
  railColumns: chosenColumns = null,
  onRailColumnsChange,
}: Props) {
  const pinLabel = pinned ? 'Unpin chord diagrams' : 'Pin chord diagrams';
  const list = useRef<HTMLUListElement>(null);
  const fittedColumns = useRailColumns(list, rail ? railMaxColumns : 1, chords);
  const size = useRailSize(list, rail, chords);
  const [draggedColumns, setDraggedColumns] = useState<number | null>(null);
  const wanted = draggedColumns ?? chosenColumns;
  const railColumns = wanted === null ? fittedColumns : Math.min(wanted, size.widest);
  return (
    <div class={rail ? 'chord-strip chord-rail' : 'chord-strip'}>
      {rail && onRailColumnsChange && size.widest > 1 && (
        <RailHandle columns={railColumns} widest={size.widest} columnWidth={size.columnWidth} onDrag={setDraggedColumns} onChange={onRailColumnsChange} />
      )}
      <ul class="chord-strip-list" aria-label="Chords in this tab" ref={list} style={rail ? { '--rail-diagrams': railColumns } : undefined}>
        {chords.map((chord) => (
          <li key={chord}>
            <button type="button" class="chord-strip-item" onClick={() => onChord(chord)} title={`Show ${displayChord(chord, notation)} shapes`}>
              <span class="chord-strip-name">{displayChord(chord, notation)}</span>
              <ChordPreview chord={chord} choice={choice} useFlats={useFlats} notation={notation} fingers={fingers} />
            </button>
          </li>
        ))}
      </ul>
      {!hidePin && (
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
      )}
    </div>
  );
}

/**
 * The handle on the rail's edge: dragging it (or the arrow keys) makes the rail wider or narrower by
 * whole diagrams. `onDrag` gets the width during a drag, then null; `onChange` the one chosen.
 */
function RailHandle({
  columns,
  widest,
  columnWidth,
  onDrag,
  onChange,
}: {
  columns: number;
  widest: number;
  columnWidth: number;
  onDrag: (columns: number | null) => void;
  onChange: (columns: number) => void;
}) {
  const drag = useRef<{ x: number; start: number; columns: number } | null>(null);
  const end = (save: boolean) => {
    const done = drag.current;
    drag.current = null;
    if (!done) return;
    if (save && done.columns !== done.start) onChange(done.columns);
    onDrag(null);
  };
  const step = (by: number) => {
    const next = Math.min(widest, Math.max(1, columns + by));
    if (next !== columns) onChange(next);
  };
  return (
    <div
      class="chord-rail-handle"
      role="separator"
      tabIndex={0}
      aria-orientation="vertical"
      aria-label="Width of the pinned chords"
      aria-valuemin={1}
      aria-valuemax={widest}
      aria-valuenow={columns}
      aria-valuetext={columns === 1 ? '1 chord wide' : `${columns} chords wide`}
      title="Drag to resize"
      onPointerDown={(e) => {
        if (e.button !== 0) return;
        e.currentTarget.setPointerCapture(e.pointerId);
        drag.current = { x: e.clientX, start: columns, columns };
      }}
      onPointerMove={(e) => {
        const current = drag.current;
        if (!current) return;
        // the rail is at the right of the tab, so it grows to the left
        const next = draggedChordRailColumns(current.start, current.x - e.clientX, columnWidth, widest);
        if (next === current.columns) return;
        current.columns = next;
        onDrag(next);
      }}
      onPointerUp={() => end(true)}
      onPointerCancel={() => end(false)}
      onKeyDown={(e) => {
        if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
        // handled here, so it doesn't also turn the page
        e.preventDefault();
        step(e.key === 'ArrowLeft' ? 1 : -1);
      }}
    />
  );
}

/**
 * How wide one column of the rail is, with the gap beside it, and the most columns it can have: the
 * rail takes at most half the width it shares with the tab. Measured again as diagrams load and the
 * window resizes.
 */
function useRailSize(list: { current: HTMLUListElement | null }, rail: boolean, chords: string[]): { columnWidth: number; widest: number } {
  const [size, setSize] = useState({ columnWidth: 1, widest: 1 });
  useLayoutEffect(() => {
    const el = list.current;
    const body = el?.closest<HTMLElement>('.tab-body');
    if (!el || !body || !rail) return;
    const measure = () => {
      const gap = parseFloat(getComputedStyle(el).columnGap) || 0;
      const chordWidth = Math.max(1, ...([...el.children] as HTMLElement[]).map((item) => item.offsetWidth));
      const widest = widestChordRail(body.clientWidth / 2, chordWidth, gap, chords.length);
      const columnWidth = chordWidth + gap;
      setSize((current) => (current.columnWidth === columnWidth && current.widest === widest ? current : { columnWidth, widest }));
    };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(body);
    for (const item of el.children) observer.observe(item);
    return () => observer.disconnect();
  }, [rail, chords]);
  return size;
}

/**
 * How many diagrams across the rail's list is until the user chooses: one while they all fit in its height (its max-height,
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
  fingers,
}: {
  chord: string;
  choice: ChordChoice;
  useFlats: boolean;
  notation: ChordNotation;
  fingers: boolean;
}) {
  const shown = displayChord(chord, notation);
  const { instrument } = choice;
  const shapes = useChordShapes(chord, choice);
  // there's no room here to say that a simpler chord's shape isn't this chord's; the dialog does
  const first = shapes.kind === 'loaded' && !shapes.simplerChord ? shapes.shapes[0] : undefined;
  const diagram = useMemo(() => (first ? toDiagram(first) : null), [first]);

  const voicing = useMemo(() => (instrument === 'piano' ? pianoVoicings(chord)?.[0] : undefined), [chord, instrument]);

  if (instrument === 'piano') {
    return voicing ? (
      <PianoKeyboard voicing={voicing} useFlats={useFlats} notation={notation} label={`${shown} on piano`} />
    ) : (
      <span class="chord-strip-missing">?</span>
    );
  }
  if (shapes.kind === 'loading') return <span class="chord-strip-missing" aria-label="Loading" />;
  if (!diagram) return <span class="chord-strip-missing">?</span>;
  return <ChordDiagram diagram={diagram} label={`${shown} chord diagram`} fingers={fingers} small />;
}

function PinIcon({ filled }: { filled: boolean }) {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true" class={filled ? 'pin-icon filled' : 'pin-icon'}>
      <path d="M16 3H8v2l1 1v5l-3 3v2h5v5l1 1 1-1v-5h5v-2l-3-3V6l1-1z" />
    </svg>
  );
}
