/**
 * What the visual tab editor shows and how it changes: the content, the cursor, and the fret pad that
 * writes in a staff of tablature. The parts of the app's `CreateTabViewModel` that run the visual
 * editor (`sectionTextChanged`, `staffCellTapped`, `fretPadKey`, …); keep the two in step.
 */
import {
  addChordAtCursorOf,
  backspaceChord,
  contentFromMarkup,
  copyText,
  editSection,
  endOfContent,
  insertSectionHeader,
  insertStaff,
  positionIn,
  removeLines,
  replaceLines,
  sectionIndexOf,
  spreadChordRow,
  textOf,
  withTextLineAt,
  type CopiedText,
  type DocPosition,
  type EditorContent,
  type EditorSection,
} from './editorContent';
import { sanitizeChordName } from './tabDocument';
import { DRUM_LINES, NO_TUNING, tuningStrings } from './newTab';
import {
  addBar,
  clampCursor,
  clearCell,
  deleteColumn,
  emptyStaff,
  firstColumn,
  insertColumn,
  isStringLine,
  moveCursor,
  stringNames,
  writeFret,
  writeSymbol,
  type StaffCursor,
  type StaffEdit,
} from './tabStaff';

/** The cursor, or selected text, in the document. `start` is never after `end`. */
export interface DocSelection {
  start: DocPosition;
  end: DocPosition;
}

export interface DocumentEditorState {
  content: EditorContent;
  selection: DocSelection | null;
  /** The fret pad writes in the staff with the cursor */
  fretPadOpen: boolean;
  /** The staff with the cursor is shown as text to type in, instead of as a grid */
  staffAsText: boolean;
  /** Goes up whenever the cursor should take the focus */
  focusRequest: number;
  /** The last digit written with the fret pad, which a second one written soon after makes a two-digit fret */
  lastDigit: { cursor: StaffCursor; digit: number; time: number } | null;
  /** The text copied or cut last, if it had chords; pasting it brings them back */
  copied: CopiedText | null;
}

/** A key on the fret pad, which writes in a staff of tablature */
export type FretPadKey =
  | { kind: 'digit'; digit: number }
  | { kind: 'symbol'; symbol: string }
  | { kind: 'clear' | 'left' | 'right' | 'up' | 'down' | 'insertColumn' | 'deleteColumn' | 'bar' };

/** How soon a second digit has to follow the first to make a two-digit fret */
export const TWO_DIGIT_WINDOW_MS = 1000;

export function documentEditorState(markup: string): DocumentEditorState {
  return { content: contentFromMarkup(markup), selection: null, fretPadOpen: false, staffAsText: false, focusRequest: 0, lastDigit: null, copied: null };
}

/** The editor showing `markup` instead, as when a file is imported */
export function startEditing(state: DocumentEditorState, markup: string): DocumentEditorState {
  return { ...state, content: contentFromMarkup(markup), selection: null, fretPadOpen: false, staffAsText: false, lastDigit: null };
}

/** The text from `start` to `end` of the section at `sectionIndex` was copied, or is about to be cut */
export function textCopied(state: DocumentEditorState, sectionIndex: number, start: number, end: number): DocumentEditorState {
  const section = state.content.sections[sectionIndex];
  if (!section) return state;
  const text = textOf(state.content, section);
  return { ...state, copied: copyText(state.content, positionIn(text, section.start, start), positionIn(text, section.start, end)) };
}

/** The text field showing the section at `sectionIndex` changed: its text, or just where the cursor is */
export function sectionTextChanged(state: DocumentEditorState, sectionIndex: number, text: string, selectionStart: number, selectionEnd: number): DocumentEditorState {
  const section = state.content.sections[sectionIndex];
  if (!section) return state;
  const textChanged = text !== textOf(state.content, section);
  const backspaced = textChanged ? backspaceChord(state.content, sectionIndex, text, state.selection, Math.max(selectionStart, selectionEnd)) : null;
  if (backspaced) return movedTo(state, ...backspaced);
  const clip = state.copied ? { copied: state.copied, selection: state.selection, cursor: Math.max(selectionStart, selectionEnd) } : undefined;
  const content = textChanged ? editSection(state.content, sectionIndex, text, clip, Math.max(selectionStart, selectionEnd)) : state.content;
  // the edited section's lines start where they did, so the field's selection maps onto them directly
  const start = positionIn(text, section.start, Math.min(selectionStart, selectionEnd));
  const end = positionIn(text, section.start, Math.max(selectionStart, selectionEnd));
  // typing a line of tablature moves it into a staff of its own; the cursor goes with it, to keep typing
  const movedIntoStaff = textChanged && sectionIndexOf(content, start) !== sectionIndex;
  return {
    ...state,
    content,
    selection: { start, end },
    focusRequest: movedIntoStaff ? state.focusRequest + 1 : state.focusRequest,
    fretPadOpen: false,
    staffAsText: movedIntoStaff ? true : section.kind === 'text' ? false : state.staffAsText,
  };
}

