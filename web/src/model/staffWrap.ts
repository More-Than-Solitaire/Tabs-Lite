/**
 * Wraps tablature that's too wide for the screen a staff at a time: every string is cut at the same column, so the
 * strings still line up, like the systems of printed music. Wrapping each line on its own would mix the strings up.
 */
import { isStaffLine } from './tablature';
import { isTablatureLine } from './pageTurner';
import type { InlinePart, TabLine } from './tabContent';

/** A range of lines or columns: `start` inclusive, `end` exclusive. */
export interface Range {
  start: number;
  end: number;
}

/** A string's name and first bar, for strings `isStaffLine` turns down: with a note after them (`e|--3--| let ring`) or few dashes (`B|-8~~~~|`) */
const NAMED_STRING = /^\s*[A-Ga-g][#b]?\s*\|.*[-~|]/;
/** A string with no bar after its name (`e--3--|`) */
const UNBARRED_STRING = /^\s*[A-Ga-g][#b]?\s*[-:]/;
/** Lines written over or under a staff's columns (chords, counts, `PM---|`) start with spaces, unlike headings and lyrics */
const INDENTED = /^\s{2,}\S/;
/** The narrowest a row may be cut at a bar line, as a share of the width; shorter ones would leave most of it empty */
const MIN_BAR_ROW = 0.4;

/** Whether a line is one string of a staff, even with a note written after it. */
export const isString = (text: string) => isStaffLine(text) || NAMED_STRING.test(text) || (UNBARRED_STRING.test(text) && isTablatureLine(text));

/**
 * The staves in a block's lines: two or more strings in a row, with the lines written over or under their columns.
 * `isChordRow` says whether a line is only chords, which belong to the staff however they're indented.
 */
export function findStaves(texts: string[], isChordRow: (line: number) => boolean = () => false): Range[] {
  const belongs = (line: number) => isChordRow(line) || INDENTED.test(texts[line]);
  const staves: Range[] = [];
  let free = 0; // the first line that isn't in a staff yet
  for (let i = 0; i < texts.length; i++) {
    if (!isString(texts[i])) continue;
    let start = i;
    let end = i + 1;
    while (end < texts.length && isString(texts[end])) end++;
    i = end - 1;
    if (end - start < 2) continue;
    while (start > free && belongs(start - 1)) start--;
    // a chord row under a staff is the next staff's, and so is anything directly over more strings
    let below = end;
    while (below < texts.length && !isString(texts[below]) && !isChordRow(below) && INDENTED.test(texts[below])) below++;
    if (below === texts.length || !(isString(texts[below]) || isChordRow(below))) end = below;
    staves.push({ start, end });
    free = end;
  }
  return staves;
}

/** Whether cutting before `column` leaves every string's frets, techniques and repeat bars (`12`, `5h7`, `||:`) whole */
function cutsCleanly(strings: string[], column: number): boolean {
  const inBar = (s: string) => s[column - 1] === '|' && /[|:*]/.test(s[column]);
  return strings.every((s) => column >= s.length || (!inBar(s) && (/[-\s|]/.test(s[column - 1]) || /[-\s|]/.test(s[column]))));
}

/** Whether `column` is just after a bar line on every string that reaches it, and not inside a double or repeat bar */
function isAfterBar(strings: string[], column: number): boolean {
  const reaching = strings.filter((s) => s.length >= column);
  return reaching.length > 0 && reaching.every((s) => s[column - 1] === '|' && !/[|:*]/.test(s[column] ?? ''));
}

/**
 * The columns each row of a staff shows when `columns` characters fit across: cut after the last bar line that fits,
 * or else where no fret is split. One row, the whole staff, if it fits. `drawnWidth` is how far what's drawn over the staff
 * reaches, which can be past the end of its strings.
 */
export function staffRows(texts: string[], columns: number, drawnWidth = 0): Range[] {
  const width = Math.max(1, Math.floor(columns));
  const length = Math.max(drawnWidth, ...texts.map((t) => t.trimEnd().length));
  const strings = texts.filter(isString);
  const lastCut = (from: number, to: number, allowed: (column: number) => boolean) => {
    for (let column = to; column > from; column--) if (allowed(column)) return column;
    return null;
  };

  const rows: Range[] = [];
  let start = 0;
  while (length - start > width) {
    const limit = start + width;
    const end =
      lastCut(start + Math.floor(width * MIN_BAR_ROW), limit, (c) => isAfterBar(strings, c)) ??
      lastCut(start, limit, (c) => cutsCleanly(strings, c)) ??
      limit;
    rows.push({ start, end });
    start = end;
  }
  rows.push({ start, end: length });
  return rows;
}

/** The part of a line in `columns`, with the chords over it. */
export function sliceTabLine(line: TabLine, { start, end }: Range): TabLine {
  return {
    text: line.text.slice(start, end),
    chords: line.chords.filter((c) => c.column >= start && c.column < end).map((c) => ({ ...c, column: c.column - start })),
  };
}

/** The text of an inline line, or null if it has links or chords, which are drawn at their own width. */
export function plainText(parts: InlinePart[]): string | null {
  return parts.every((p) => p.kind === 'text') ? parts.map((p) => p.text).join('') : null;
}
