import { describe, expect, it } from 'vitest';
import {
  addBar,
  clampCursor,
  clearCell,
  deleteColumn,
  emptyStaff,
  hasNotes,
  insertColumn,
  isStringLine,
  moveCursor,
  renameStrings,
  staffOf,
  stringNames,
  writeFret,
} from '../src/model/tabStaff';

// Ported from the app's TabStaffTest.

/** The strings of the app's `TabTuning`s, lowest first */
const tuning = (notes: string) => notes.split(' ');
const STANDARD = tuning('E A D G B E');
const DROP_D = tuning('D A D G B E');
const OPEN_D = tuning('D A D F# A D');
const HALF_STEP_DOWN = tuning('D# G# C# F# A# D#');

const staff = ['e|-----0-----|', 'B|---1---1---|', 'G|--2-----2--|'];

describe('tabStaff', () => {
  it('takes string names from the tuning, highest first', () => {
    expect(stringNames(STANDARD)).toEqual(['e', 'B', 'G', 'D', 'A', 'E']);
    expect(stringNames(DROP_D)).toEqual(['E', 'B', 'G', 'D', 'A', 'D']);
    expect(stringNames(OPEN_D)).toEqual(['d', 'A', 'F#', 'D', 'A', 'D'].map((n) => n.padEnd(2)));
    expect(stringNames(HALF_STEP_DOWN)).toEqual(['d#', 'A#', 'F#', 'C#', 'G#', 'D#']);
  });

  it('gives staffs as many strings as the tuning', () => {
    const bass = emptyStaff(stringNames(['E', 'A', 'D', 'G']), 4);
    expect(bass).toEqual(['G|----|', 'D|----|', 'A|----|', 'E|----|']);
    const sevenString = emptyStaff(stringNames(['B', 'E', 'A', 'D', 'G', 'B', 'E']));
    expect(sevenString).toHaveLength(7);
    expect(sevenString.every((line) => isStringLine(line))).toBe(true);
    // names of different widths still line up
    const openD = emptyStaff(stringNames(OPEN_D));
    expect(new Set(openD.map((line) => line.indexOf('|'))).size).toBe(1);
  });

  it('finds a staff as the run of string lines around a line', () => {
    const lines = [...staff, '', ...staff];
    expect(staffOf(lines, 1)).toEqual([0, 2]);
    expect(staffOf(lines, 6)).toEqual([4, 6]);
  });

  it('writes a fret over a dash', () => {
    const edit = writeFret(staff, { line: 0, column: 3 }, 5);
    expect(edit.lines[0]).toBe('e|-5---0-----|');
    expect(edit.lines.slice(1)).toEqual(staff.slice(1));
    expect(edit.cursor).toEqual({ line: 0, column: 3 });
  });

  it('gives a two-digit fret the next dash when it is free', () => {
    const edit = writeFret(staff, { line: 1, column: 2 }, 12);
    expect(edit.lines[1]).toBe('B|12-1---1---|');
    expect(edit.lines[0]).toBe(staff[0]);
  });

  it('widens the column on every string for a two-digit fret when the next cell is taken', () => {
    // the cell after the last column is the closing bar
    const edit = writeFret(staff, { line: 0, column: 12 }, 12);
    expect(edit.lines).toEqual(['e|-----0----12|', 'B|---1---1----|', 'G|--2-----2---|']);
  });

  it('clears the second digit when writing over a two-digit fret', () => {
    const twelve = writeFret(staff, { line: 1, column: 2 }, 12).lines;
    expect(writeFret(twelve, { line: 1, column: 2 }, 3).lines[1]).toBe('B|3--1---1---|');
    expect(clearCell(twelve, { line: 1, column: 2 }).lines[1]).toBe(staff[1]);
  });

  it('keeps a fret apart from the one beside it', () => {
    const five = writeFret(staff, { line: 0, column: 3 }, 5).lines;
    const after = writeFret(five, { line: 0, column: 4 }, 7);
    expect(after.lines[0]).toBe('e|-5-7--0-----|');
    expect(after.cursor).toEqual({ line: 0, column: 5 });
    expect(new Set(after.lines.map((line) => line.length)).size).toBe(1);

    const before = writeFret(five, { line: 0, column: 2 }, 7);
    expect(before.lines[0]).toBe('e|7-5---0-----|');
    expect(before.cursor).toEqual({ line: 0, column: 2 });

    // the second digit of a two-digit fret can still be changed
    const twelve = writeFret(staff, { line: 1, column: 2 }, 12).lines;
    expect(writeFret(twelve, { line: 1, column: 3 }, 3).lines[1]).toBe('B|13-1---1---|');
  });

  it('keeps a two-digit fret apart from the next', () => {
    const one = writeFret(staff, { line: 1, column: 3 }, 1);
    expect(one.lines[1]).toBe('B|-1-1---1---|');
    expect(writeFret(one.lines, one.cursor, 12).lines[1]).toBe('B|-12-1---1---|');
  });

  it('keeps the staff aligned when inserting and deleting a column', () => {
    const inserted = insertColumn(staff, { line: 1, column: 2 }).lines;
    expect(inserted).toEqual(['e|------0-----|', 'B|----1---1---|', 'G|---2-----2--|']);
    expect(deleteColumn(inserted, { line: 0, column: 2 }).lines).toEqual(staff);
  });

  it('puts a bar line on every string', () => {
    const edit = addBar(staff, { line: 0, column: 7 });
    expect(edit.lines).toEqual(['e|-----|0-----|', 'B|---1-|--1---|', 'G|--2--|---2--|']);
    expect(edit.cursor).toEqual({ line: 0, column: 8 });
  });

  it('keeps the cursor on cells with notes', () => {
    expect(clampCursor(staff, { line: 0, column: 0 })).toEqual({ line: 0, column: 2 });
    expect(clampCursor(staff, { line: 5, column: 40 })).toEqual({ line: 2, column: 12 });
  });

  it('adds a column when moving right past the end', () => {
    const edit = moveCursor(staff, { line: 0, column: 12 }, 1);
    expect(edit.lines).toEqual(['e|-----0------|', 'B|---1---1----|', 'G|--2-----2---|']);
    expect(edit.cursor).toEqual({ line: 0, column: 13 });
  });

  it('keeps the column when moving between strings', () => {
    expect(moveCursor(staff, { line: 0, column: 5 }, 0, 2).cursor).toEqual({ line: 2, column: 5 });
  });
});