/**
 * The cursor was placed in the text by a click or a key: in a row of chords, make room under them for it to get to
 * where they're drawn
 */
export function cursorPlaced(state: DocumentEditorState): DocumentEditorState {
  const { selection } = state;
  if (!selection || state.fretPadOpen || selection.start.line !== selection.end.line || selection.start.column !== selection.end.column) return state;
  const [content, cursor] = spreadChordRow(state.content, selection.start);
  return content === state.content ? state : movedTo(state, content, cursor);
}

/** Put the cursor at the end of the content, as when the empty space below it is clicked */
export function placeCursorAtEnd(state: DocumentEditorState): DocumentEditorState {
  const [content, cursor] = spreadChordRow(state.content, endOfContent(state.content));
  return { ...movedTo(state, content, cursor), staffAsText: false };
}

/** Whether an edit added a staff of tablature, which needs a tuning to name its strings */
export function addedStaff(before: DocumentEditorState, after: DocumentEditorState): boolean {
  const staves = (state: DocumentEditorState) => state.content.sections.filter((s) => s.kind === 'staff').length;
  return staves(after) > staves(before);
}

/** A cell of the staff at `sectionIndex` was clicked: `line` of the staff, `column` characters in */
export function staffCellTapped(state: DocumentEditorState, sectionIndex: number, line: number, column: number): DocumentEditorState {
  const section = staffSection(state, sectionIndex);
  if (!section) return state;
  const lines = staffLines(state.content, section);
  // a line that isn't a string of a staff can only be edited as text
  if (!lines[line] || !isStringLine(lines[line])) return editStaffAsText(state, sectionIndex);
  const cursor = clampCursor(lines, { line, column });
  return { ...state, selection: collapsed({ line: section.start + cursor.line, column: cursor.column }), staffAsText: false, fretPadOpen: true, lastDigit: null };
}

/** A key of the fret pad (or the keyboard, while a staff has the cursor) was pressed; `now` is the time in ms */
export function fretPadKey(state: DocumentEditorState, key: FretPadKey, now: number): DocumentEditorState {
  const position = state.selection?.start;
  const index = position ? sectionIndexOf(state.content, position) : null;
  const section = index === null ? undefined : staffSection(state, index);
  if (!position || !section) return state;
  const lines = staffLines(state.content, section);
  const cursor = { line: position.line - section.start, column: position.column };
  let lastDigit: DocumentEditorState['lastDigit'] = null;
  let edit: StaffEdit;
  switch (key.kind) {
    case 'digit': {
      const previous = state.lastDigit;
      // a second digit pressed quickly on the same cell makes a two-digit fret
      const twoDigits =
        !!previous &&
        previous.cursor.line === cursor.line &&
        previous.cursor.column === cursor.column &&
        now - previous.time < TWO_DIGIT_WINDOW_MS &&
        previous.digit >= 1 &&
        previous.digit <= 2;
      lastDigit = twoDigits ? null : { cursor, digit: key.digit, time: now };
      edit = writeFret(lines, cursor, twoDigits ? previous.digit * 10 + key.digit : key.digit);
      break;
    }
    case 'symbol':
      edit = writeSymbol(lines, cursor, key.symbol);
      break;
    case 'clear':
      edit = clearCell(lines, cursor);
      break;
    case 'left':
      edit = moveCursor(lines, cursor, -1);
      break;
    case 'right':
      edit = moveCursor(lines, cursor, 1);
      break;
    case 'up':
      edit = moveCursor(lines, cursor, 0, -1);
      break;
    case 'down':
      edit = moveCursor(lines, cursor, 0, 1);
      break;
    case 'insertColumn':
      edit = insertColumn(lines, cursor);
      break;
    case 'deleteColumn':
      edit = deleteColumn(lines, cursor);
      break;
    case 'bar':
      edit = addBar(lines, cursor);
      break;
  }
  const changed = edit.lines.some((line, i) => line !== lines[i]);
  return {
    ...state,
    content: changed ? replaceLines(state.content, section.start, edit.lines) : state.content,
    selection: collapsed({ line: section.start + edit.cursor.line, column: edit.cursor.column }),
    lastDigit,
  };
}

