/**
 * What undo and redo go back to in the tab editor. The same as the app's `EditorHistory.kt`, with the same
 * tests: change both together.
 */
import type { DocPosition, EditorContent } from './editorContent';
import type { NewTabKind } from './newTab';

/** What the tab is written for, as its details have it */
export interface TabInstrument {
  kind: NewTabKind;
  tuning: string;
}

/** What the tab editor had at one moment, which undo and redo go back to */
export interface EditorSnapshot {
  /** The content, as the editor shows it */
  content: EditorContent;
  /** Where the cursor or selection was, or null if it wasn't placed */
  selection: { start: DocPosition; end: DocPosition } | null;
  /** The markup, kept because writing `content` again can wrap lines differently from the tab it came from */
  markup: string;
  /** Whether the staff with the cursor was shown as text to type in */
  staffAsText: boolean;
  /** What the whole tab was written for, or missing if the edit left that alone */
  instrument?: TabInstrument;
}

/** Letters typed or deleted one after another, which are undone together */
interface TypingRun {
  /** Whether they were deleted, rather than typed */
  isDeleting: boolean;
  /** The offset in the document of the last letter */
  end: number;
}

/** The edits that can be undone and redone */
export interface EditorHistory {
  /** The editor before each edit that can be undone, oldest first */
  undoSteps: readonly EditorSnapshot[];
  /** The editor after each undone edit, the next to redo last */
  redoSteps: readonly EditorSnapshot[];
  /** The typing the next letter can join, or null if it starts a step of its own */
  run: TypingRun | null;
}

/** How many edits can be undone, which limits the memory used */
export const MAX_STEPS = 100;

/** Nothing to undo or redo */
export const EMPTY_HISTORY: EditorHistory = { undoSteps: [], redoSteps: [], run: null };

/** The history after an edit to the editor as it was `before`, which is a step of its own */
export function edited(history: EditorHistory, before: EditorSnapshot): EditorHistory {
  return { undoSteps: [...history.undoSteps, before].slice(-MAX_STEPS), redoSteps: [], run: null };
}

/** The history after an edit that's undone together with the last one */
export function joined(history: EditorHistory): EditorHistory {
  return { undoSteps: history.undoSteps, redoSteps: [], run: null };
}

/**
 * The history after the text went from `before` to `after`: a step for each word typed, run of letters deleted, or
 * paste. With `isComposing`, the keyboard is or was still composing a word, which it may insert or correct at once.
 */
export function typed(history: EditorHistory, before: EditorSnapshot, after: EditorSnapshot, isComposing: boolean): EditorHistory {
  const { run } = history;
  const change = textChange(before, after);
  const isDeleting = change.inserted === '';
  const wasSelected = !!before.selection && !samePosition(before.selection.start, before.selection.end);
  const isTyping = isDeleting ? !wasSelected : change.inserted.length === 1 || isComposing;
  let joinsRun = false;
  if (run && isTyping && !wasSelected && run.isDeleting === isDeleting) {
    if (isDeleting) joinsRun = change.start === run.end || change.end === run.end;
    else if (change.start === change.end) joinsRun = change.start === run.end && !change.startsWord;
    else joinsRun = isComposing && change.end <= run.end && !change.startsWord;
  }
  // a correction earlier in the word leaves the cursor after the word
  const lettersAfter = joinsRun && run ? Math.max(0, run.end - change.end) : 0;
  const nextRun = isTyping ? { isDeleting, end: change.start + change.inserted.length + lettersAfter } : null;
  return { ...(joinsRun ? joined(history) : edited(history, before)), run: nextRun };
}

/** The editor before the last edit and the history then, given the editor as it is now, or null if there's nothing to undo */
export function undoStep(history: EditorHistory, current: EditorSnapshot): [EditorSnapshot, EditorHistory] | null {
  const step = history.undoSteps.at(-1);
  return step ? [step, { undoSteps: history.undoSteps.slice(0, -1), redoSteps: [...history.redoSteps, asChangedWith(current, step)], run: null }] : null;
}

/** The editor after the edit undone last and the history then, given the editor as it is now, or null if there's nothing to redo */
export function redoStep(history: EditorHistory, current: EditorSnapshot): [EditorSnapshot, EditorHistory] | null {
  const step = history.redoSteps.at(-1);
  return step ? [step, { undoSteps: [...history.undoSteps, asChangedWith(current, step)], redoSteps: history.redoSteps.slice(0, -1), run: null }] : null;
}

/** `current`, leaving the instrument alone unless the step to `other` changes it */
const asChangedWith = (current: EditorSnapshot, other: EditorSnapshot): EditorSnapshot => (other.instrument ? current : { ...current, instrument: undefined });

/** The text from `start` to `end` of the document, and what was `inserted` in its place; `startsWord` if a word begins in it */
interface TextChange {
  start: number;
  end: number;
  inserted: string;
  startsWord: boolean;
}

/** The one change that turns the text of `before` into that of `after` */
function textChange(before: EditorSnapshot, after: EditorSnapshot): TextChange {
  const old = documentText(before.content);
  const now = documentText(after.content);
  const shorter = Math.min(old.length, now.length);
  // the cursor tells which of several equal letters was typed or deleted
  const limit = Math.min(shorter, cursorOffset(before) ?? Infinity, cursorOffset(after) ?? Infinity);
  let start = 0;
  while (start < limit && old[start] === now[start]) start++;
  let unchangedAfter = 0;
  while (unchangedAfter < shorter - start && old[old.length - 1 - unchangedAfter] === now[now.length - 1 - unchangedAfter]) unchangedAfter++;
  const end = old.length - unchangedAfter;
  const inserted = now.slice(start, now.length - unchangedAfter);
  // correcting a word's first letter doesn't start another word
  const letterBefore = end === start ? now.slice(Math.max(0, start - 1), start) : '';
  return { start, end, inserted, startsWord: inserted.includes('\n') || /\s\S/.test(letterBefore + inserted) };
}

/** The text of the whole document, its lines joined with line breaks */
const documentText = (content: EditorContent) => content.lines.map(({ line }) => line.text).join('\n');

/** The offset of the cursor (or the start of the selection) in the document's text, or null if it isn't placed */
function cursorOffset({ content, selection }: EditorSnapshot): number | null {
  if (!selection) return null;
  return content.lines.slice(0, selection.start.line).reduce((sum, { line }) => sum + line.text.length + 1, 0) + selection.start.column;
}

/** Whether two places in the document are the same */
const samePosition = (a: DocPosition, b: DocPosition) => a.line === b.line && a.column === b.column;
