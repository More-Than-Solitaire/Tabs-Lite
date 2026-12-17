import { describe, expect, it } from 'vitest';
import {
  addBar,
  clampCursor,
  clearCell,
  deleteColumn,
  emptyStaff,
  insertColumn,
  isStringLine,
  moveCursor,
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