describe('renaming the strings', () => {
  const BASS = tuning('E A D G');
  const DRUMS = ['B', 'S', 'HH', 'C'];
  /** A guitar staff with a note on its top and bottom strings, its strings named `names` (highest first) */
  const guitar = (...names: string[]) => names.map((name, i) => name + (i === 0 || i === 5 ? `|--${i}--|` : '|-----|'));
  const standard = guitar('e', 'B', 'G', 'D', 'A', 'E');
  const dropD = guitar('E', 'B', 'G', 'D', 'A', 'D');

  it('follows the tuning, with names as wide as each other', () => {
    expect(renameStrings(standard, STANDARD, DROP_D)).toEqual(dropD);
    expect(renameStrings(standard, STANDARD, OPEN_D)).toEqual(guitar('d ', 'A ', 'F#', 'D ', 'A ', 'D '));
    expect(renameStrings(guitar('d ', 'A ', 'F#', 'D ', 'A ', 'D '), OPEN_D, STANDARD)).toEqual(standard);
  });

  it('keeps the lowest strings for another instrument', () => {
    const bass = ['G|-----|', 'D|-----|', 'A|-----|', 'E|--5--|'];
    expect(renameStrings(standard, STANDARD, BASS)).toEqual(bass);
    expect(renameStrings(bass, BASS, STANDARD)).toEqual(['e|-----|', 'B|-----|', ...bass]);
    // a bass staff in a guitar tab is still a whole staff
    expect(renameStrings(bass, STANDARD, STANDARD)).toEqual(['e|-----|', 'B|-----|', ...bass]);
    expect(renameStrings(bass, BASS, DRUMS)).toEqual(['C |-----|', 'HH|-----|', 'S |-----|', 'B |--5--|']);
  });

  it('leaves what doesn’t fit the tuning', () => {
    // a riff on two of the strings
    expect(renameStrings(['A|--3--|', 'E|--0--|'], STANDARD, DROP_D)).toEqual(['A|--3--|', 'D|--0--|']);
    expect(renameStrings(['A|--3--|', 'E|--0--|'], STANDARD, BASS)).toEqual(['A|--3--|', 'E|--0--|']);
    // two staves, with and without a line between them
    expect(renameStrings([...standard, '', ...standard], STANDARD, DROP_D)).toEqual([...dropD, '', ...dropD]);
    expect(renameStrings([...standard, ...standard], STANDARD, DROP_D)).toEqual([...dropD, ...dropD]);
    // strings without names get them
    expect(renameStrings(guitar('', '', '', '', '', ''), STANDARD, DROP_D)).toEqual(dropD);
  });

  it('knows which staves have notes', () => {
    expect(hasNotes(staff)).toBe(true);
    expect(hasNotes(['HH|--x--|'])).toBe(true);
    expect(hasNotes(emptyStaff(stringNames(STANDARD)))).toBe(false);
    expect(hasNotes(emptyStaff(stringNames(DRUMS)))).toBe(false);
  });
});
