/**
 * What the visual tab editor shows and how it changes: the content, the cursor, and the fret pad that
 * writes in a staff of tablature. The parts of the app's `CreateTabViewModel` that run the visual
 * editor (`sectionTextChanged`, `staffCellTapped`, `fretPadKey`, …); keep the two in step.
 */
import {
  addChordAtCursorOf,
  backspaceChord,
  chordAt,
  contentFromMarkup,
  contentToMarkup,
  copyText,
  cursorAtChord,
  deletesLetterUnder,
  editSection,
  endOfContent,
  insertSectionHeader,
  insertStaff,
  moveChordBy,
  positionIn,
  removeChordAt,
  removeLines,
  renameChordAt,
  renameStavesStrings,
  replaceLines,
  restoreLines,
  sectionIndexOf,
  spreadChordRow,
  textOf,
  withTextLineAt,
  type ChordPlace,
  type CopiedText,
  type DocLine,
  type DocPosition,
  type EditorContent,
  type EditorSection,
} from './editorContent';
import { edited, EMPTY_HISTORY, joined, redoStep, typed, undoStep, type EditorHistory, type EditorSnapshot, type TabInstrument } from './editorHistory';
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
  /** The content as markup, which stays as it was given until the content is edited */
  markup: string;
  /** What undo and redo go back to */
  history: EditorHistory;
  selection: DocSelection | null;
  /** The chord the bar can change, move or delete, as the cursor was put at it; null while typing. Deleting the letter under it deletes it too. */
  selectedChord: ChordPlace | null;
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
  return {
    content: contentFromMarkup(markup),
    markup,
    history: EMPTY_HISTORY,
    selection: null,
    selectedChord: null,
    fretPadOpen: false,
    staffAsText: false,
    focusRequest: 0,
    lastDigit: null,
    copied: null,
  };
}

/** The editor showing `markup` instead, as when a tab is filled in, with nothing to undo */
export function startEditing(state: DocumentEditorState, markup: string): DocumentEditorState {
  return { ...documentEditorState(markup), focusRequest: state.focusRequest, copied: state.copied };
}

/** The editor showing `markup` instead, as when a file is imported, which can be undone */
export function replaceContent(state: DocumentEditorState, markup: string): DocumentEditorState {
  return { ...startEditing(state, markup), history: edited(state.history, snapshotOf(state)) };
}

/** The parts of the editor that undo and redo put back */
const snapshotOf = ({ content, selection, markup, staffAsText }: DocumentEditorState): EditorSnapshot => ({ content, selection, markup, staffAsText });

/** `next` with its markup, and how to undo the edit that made it from `before`, unless the content is still the same */
function afterEdit(before: DocumentEditorState, next: DocumentEditorState, record = (history: EditorHistory) => edited(history, snapshotOf(before))): DocumentEditorState {
  if (next.content === before.content || JSON.stringify(next.content.lines) === JSON.stringify(before.content.lines)) return next;
  return { ...next, markup: contentToMarkup(next.content), history: record(before.history) };
}

/** Changes only the content, as dragging or deleting a chord does */
export function editContent(state: DocumentEditorState, edit: (content: EditorContent) => EditorContent): DocumentEditorState {
  return afterEdit(state, { ...state, content: edit(state.content), selectedChord: null });
}

/** Puts the cursor at a chord and selects it, for the bar to change; nothing changes if there's no such chord */
export function selectChord(state: DocumentEditorState, chord: ChordPlace): DocumentEditorState {
  const cursor = cursorAtChord(state.content, chord);
  return cursor ? { ...state, selection: collapsed(cursor), selectedChord: chord, fretPadOpen: false } : state;
}

/** Leaves the cursor where it is, but with no chord selected */
export const deselectChord = (state: DocumentEditorState): DocumentEditorState => ({ ...state, selectedChord: null });

