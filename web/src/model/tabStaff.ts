/**
 * Editing tablature as a grid. Port of the app's `TabStaff.kt`; keep the two in step.
 *
 * A staff section's lines (see `EditorSection`) hold one or more staves; a staff is a run of string
 * lines (`e|--0--3--|`), one per string, lined up by character. Changes that affect a column
 * (inserting, deleting, widening for a two-digit fret) apply to every string of the staff, so it stays
 * aligned. Nothing assumes six strings: a staff has as many lines as its tuning has strings.
 */
import { STAFF_KINDS } from './newTab';
import { isStaffLine } from './tablature';

/** A cell of tablature: `line` is a line of a staff section (one string of a staff) and `column` a character in it */
export interface StaffCursor {
  line: number;
  column: number;
}

/** A staff section after a change, and where the cursor is */
export interface StaffEdit {
  lines: string[];
  cursor: StaffCursor;
}

const FILLER = '-';
const BAR = '|';

/** Symbols a cell can hold besides fret numbers: hammer-on, pull-off, slides, bend, release, vibrato, muted */
export const STAFF_SYMBOLS = 'hp/\\br~x';

/** Whether `line` is a string of a staff, and so editable as a grid */
export const isStringLine = isStaffLine;

/**
 * The names to write at the start of each string of a staff, highest string first as tab is written,
 * from the tuning's `strings` (lowest first). The top string is written in lower case when another
 * string has the same note, as in `e B G D A E`. Names are padded to the same width so the strings line up.
 */
export function stringNames(strings: string[]): string[] {
  const names = [...strings].reverse();
  if (names.length > 1 && names.slice(1).some((n) => n.toLowerCase() === names[0].toLowerCase())) names[0] = names[0].toLowerCase();
  const width = Math.max(0, ...names.map((n) => n.length));
  return names.map((n) => n.padEnd(width));
}

/** An empty staff for strings named `names` (see `stringNames`), `width` columns wide */
export function emptyStaff(names: string[], width = 24): string[] {
  return names.map((name) => name + BAR + FILLER.repeat(width) + BAR);
}

