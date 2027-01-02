import { options, type ComponentChildren, type RefObject } from 'preact';
import { useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks';
import { displayChord, type ChordNotation } from '../../model/chord';
import { isTablatureLine } from '../../model/pageTurner';
import { findStaves, isString, plainText, sliceTabLine, staffRows, type Range } from '../../model/staffWrap';
import { TAB_LINE_HEIGHT } from '../../model/tabLayout';
import { linkify, toLyricUnits, type ContentBlock, type InlinePart, type LyricUnit, type TabLine } from '../../model/tabContent';

/** A chord was clicked, with the one the tab has there if it's simplified, and its place in the `ChordSequence` if it has one */
export type ChordClick = (chord: string, original?: string, event?: number) => void;

type ChordProps = {
  onChord: ChordClick;
  /** How chord names are drawn. Clicks always pass the English name. */
  notation: ChordNotation;
  /** Whether this is a copy of a tab that's on the page already, which the keyboard skips */
  copy?: boolean;
  /** Whether the chords are being followed, when a click on one follows from it */
  following?: boolean;
};

/** Renders parsed tab content (used by the tab page and the create-tab preview). */
export function TabContentBlocks({
  blocks,
  onChord,
  notation = 'english',
  fontSize,
  compact = false,
  tablatureColumns,
  copy = false,
  following = false,
  class: className,
}: {
  blocks: ContentBlock[];
  onChord: ChordClick;
  notation?: ChordNotation;
  /** In px; the page's text size if left out */
  fontSize?: number;
  /** Whether to leave less space between lines and sections */
  compact?: boolean;
  /** How many characters of tablature fit across, or null for any number; measured if left out */
  tablatureColumns?: number | null;
  copy?: boolean;
  /** Whether the chords are being followed, when a click on one follows from it */
  following?: boolean;
  class?: string;
}) {
  const container = useRef<HTMLDivElement>(null);
  const probe = useRef<HTMLSpanElement>(null);
  const measured = useTablatureColumns(container, probe, tablatureColumns === undefined);
  const columns = tablatureColumns === undefined ? measured : tablatureColumns;
  return (
    <div
      ref={container}
      class={['tab-content', compact && 'compact', className].filter(Boolean).join(' ')}
      style={{ fontSize: fontSize === undefined ? undefined : `${fontSize}px`, '--tab-line-height': TAB_LINE_HEIGHT }}
    >
      <span ref={probe} class="tablature column-probe" aria-hidden="true">
        {PROBE_TEXT}
      </span>
      {blocks.map((block, i) => (
        <Block key={i} block={block} columns={columns} onChord={onChord} notation={notation} copy={copy} following={following} />
      ))}
    </div>
  );
}

/** Text of a known length, measured to tell how wide a character of tablature is */
const PROBE_TEXT = '0'.repeat(20);

/** The text size on paper, in CSS px: 10pt, as in the stylesheet's print rules */
const PRINT_FONT_PX = 40 / 3;
/** The width tablature is cut to fit on paper, in CSS px: 7 inches, which A4 and Letter have between browsers' usual margins */
const PRINT_WIDTH_PX = 7 * 96;

/** Runs `update`, which sets state, and renders it before returning: the page is printed as it is when `beforeprint` ends */
function renderNow(update: () => void) {
  const { debounceRendering } = options;
  options.debounceRendering = (render) => render();
  update();
  options.debounceRendering = debounceRendering;
}

/** How many characters of tablature fit across the content, kept up to date (and for the paper, while printing), or null before it's measured or while not `active`. */
function useTablatureColumns(container: RefObject<HTMLElement | null>, probe: RefObject<HTMLElement | null>, active: boolean): number | null {
  const [columns, setColumns] = useState<number | null>(null);
  // before the first paint, so tablature isn't seen wrapping twice
  useLayoutEffect(() => {
    const outer = container.current;
    const text = probe.current;
    if (!active || !outer || !text) return;
    let printing = false;
    const characterWidth = () => text.getBoundingClientRect().width / PROBE_TEXT.length;
    const measure = () => {
      const character = characterWidth();
      if (!printing && character > 0 && outer.clientWidth > 0) setColumns(Math.floor(outer.clientWidth / character));
    };
    // the paper's layout can't be measured, but its text size is known
    const beforePrint = () => {
      const character = characterWidth() * (PRINT_FONT_PX / parseFloat(getComputedStyle(text).fontSize));
      if (!(character > 0)) return;
      printing = true;
      renderNow(() => setColumns(Math.floor(PRINT_WIDTH_PX / character)));
    };
    const afterPrint = () => {
      printing = false;
      measure();
    };
    measure();
    // the probe's size changes with the text size and when the font loads
    const observer = new ResizeObserver(measure);
    observer.observe(outer);
    observer.observe(text);
    window.addEventListener('beforeprint', beforePrint);
    window.addEventListener('afterprint', afterPrint);
    return () => {
      observer.disconnect();
      window.removeEventListener('beforeprint', beforePrint);
      window.removeEventListener('afterprint', afterPrint);
    };
  }, [active]);
  return columns;
}

/** A block's lines, drawn with `line`, except staves too wide for the screen, which are cut into rows of `columns` characters. */
function wrapStaves<Line>(
  lines: Line[],
  columns: number | null,
  text: (line: Line) => string,
  isChordRow: (line: Line) => boolean,
  chordsWidth: (line: Line) => number,
  slice: (line: Line, columns: Range) => Line,
  draw: (line: Line, key: string | number) => ComponentChildren,
): ComponentChildren[] {
  const staves = columns === null ? [] : findStaves(lines.map(text), (i) => isChordRow(lines[i]));
  const drawn: ComponentChildren[] = [];
  let next = 0;
  for (const { start, end } of staves) {
    const staff = lines.slice(start, end);
    const rows = staffRows(staff.map(text), columns!, Math.max(...staff.map(chordsWidth)));
    if (rows.length === 1) continue; // it fits, so it's drawn with the lines around it
    for (; next < start; next++) drawn.push(draw(lines[next], next));
    rows.forEach((row, r) => {
      const rowLines = staff
        .map((line) => ({ whole: line, part: slice(line, row) }))
        // a chord or count line with nothing over this row would only leave a gap
        .filter(({ whole, part }) => isString(text(whole)) || isChordRow(part) || text(part).trim() !== '');
      drawn.push(
        <div key={`${start}-${r}`} class="staff-row">
          {rowLines.map(({ part }, i) => draw(part, i))}
        </div>,
      );
    });
    next = end;
  }
  for (; next < lines.length; next++) drawn.push(draw(lines[next], next));
  return drawn;
}

function Block({ block, columns, onChord, notation, copy, following }: { block: ContentBlock; columns: number | null } & ChordProps) {
  const space = `${block.spaceBefore ? ' space-before' : ''}${block.tight ? ' tight' : ''}`;
  const lines = useMemo(
    () =>
      block.tab
        ? wrapStaves<TabLine>(
            block.lines,
            columns,
            (line) => line.text,
            (line) => line.chords.length > 0 && line.text.trim() === '',
            (line) => Math.max(0, ...line.chords.map((c) => c.column + 1)),
            sliceTabLine,
            (line, key) => <LyricLine key={key} line={line} onChord={onChord} notation={notation} copy={copy} following={following} />,
          )
        : wrapStaves<InlinePart[]>(
            block.lines,
            columns,
            (parts) => plainText(parts) ?? '',
            () => false,
            () => 0,
            (parts, { start, end }) => linkify((plainText(parts) ?? '').slice(start, end)),
            (parts, key) => (
              <div key={key} class={plainText(parts)?.trim() === '' ? 'line blank' : parts.some((p) => p.kind === 'text' && isTablatureLine(p.text)) ? 'line tablature' : 'line'}>
                {parts.length ? parts.map((part, j) => <Part key={j} part={part} onChord={onChord} notation={notation} copy={copy} following={following} />) : ' '}
              </div>
            ),
          ),
    [block, columns, onChord, notation, copy, following],
  );
  return <div class={`block ${block.tab ? 'tab-block' : 'inline-block'}${space}`}>{lines}</div>;
}

function LyricLine({ line, ...props }: { line: TabLine } & ChordProps) {
  const units = useMemo(() => toLyricUnits(line), [line]);
  return (
    <div class={`line lyric-line${isTablatureLine(line.text) ? ' tablature' : ''}`}>
      {units.length ? units.map((unit, i) => <Unit key={i} unit={unit} {...props} />) : ' '}
    </div>
  );
}

function Unit({ unit, ...props }: { unit: LyricUnit } & ChordProps) {
  if (!('chords' in unit)) return <>{unit.text}</>;
  const { text, chords } = unit;
  // Each chord sits after a slot as wide as the wider of: the text up to its letter (drawn
  // invisibly), or the chords before it plus a space. So a chord stays over its letter unless the
  // chord before it is in the way, without measuring anything, in any font.
  let slot: ComponentChildren = null;
  for (let i = 0; i < chords.length; i++) {
    slot = (
      <span class="chord-slot">
        <span class="chord-slot-text">{text.substring(0, chords[i].offset)}</span>
        {i > 0 && (
          <span>
            {slot}
            <ChordButton {...chords[i - 1]} {...props} />
            <span class="chord-gap">{'\u00a0'}</span>
          </span>
        )}
      </span>
    );
  }
  const last = chords[chords.length - 1];
  return (
    <span class="word">
      <span class="word-chords">
        {slot}
        <ChordButton {...last} {...props} />
        {/* a space after the last chord too, so the next word's chords stay clear of it */}
        <span class="chord-gap">{'\u00a0'}</span>
      </span>
      <span class="word-text">{text}</span>
    </span>
  );
}

function Part({ part, ...props }: { part: InlinePart } & ChordProps) {
  switch (part.kind) {
    case 'text':
      return <>{part.text}</>;
    case 'link':
      return (
        <a href={part.href} tabIndex={props.copy ? -1 : undefined} target="_blank" rel="noopener noreferrer">
          {part.text}
        </a>
      );
    case 'chord':
      return <ChordButton chord={part.chord} original={part.original} event={part.event} {...props} inline />;
  }
}

function ChordButton({
  chord,
  original,
  event,
  onChord,
  notation,
  copy,
  following,
  inline,
}: { chord: string; original?: string; event?: number; inline?: boolean } & ChordProps) {
  return (
    <button
      type="button"
      tabIndex={copy ? -1 : undefined}
      class={`chord${inline ? ' inline-chord' : ''}${original ? ' simplified' : ''}`}
      title={original && `Simplified. The tab has ${displayChord(original, notation)}.`}
      data-event={event}
      data-original={original}
      aria-description={following && event !== undefined ? 'Follow from here. Long press: show chord chart.' : undefined}
      onClick={() => onChord(chord, original, event)}
    >
      {displayChord(chord, notation)}
    </button>
  );
}