/** Whether `chord` is the selected one */
const isSelected = ({ selectedChord }: DocumentEditorState, chord: ChordPlace) => selectedChord?.line === chord.line && selectedChord.index === chord.index;

/** Moves a chord `delta` columns, pushing any chords in the way; the cursor goes with it if it's selected */
export function moveChord(state: DocumentEditorState, chord: ChordPlace, delta: number): DocumentEditorState {
  const moved = editContent(state, (content) => moveChordBy(content, chord.line, chord.index, delta));
  return isSelected(state, chord) ? { ...selectChord(moved, chord), focusRequest: state.focusRequest + 1 } : moved;
}

/** Renames a chord, which stays selected if it was */
export function renameChord(state: DocumentEditorState, chord: ChordPlace, name: string): DocumentEditorState {
  const renamed = editContent(state, (content) => renameChordAt(content, chord.line, chord.index, name));
  return isSelected(state, chord) ? selectChord(renamed, chord) : renamed;
}

/** Whether there's an edit to undo */
export const canUndo = (state: DocumentEditorState): boolean => state.history.undoSteps.length > 0;

/** Whether there's an undone edit to redo */
export const canRedo = (state: DocumentEditorState): boolean => state.history.redoSteps.length > 0;

/** The editor as it was before the last edit, or as it is if there's none. `instrument` is what the tab is for now. */
export const undo = (state: DocumentEditorState, instrument?: TabInstrument): DocumentEditorState =>
  goTo(state, undoStep(state.history, { ...snapshotOf(state), instrument }));

/** The editor with the edit undone last made again, or as it is if there's none. `instrument` is what the tab is for now. */
export const redo = (state: DocumentEditorState, instrument?: TabInstrument): DocumentEditorState =>
  goTo(state, redoStep(state.history, { ...snapshotOf(state), instrument }));

/** What the whole tab is for again after the next undo, or redo; undefined if that leaves it alone */
export const instrumentAfter = (state: DocumentEditorState, step: 'undo' | 'redo'): TabInstrument | undefined =>
  (step === 'undo' ? state.history.undoSteps : state.history.redoSteps).at(-1)?.instrument;

/** The editor as it was at a `step` of the history, if there is one */
function goTo(state: DocumentEditorState, step: [EditorSnapshot, EditorHistory] | null): DocumentEditorState {
  if (!step) return state;
  const [{ instrument: _, ...snapshot }, history] = step;
  const index = snapshot.selection && sectionIndexOf(snapshot.content, snapshot.selection.start);
  const isInStaff = index !== null && snapshot.content.sections[index].kind === 'staff';
  return {
    ...state,
    ...snapshot,
    history,
    selectedChord: null,
    fretPadOpen: state.fretPadOpen && isInStaff,
    staffAsText: snapshot.staffAsText && isInStaff && !state.fretPadOpen,
    // a textarea whose text is replaced puts its cursor at the end, so it's put back; but closing the fret pad leaves
    // a phone's keyboard closed, which would open under a finger still tapping Undo
    focusRequest: state.fretPadOpen && !isInStaff ? state.focusRequest : state.focusRequest + 1,
    lastDigit: null,
  };
}

/** The text from `start` to `end` of the section at `sectionIndex` was copied, or is about to be cut */
export function textCopied(state: DocumentEditorState, sectionIndex: number, start: number, end: number): DocumentEditorState {
  const section = state.content.sections[sectionIndex];
  if (!section) return state;
  const text = textOf(state.content, section);
  return { ...state, copied: copyText(state.content, positionIn(text, section.start, start), positionIn(text, section.start, end)) };
}

