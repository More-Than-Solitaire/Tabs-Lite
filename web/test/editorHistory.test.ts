import { describe, expect, it } from 'vitest';
import { editorContent, positionIn } from '../src/model/editorContent';
import { edited, EMPTY_HISTORY, MAX_STEPS, redoStep, typed, undoStep, type EditorSnapshot } from '../src/model/editorHistory';

// The same tests as the app's EditorHistoryTest.

/** The editor with `text`, without chords, and what's from `start` to `end` selected */
const snapshot = (text: string, start: number, end = start): EditorSnapshot => ({
  content: editorContent(text.split('\n').map((line) => ({ line: { kind: 'chord', text: line, chords: [] }, origin: { block: 0, inTab: true } }))),
  selection: { start: positionIn(text, 0, start), end: positionIn(text, 0, end) },
  markup: text,
  staffAsText: false,
});

/** An editor of text without chords, and the history of what was typed in it */
class Editor {
  now: EditorSnapshot;
  history = EMPTY_HISTORY;
  private cursor: number;

  constructor(text = '') {
    this.now = snapshot(text, text.length);
    this.cursor = text.length;
  }

  select(start: number, end = start) {
    this.now = snapshot(this.now.markup, start, end);
    this.cursor = end;
  }

  /** Replaces the `replaced` letters before the cursor with `inserted` */
  insert(inserted: string, replaced = 0, isComposing = false) {
    const start = this.cursor - replaced;
    const text = this.now.markup.slice(0, start) + inserted + this.now.markup.slice(this.cursor);
    this.cursor = start + inserted.length;
    const after = snapshot(text, this.cursor);
    this.history = typed(this.history, this.now, after, isComposing);
    this.now = after;
  }

  type(letters: string) {
    for (const letter of letters) this.insert(letter);
  }

  backspace(times: number) {
    for (let i = 0; i < times; i++) this.insert('', 1);
  }

  private goTo(step: ReturnType<typeof undoStep>): string {
    [this.now, this.history] = step!;
    const { start } = this.now.selection!;
    this.cursor = this.now.markup.split('\n').slice(0, start.line).join('\n').length + (start.line > 0 ? 1 : 0) + start.column;
    return this.now.markup;
  }

  undo = () => this.goTo(undoStep(this.history, this.now));
  redo = () => this.goTo(redoStep(this.history, this.now));
}

describe('editor history', () => {
  it('undoes typing a word at a time', () => {
    const editor = new Editor();
    editor.type('Today is\ngonna');
    expect([editor.undo(), editor.undo(), editor.undo(), editor.undo()]).toEqual(['Today is\n', 'Today is', 'Today ', '']);
    expect(undoStep(editor.history, editor.now)).toBeNull();
    expect([editor.redo(), editor.redo()]).toEqual(['Today ', 'Today is']);
  });

  it('keeps repeated letters in their word', () => {
    const editor = new Editor('aaa');
    editor.select(1);
    editor.type('aaa');
    expect(editor.undo()).toBe('aaa');
    editor.backspace(1);
    expect(editor.undo()).toBe('aaa');
  });

  it('undoes a run of backspaces at once', () => {
    const editor = new Editor('Today is gonna');
    editor.backspace(8);
    editor.type('was');
    expect([editor.undo(), editor.undo()]).toEqual(['Today ', 'Today is gonna']);
    expect(editor.history.undoSteps).toHaveLength(0);
  });

  it('starts another step when the cursor moved', () => {
    const editor = new Editor('one two');
    editor.type('s');
    editor.select(3);
    editor.type('s');
    expect([editor.undo(), editor.undo()]).toEqual(['one twos', 'one two']);
  });

  it('makes a paste a step of its own', () => {
    const editor = new Editor();
    editor.type('a');
    editor.insert('bcd');
    editor.type('e');
    expect([editor.undo(), editor.undo()]).toEqual(['abcd', 'a']);
  });

  it('undoes typing over a selection with the word', () => {
    const editor = new Editor('one two');
    editor.select(4, 7);
    const { selection } = editor.now;
    editor.insert('t', 3);
    editor.type('en');
    expect(editor.now.markup).toBe('one ten');
    expect(editor.undo()).toBe('one two');
    expect(editor.now.selection).toEqual(selection);
  });

  it('makes each word the keyboard writes or corrects one step', () => {
    const editor = new Editor();
    editor.insert('t', 0, true);
    editor.insert('te', 1, true);
    editor.insert('teh', 2, true);
    // corrected as the space is typed
    editor.insert('the', 3, true);
    editor.insert(' ');
    // swiped
    editor.insert('day', 0, true);
    editor.insert(' that', 0, true);
    expect([editor.undo(), editor.undo(), editor.undo()]).toEqual(['the day', 'the ', '']);
  });

  it("keeps a correction of a word's first letter in its step", () => {
    const editor = new Editor('so ');
    editor.insert('i', 0, true);
    editor.insert('I', 1, true);
    expect(editor.undo()).toBe('so ');
  });

  it('forgets what was undone once something is edited', () => {
    const editor = new Editor();
    editor.type('a b');
    editor.undo();
    expect(editor.history.redoSteps).toHaveLength(1);
    editor.type('c');
    expect(editor.history.redoSteps).toHaveLength(0);
    // typing after an undo doesn't join what was typed before it
    expect(editor.undo()).toBe('a ');
  });

  it('keeps only the last edits', () => {
    let history = EMPTY_HISTORY;
    for (let i = 0; i < MAX_STEPS + 5; i++) history = edited(history, snapshot(String(i), 0));
    expect(history.undoSteps).toHaveLength(MAX_STEPS);
    expect(history.undoSteps[0].markup).toBe('5');
  });
});