export function closeFretPad(state: DocumentEditorState): DocumentEditorState {
  return state.fretPadOpen ? { ...state, fretPadOpen: false, lastDigit: null } : state;
}

/** Type in the staff at `sectionIndex` as plain text instead of with the fret pad */
export function editStaffAsText(state: DocumentEditorState, sectionIndex: number): DocumentEditorState {
  const section = state.content.sections[sectionIndex];
  if (!section) return state;
  const position = state.selection?.start;
  const cursorIsElsewhere = !position || sectionIndexOf(state.content, position) !== sectionIndex;
  return {
    ...state,
    selection: cursorIsElsewhere ? collapsed({ line: section.start, column: 0 }) : state.selection,
    fretPadOpen: false,
    staffAsText: true,
    focusRequest: state.focusRequest + 1,
    lastDigit: null,
  };
}

export function deleteStaff(state: DocumentEditorState, sectionIndex: number): DocumentEditorState {
  const section = staffSection(state, sectionIndex);
  if (!section) return state;
  return { ...state, content: removeLines(state.content, section.start, section.end), selection: null, fretPadOpen: false, staffAsText: false, lastDigit: null };
}

/**
 * Put a chord above the character after the cursor, or in a row after the chord before it if no words are between. With
 * the cursor in a staff of tablature, the chord goes on a line below it.
 */
export function addChordAtCursor(state: DocumentEditorState, name: string): DocumentEditorState {
  if (!sanitizeChordName(name)) return state;
  const before = cursorOrEnd(state);
  const [withLine, at] = withTextLineAt(state.content, before);
  const [content, cursor] = addChordAtCursorOf(withLine, at, name);
  return cursor === before ? { ...state, content } : { ...movedTo(state, content, cursor), staffAsText: false };
}

/** Start a new section such as `[Chorus]` at the cursor */
export function addSectionHeader(state: DocumentEditorState, name: string): DocumentEditorState {
  const [content, cursor] = insertSectionHeader(state.content, cursorOrEnd(state).line, name);
  return movedTo(state, content, cursor);
}

/** Add an empty staff of tablature below the line with the cursor, its strings named after `tuning` */
export function insertTablature(state: DocumentEditorState, tuning: string): DocumentEditorState {
  // drums have no tuning, so their lines are the kit's
  const staff = emptyStaff(stringNames(tuning === NO_TUNING ? DRUM_LINES : tuningStrings(tuning)));
  const [content, cursor] = insertStaff(state.content, cursorOrEnd(state).line, staff);
  return { ...movedTo(state, content, { ...cursor, column: firstColumn(staff[0]) }), staffAsText: false, fretPadOpen: true };
}

/** The staff cell the cursor is on, if the fret pad is writing in the staff at `sectionIndex` */
export function staffCursorIn(state: DocumentEditorState, sectionIndex: number): StaffCursor | null {
  const section = state.content.sections[sectionIndex];
  const position = state.selection?.start;
  if (!state.fretPadOpen || !section || !position || sectionIndexOf(state.content, position) !== sectionIndex) return null;
  return { line: position.line - section.start, column: position.column };
}

/** The editor showing `content` with the cursor moved to `cursor`, which takes the focus */
function movedTo(state: DocumentEditorState, content: EditorContent, cursor: DocPosition): DocumentEditorState {
  return { ...state, content, selection: collapsed(cursor), focusRequest: state.focusRequest + 1, fretPadOpen: false, lastDigit: null };
}

/** The cursor, or the end of the content if it hasn't been placed */
function cursorOrEnd(state: DocumentEditorState): DocPosition {
  if (state.selection) return state.selection.start;
  const line = Math.max(0, state.content.lines.length - 1);
  return { line, column: state.content.lines[line]?.line.text.length ?? 0 };
}

function staffSection(state: DocumentEditorState, sectionIndex: number): EditorSection | undefined {
  const section = state.content.sections[sectionIndex];
  return section?.kind === 'staff' ? section : undefined;
}

function staffLines(content: EditorContent, section: EditorSection): string[] {
  return content.lines.slice(section.start, section.end).map(({ line }) => line.text);
}

const collapsed = (position: DocPosition): DocSelection => ({ start: position, end: position });