/** The text field showing the section at `sectionIndex` changed: its text, or just where the cursor is */
export function sectionTextChanged(
  state: DocumentEditorState,
  sectionIndex: number,
  text: string,
  selectionStart: number,
  selectionEnd: number,
  /** Whether the keyboard is composing a word, which it may insert or correct at once */
  isComposing = false,
): DocumentEditorState {
  const section = state.content.sections[sectionIndex];
  if (!section) return state;
  const textChanged = text !== textOf(state.content, section);
  const backspaced = textChanged ? backspaceChord(state.content, sectionIndex, text, state.selection, Math.max(selectionStart, selectionEnd)) : null;
  if (backspaced) return afterEdit(state, movedTo(state, ...backspaced));
  const clip = state.copied ? { copied: state.copied, selection: state.selection, cursor: Math.max(selectionStart, selectionEnd) } : undefined;
  const { selectedChord } = state;
  const deletesChord = textChanged && selectedChord && deletesLetterUnder(state.content, selectedChord, section, text, Math.max(selectionStart, selectionEnd));
  const source = deletesChord ? removeChordAt(state.content, selectedChord.line, selectedChord.index) : state.content;
  const content = textChanged ? editSection(source, sectionIndex, text, clip, Math.max(selectionStart, selectionEnd)) : state.content;
  // the edited section's lines start where they did, so the field's selection maps onto them directly
  const start = positionIn(text, section.start, Math.min(selectionStart, selectionEnd));
  const end = positionIn(text, section.start, Math.max(selectionStart, selectionEnd));
  // typing a line of tablature moves it into a staff of its own; the cursor goes with it, to keep typing
  const movedIntoStaff = textChanged && sectionIndexOf(content, start) !== sectionIndex;
  const selection = { start, end };
  const cursorMoved = !state.selection || !samePlace(state.selection.start, start) || !samePlace(state.selection.end, end);
  const next: DocumentEditorState = {
    ...state,
    content,
    selection,
    // while writing, the bar would take the place of the chords to insert
    selectedChord: textChanged ? null : !cursorMoved ? state.selectedChord : samePlace(start, end) ? chordAt(content, start) : null,
    focusRequest: movedIntoStaff ? state.focusRequest + 1 : state.focusRequest,
    fretPadOpen: false,
    staffAsText: movedIntoStaff ? true : section.kind === 'text' ? false : state.staffAsText,
  };
  return afterEdit(state, next, (history) => typed(history, snapshotOf(state), snapshotOf(next), isComposing));
}

/**
 * The cursor was placed in the text by a click or a key: in a row of chords, make room under them for it to get to
 * where they're drawn
 */
export function cursorPlaced(state: DocumentEditorState): DocumentEditorState {
  const { selection } = state;
  if (!selection || state.fretPadOpen || selection.start.line !== selection.end.line || selection.start.column !== selection.end.column) return state;
  const [content, cursor] = spreadChordRow(state.content, selection.start);
  return content === state.content ? state : { ...movedTo(state, content, cursor), selectedChord: chordAt(content, cursor) };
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
  return { ...state, selection: collapsed({ line: section.start + cursor.line, column: cursor.column }), selectedChord: null, staffAsText: false, fretPadOpen: true, lastDigit: null };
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
  let joinsLastEdit = false;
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
      joinsLastEdit = twoDigits;
      edit = writeFret(lines, cursor, twoDigits ? previous.digit * 10 + key.digit : key.digit);
      // where the digit went: making room for it beside another fret moves it
      lastDigit = twoDigits ? null : { cursor: edit.cursor, digit: key.digit, time: now };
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
  const next: DocumentEditorState = {
    ...state,
    content: changed ? replaceLines(state.content, section.start, edit.lines) : state.content,
    selection: collapsed({ line: section.start + edit.cursor.line, column: edit.cursor.column }),
    lastDigit,
  };
  return afterEdit(state, next, (history) => (joinsLastEdit ? joined(history) : edited(history, snapshotOf(state))));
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
    selectedChord: null,
    fretPadOpen: false,
    staffAsText: true,
    focusRequest: state.focusRequest + 1,
    lastDigit: null,
  };
}