/** A string's name at the start of its line: before a bar (`F# |`, or a drum's `HH|`), or a note before a space */
const STRING_NAME = /^\s*[A-Za-z][A-Za-z#]?\s*(?=[|:])|^\s*[A-Ga-g][#b]?(?=\s)/;

/** The names of the strings in `lines`, in lower case; empty for one without a name */
const namesOf = (lines: string[]): string[] => lines.map((line) => (STRING_NAME.exec(line)?.[0] ?? '').trim().toLowerCase());

/** `line` without its string's name */
const bodyOf = (line: string): string => line.slice(STRING_NAME.exec(line)?.[0].length ?? 0);

/** Whether `lines` are named as a whole staff is, in any tuning or for drums */
const isWholeStaff = (lines: string[]): boolean => STAFF_KINDS.some((strings) => namesOf(emptyStaff(stringNames(strings))).join() === namesOf(lines).join());

/** Whether anything is written on the strings in `lines`, besides dashes and bars */
export const hasNotes = (lines: string[]): boolean => lines.some((line) => isStringLine(line) && /[a-z0-9]/i.test(bodyOf(line)));

/**
 * `lines` with their staves changed from the strings `from` to `to` (both lowest first). What's written stays on its
 * string, counted from the lowest one: strings are added or removed at the top. A staff that doesn't fit `from` stays.
 */
export function renameStrings(lines: string[], from: string[], to: string[]): string[] {
  const renamed: string[] = [];
  for (let i = 0; i < lines.length; ) {
    const [first, last] = staffOf(lines, i);
    const staff = lines.slice(first, last + 1);
    if (!isStringLine(staff[0])) renamed.push(...staff);
    else if (from.length > 0 && staff.length > from.length && staff.length % from.length === 0) {
      // staves without an empty line between them
      for (let at = 0; at < staff.length; at += from.length) renamed.push(...renameStaff(staff.slice(at, at + from.length), from, to));
    } else renamed.push(...renameStaff(staff, from, to));
    i += staff.length;
  }
  return renamed;
}

/** `renameStrings` of one `staff` */
function renameStaff(staff: string[], from: string[], to: string[]): string[] {
  const names = stringNames(to);
  const bodies = staff.map(bodyOf).map((body) => (/^[|: ]/.test(body) ? body : BAR + body));
  if (staff.length === names.length) return names.map((name, i) => name + bodies[i]);
  if (staff.length === from.length || isWholeStaff(staff)) {
    const added = Array<string>(Math.max(0, names.length - staff.length)).fill(bodies[0].replace(/[^|: ]/g, FILLER));
    const kept = [...added, ...bodies.slice(-names.length)];
    return names.map((name, i) => name + kept[i]);
  }
  // only some of the strings, as a riff can be written: each keeps its place in the tuning
  if (from.length !== to.length) return staff;
  const fromNames = stringNames(from).map((name) => name.trim().toLowerCase());
  const renamed: string[] = [];
  let next = 0;
  for (const [i, name] of namesOf(staff).entries()) {
    const string = fromNames.indexOf(name, next);
    if (string === -1) return staff;
    next = string + 1;
    renamed.push(names[string] + bodies[i]);
  }
  return renamed;
}

/** The first column of `line` that holds notes: just after the bar following the string name */
export function firstColumn(line: string): number {
  const bar = line.indexOf(BAR);
  return bar === -1 ? 0 : bar + 1;
}

/** The lines of the staff that `line` is a string of: the run of string lines around it, as `[first, last]` */
export function staffOf(lines: string[], line: number): [number, number] {
  if (line < 0 || line >= lines.length || !isStringLine(lines[line])) return [line, line];
  let first = line;
  while (first > 0 && isStringLine(lines[first - 1])) first--;
  let last = line;
  while (last < lines.length - 1 && isStringLine(lines[last + 1])) last++;
  return [first, last];
}

/** Keep `cursor` on a cell with notes: inside the staff's lines and after the string names */
export function clampCursor(lines: string[], cursor: StaffCursor): StaffCursor {
  if (lines.length === 0) return { line: 0, column: 0 };
  const line = clamp(cursor.line, 0, lines.length - 1);
  const text = lines[line];
  const first = firstColumn(text);
  const last = Math.max(lastColumn(text), first);
  return { line, column: clamp(cursor.column, first, last) };
}

/**
 * Write `fret` at the cursor. A two-digit fret takes the cell after it too; if that cell is taken on
 * this string (by a note or a bar), a column is inserted on every string so the staff stays aligned.
 * Writing over a two-digit fret clears its second digit.
 */
export function writeFret(lines: string[], cursor: StaffCursor, fret: number): StaffEdit {
  return write(lines, cursor, String(Math.max(0, fret)));
}

/** Write one of `STAFF_SYMBOLS` (or any single character) at the cursor */
export function writeSymbol(lines: string[], cursor: StaffCursor, symbol: string): StaffEdit {
  return write(lines, cursor, symbol);
}

/** Clear the cell at the cursor back to a dash (both digits of a two-digit fret) */
export function clearCell(lines: string[], cursor: StaffCursor): StaffEdit {
  return write(lines, cursor, FILLER);
}

/** Insert an empty column at the cursor on every string of its staff */
export function insertColumn(lines: string[], cursor: StaffCursor): StaffEdit {
  return insert(lines, cursor, FILLER);
}

/** Insert a bar line at the cursor on every string of its staff */
export function addBar(lines: string[], cursor: StaffCursor): StaffEdit {
  const edit = insert(lines, cursor, BAR);
  return { ...edit, cursor: { ...edit.cursor, column: edit.cursor.column + 1 } };
}

/** Remove the column at the cursor from every string of its staff */
export function deleteColumn(lines: string[], cursor: StaffCursor): StaffEdit {
  const at = clampCursor(lines, cursor);
  const [first, last] = staffOf(lines, at.line);
  // keep at least one column to write in
  if (lastColumn(lines[at.line]) <= firstColumn(lines[at.line])) return { lines, cursor: at };
  const newLines = lines.map((line, i) => (i >= first && i <= last && at.column < line.length ? line.slice(0, at.column) + line.slice(at.column + 1) : line));
  return { lines: newLines, cursor: clampCursor(newLines, at) };
}

/**
 * Move the cursor by `columns`, and by `strings` strings (skipping lines that aren't strings, such as
 * the gap between two staves). Moving right past the last column adds one, so a staff grows as it's written.
 */
export function moveCursor(lines: string[], cursor: StaffCursor, columns: number, strings = 0): StaffEdit {
  const at = clampCursor(lines, cursor);
  let line = at.line;
  const step = strings < 0 ? -1 : 1;
  for (let n = 0; n < Math.abs(strings); n++) {
    let next = line + step;
    while (next >= 0 && next < lines.length && !isStringLine(lines[next])) next += step;
    if (next >= 0 && next < lines.length) line = next;
  }
  const target = { line, column: at.column + columns };
  if (columns > 0 && isStringLine(lines[line]) && target.column > lastColumn(lines[line])) {
    return insertColumn(lines, { ...target, column: lastColumn(lines[line]) + 1 });
  }
  return { lines, cursor: clampCursor(lines, target) };
}

/** The last column that holds notes: before the closing bar, if the line has one */
function lastColumn(line: string): number {
  const trimmed = line.trimEnd();
  return trimmed.endsWith(BAR) && trimmed.length - 1 >= firstColumn(line) ? trimmed.length - 2 : trimmed.length - 1;
}

function insert(lines: string[], cursor: StaffCursor, c: string): StaffEdit {
  const clamped = clampCursor(lines, cursor);
  const at = cursor.column > clamped.column ? { ...clamped, column: cursor.column } : clamped;
  const [first, last] = staffOf(lines, at.line);
  const newLines = lines.map((line, i) => {
    if (i < first || i > last) return line;
    const padded = line.padEnd(at.column);
    return padded.slice(0, at.column) + c + padded.slice(at.column);
  });
  return { lines: newLines, cursor: at };
}

function write(lines: string[], cursor: StaffCursor, value: string): StaffEdit {
  if (lines.length === 0) return { lines, cursor: { line: 0, column: 0 } };
  let current = lines;
  let at = clampCursor(current, cursor);
  // the cursor is on a bar (or there's no room): make a column for the note
  const under = current[at.line][at.column];
  if (under === undefined || under === BAR) current = insert(current, at, FILLER).lines;
  const isFret = isDigit(value[0]);
  // over a digit, it may be one half of a two-digit fret that's being changed
  const overEmpty = current[at.line][at.column] === FILLER;
  if (isFret && overEmpty && isDigit(current[at.line][at.column - 1])) {
    current = insert(current, at, FILLER).lines;
    at = { ...at, column: at.column + 1 };
  }
  let text = current[at.line];
  // writing over a two-digit fret clears its second digit
  if (isDigit(text[at.column]) && isDigit(text[at.column + 1])) text = text.slice(0, at.column + 1) + FILLER + text.slice(at.column + 2);
  if (value.length > 1 && text[at.column + 1] !== FILLER) {
    // no room on this string: widen the column on every string
    current = current.map((line, i) => (i === at.line ? text : line));
    current = insert(current, { ...at, column: at.column + 1 }, FILLER).lines;
    text = current[at.line];
  }
  text = text.slice(0, at.column) + value + text.slice(at.column + value.length);
  current = current.map((line, i) => (i === at.line ? text : line));
  if (isFret && (overEmpty || value.length > 1) && isDigit(text[at.column + value.length])) {
    current = insert(current, { ...at, column: at.column + value.length }, FILLER).lines;
  }
  return { lines: current, cursor: at };
}

const isDigit = (c: string | undefined) => c !== undefined && c >= '0' && c <= '9';

const clamp = (value: number, min: number, max: number) => Math.min(Math.max(value, min), max);