export function deleteStaff(state: DocumentEditorState, sectionIndex: number): DocumentEditorState {
  const section = staffSection(state, sectionIndex);
  if (!section) return state;
  return afterEdit(state, { ...state, content: removeLines(state.content, section.start, section.end), selection: null, selectedChord: null, fretPadOpen: false, staffAsText: false, lastDigit: null });
}

/** A staff that was deleted: the `lines` that were at `index`, and the content without them, to tell where they go if it's edited since */
export interface DeletedStaff {
  index: number;
  lines: DocLine[];
  remaining: EditorContent;
}

/** What `deleteStaff` took out of `before` to make `after`, or null if there was no staff at `sectionIndex` */
export function deletedStaff(before: DocumentEditorState, after: DocumentEditorState, sectionIndex: number): DeletedStaff | null {
  const section = staffSection(before, sectionIndex);
  return section ? { index: section.start, lines: before.content.lines.slice(section.start, section.end), remaining: after.content } : null;
}

/** Puts a deleted staff back, keeping any edits made since */
export function restoreStaff(state: DocumentEditorState, { index, lines, remaining }: DeletedStaff): DocumentEditorState {
  const [content, at] = restoreLines(state.content, index, lines, remaining);
  const moved = (position: DocPosition) => (position.line >= at ? { ...position, line: position.line + lines.length } : position);
  return afterEdit(state, { ...state, content, selection: state.selection && { start: moved(state.selection.start), end: moved(state.selection.end) }, selectedChord: null, lastDigit: null });
}

/**
 * The staff at `sectionIndex` (every one if it's null) changed from the strings `from` to `to`. Give what the tab `was`
 * for if that changes too, so undoing this puts it back.
 */
export function changeStaffStrings(state: DocumentEditorState, sectionIndex: number | null, from: string[], to: string[], was?: TabInstrument): DocumentEditorState {
  const content = renameStavesStrings(state.content, from, to, sectionIndex);
  return afterEdit(state, { ...state, content, selection: null, selectedChord: null, fretPadOpen: false, staffAsText: false, lastDigit: null }, (history) =>
    edited(history, { ...snapshotOf(state), instrument: was }),
  );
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
  return afterEdit(state, cursor === before ? { ...state, content, selectedChord: null } : { ...movedTo(state, content, cursor), staffAsText: false });
}

/** Start a new section such as `[Chorus]` at the cursor */
export function addSectionHeader(state: DocumentEditorState, name: string): DocumentEditorState {
  const [content, cursor] = insertSectionHeader(state.content, cursorOrEnd(state).line, name);
  return afterEdit(state, movedTo(state, content, cursor));
}

/** Add an empty staff of tablature below the line with the cursor, its strings named after `tuning` */
export function insertTablature(state: DocumentEditorState, tuning: string): DocumentEditorState {
  // drums have no tuning, so their lines are the kit's
  const staff = emptyStaff(stringNames(tuning === NO_TUNING ? DRUM_LINES : tuningStrings(tuning)));
  const [content, cursor] = insertStaff(state.content, cursorOrEnd(state).line, staff);
  return afterEdit(state, { ...movedTo(state, content, { ...cursor, column: firstColumn(staff[0]) }), staffAsText: false, fretPadOpen: true });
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
  return { ...state, content, selection: collapsed(cursor), selectedChord: null, focusRequest: state.focusRequest + 1, fretPadOpen: false, lastDigit: null };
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

const samePlace = (a: DocPosition, b: DocPosition): boolean => a.line === b.line && a.column === b.column;

/** Where the word around `offset` of `text` starts and ends; both are `offset` if it isn't in or beside one */
export function wordAt(text: string, offset: number): [number, number] {
  const before = /[\p{L}\p{M}\p{N}'’]*$/u.exec(text.slice(0, offset))![0].length;
  const after = /^[\p{L}\p{M}\p{N}'’]*/u.exec(text.slice(offset))![0].length;
  return [offset - before, offset + after];
}

const collapsed = (position: DocPosition): DocSelection => ({ start: position, end: position });
