import { describe, expect, it } from 'vitest';
import {
  addChordAtCursor,
  addedStaff,
  canRedo,
  canUndo,
  addSectionHeader,
  cursorPlaced,
  deletedStaff,
  deselectChord,
  deleteStaff,
  documentEditorState,
  type DocumentEditorState,
  editContent,
  changeStaffStrings,
  editStaffAsText,
  instrumentAfter,
  fretPadKey,
  insertTablature,
  moveChord,
  placeCursorAtEnd,
  redo,
  renameChord,
  replaceContent,
  restoreStaff,
  sectionTextChanged,
  selectChord,
  staffCellTapped,
  staffCursorIn,
  startEditing,
  textCopied,
  TWO_DIGIT_WINDOW_MS,
  undo,
  wordAt,
} from '../src/model/documentEditor';
import { contentToMarkup, moveChordBy, parseCopied, storableCopied, textOf } from '../src/model/editorContent';
import { STANDARD_TUNING } from '../src/model/newTab';
import { draftKey, parseDraft, sameDraft, type TabDraft } from '../src/model/tabDraft';

// The visual editor's parts of the app's CreateTabViewModel, as CreateTabTest checks them.

const staffText = (state: ReturnType<typeof documentEditorState>, index: number) => textOf(state.content, state.content.sections[index]);

describe('document editor', () => {
  it('takes in typing, keeping the cursor where the text field has it', () => {
    const state = sectionTextChanged(documentEditorState(''), 0, 'Hello\nworld', 8, 8);
    expect(contentToMarkup(state.content)).toBe('[tab]Hello[/tab]\n[tab]world[/tab]');
    expect(state.selection).toEqual({ start: { line: 1, column: 2 }, end: { line: 1, column: 2 } });
  });

  it('puts a chord at the cursor, or at the end before the cursor has been placed', () => {
    const typed = sectionTextChanged(documentEditorState(''), 0, 'Hello world', 6, 6);
    expect(contentToMarkup(addChordAtCursor(typed, 'G').content)).toBe('[tab]Hello {ch:G}world[/tab]');
    expect(contentToMarkup(addChordAtCursor(documentEditorState('[tab]Hi[/tab]'), 'C').content)).toBe('[tab]Hi{ch:C}[/tab]');
  });

  it('selects the chord the cursor is put at, but not while writing', () => {
    const text = 'Today is gonna be';
    let state = addChordAtCursor(sectionTextChanged(documentEditorState(''), 0, text, 6, 6), 'G');
    expect(state.selectedChord).toBeNull();
    state = sectionTextChanged(sectionTextChanged(state, 0, text, 0, 0), 0, text, 6, 6);
    expect(state.selectedChord).toEqual({ line: 0, index: 0 });
    // the text field reports the same cursor more than once
    expect(sectionTextChanged(state, 0, text, 6, 6).selectedChord).toEqual({ line: 0, index: 0 });
    expect(sectionTextChanged(state, 0, text, 6, 8).selectedChord).toBeNull();
    expect(sectionTextChanged(state, 0, 'Today it is gonna be', 9, 9).selectedChord).toBeNull();
    expect(deselectChord(state)).toEqual({ ...state, selectedChord: null });
  });

  it('keeps the selected chord selected, with the cursor at it, as it is moved and renamed', () => {
    const chord = { line: 0, index: 0 };
    let state = selectChord(documentEditorState('[tab]Today {ch:G}is gonna be[/tab]'), chord);
    for (let i = 0; i < 3; i++) state = moveChord(state, chord, 1);
    state = renameChord(state, chord, 'Em7');
    expect(contentToMarkup(state.content)).toBe('[tab]Today is {ch:Em7}gonna be[/tab]');
    expect(state.selection?.start).toEqual({ line: 0, column: 9 });
    expect(state.selectedChord).toEqual(chord);
    expect(undo(state).selectedChord).toBeNull();
    // one that isn't selected leaves the cursor alone
    expect(moveChord(deselectChord(state), chord, 1).selection?.start).toEqual({ line: 0, column: 9 });
  });

  it('deletes the selected chord with the letter under it, but not another', () => {
    const start = documentEditorState('[tab]Today {ch:G}is gonna[/tab]');
    const at = (cursor: number) => sectionTextChanged(start, 0, 'Today is gonna', cursor, cursor);
    // Backspace after the letter, and Delete before it
    expect(at(7).selectedChord).toEqual({ line: 0, index: 0 });
    const deleted = sectionTextChanged(at(7), 0, 'Today s gonna', 6, 6);
    expect(contentToMarkup(deleted.content)).toBe('[tab]Today s gonna[/tab]');
    expect(contentToMarkup(undo(deleted).content)).toContain('{ch:G}is');
    expect(contentToMarkup(sectionTextChanged(at(6), 0, 'Today s gonna', 6, 6).content)).toBe('[tab]Today s gonna[/tab]');
    // the letter before the chord, or no chord selected
    expect(contentToMarkup(sectionTextChanged(at(6), 0, 'Todayis gonna', 5, 5).content)).toBe('[tab]Today{ch:G}is gonna[/tab]');
    expect(contentToMarkup(sectionTextChanged(deselectChord(at(7)), 0, 'Today s gonna', 6, 6).content)).toBe('[tab]Today {ch:G}s gonna[/tab]');
  });

  it('finds the word that is double tapped', () => {
    expect(wordAt("Où that's it", 7)).toEqual([3, 9]);
    expect(wordAt('Où est', 1)).toEqual([0, 2]);
    expect(wordAt('a  b', 2)).toEqual([2, 2]);
  });

  it('puts chords on a line below the staff the cursor is in', () => {
    const staff = insertTablature(sectionTextChanged(documentEditorState(''), 0, 'Hello', 5, 5), 'E A D G B E');
    const added = addChordAtCursor({ ...staff, fretPadOpen: false }, 'G');
    expect(added.content.lines.map(({ line }) => line.text).slice(-2)).toEqual([staff.content.lines.at(-1)!.line.text, '']);
    expect(added.content.lines.at(-1)!.line).toMatchObject({ kind: 'chord', chords: [{ offset: 0, name: 'G' }] });
    expect(added.selection?.start).toEqual({ line: 7, column: 0 });
    expect(addChordAtCursor(staff, ' ')).toBe(staff);
    expect(undo(added).content).toEqual(staff.content);
  });

  it('goes past a row of chords, which backspace deletes one by one', () => {
    let state = sectionTextChanged(documentEditorState(''), 0, 'come\n\n[Verse 2]', 5, 5);
    state = addChordAtCursor(addChordAtCursor(state, 'Ab'), 'Fm');
    expect(state.selection?.start).toEqual({ line: 1, column: 8 });
    const before = state.focusRequest;
    state = sectionTextChanged(state, 0, `come\n${' '.repeat(7)}\n[Verse 2]`, 12, 12);
    expect(contentToMarkup(state.content)).toBe('[tab]come[/tab]\n[tab]{ch:Ab}    \n[Verse 2][/tab]');
    expect(state.selection?.start).toEqual({ line: 1, column: 4 });
    // the text field deleted a space, so its cursor has to be put back
    expect(state.focusRequest).toBe(before + 1);
  });

  it('makes room in a crowded row of chords for the cursor placed in it', () => {
    const state = sectionTextChanged(documentEditorState('[tab]{ch:Ab} {ch:Fm}[/tab]'), 0, ' ', 1, 1);
    expect(cursorPlaced(state).selection?.start).toEqual({ line: 0, column: 8 });
    expect(cursorPlaced(cursorPlaced(state))).toEqual(cursorPlaced(state));
    const selected = sectionTextChanged(state, 0, ' ', 0, 1);
    expect(cursorPlaced(selected)).toBe(selected);
  });

  it('puts the cursor at the end when the space below is clicked, after a staff too', () => {
    expect(placeCursorAtEnd(documentEditorState('[tab]Hi\nyou[/tab]')).selection?.start).toEqual({ line: 1, column: 3 });
    const state = placeCursorAtEnd(insertTablature(documentEditorState('[tab]Words[/tab]'), STANDARD_TUNING));
    expect(state.selection?.start).toEqual({ line: 7, column: 0 });
    expect(state.fretPadOpen).toBe(false);
  });

  it('starts a section at the cursor, moving the cursor into it', () => {
    const typed = sectionTextChanged(documentEditorState(''), 0, 'Intro words', 0, 0);
    const state = addSectionHeader(typed, 'Chorus');
    expect(contentToMarkup(state.content)).toBe('[tab]Intro words[/tab]\n[tab][Chorus][/tab]');
    expect(state.selection?.start).toEqual({ line: 2, column: 0 });
    expect(state.focusRequest).toBe(typed.focusRequest + 1);
  });

  it('adds an empty staff named after the tuning, with the fret pad on its first cell', () => {
    const state = insertTablature(documentEditorState('[tab]Words[/tab]'), STANDARD_TUNING);
    expect(staffText(state, 1).split('\n').map((line) => line.slice(0, 3))).toEqual(['e|-', 'B|-', 'G|-', 'D|-', 'A|-', 'E|-']);
    expect(state.fretPadOpen).toBe(true);
    expect(staffCursorIn(state, 1)).toEqual({ line: 0, column: 2 });
    expect(addedStaff(documentEditorState('[tab]Words[/tab]'), state)).toBe(true);
  });

  it('adds a staff of the drum kit’s lines for a drum tab, which has no tuning', () => {
    const state = insertTablature(documentEditorState('[tab]Words[/tab]'), '');
    expect(staffText(state, 1).split('\n').map((line) => line.slice(0, 4))).toEqual(['C |-', 'HH|-', 'S |-', 'B |-']);
  });

  it('writes frets with the fret pad, two digits pressed quickly making one fret', () => {
    let state = insertTablature(documentEditorState(''), STANDARD_TUNING);
    const staff = state.content.sections.findIndex((s) => s.kind === 'staff');
    state = fretPadKey(state, { kind: 'digit', digit: 3 }, 0);
    state = fretPadKey(state, { kind: 'right' }, 10);
    state = fretPadKey(state, { kind: 'digit', digit: 1 }, 20);
    state = fretPadKey(state, { kind: 'digit', digit: 2 }, 30);
    expect(staffText(state, staff).split('\n')[0].startsWith('e|3-12-')).toBe(true);
    // too slow: the second digit replaces the first
    state = fretPadKey(state, { kind: 'down' }, 40);
    state = fretPadKey(state, { kind: 'digit', digit: 1 }, 50);
    state = fretPadKey(state, { kind: 'digit', digit: 5 }, 50 + TWO_DIGIT_WINDOW_MS);
    expect(staffText(state, staff).split('\n')[1].startsWith('B|--5-')).toBe(true);
  });

  it('opens the fret pad on a clicked cell, and shows a staff as text to type in', () => {
    const tabbed = insertTablature(documentEditorState('[tab]Words[/tab]'), STANDARD_TUNING);
    const closed = { ...tabbed, fretPadOpen: false };
    const tapped = staffCellTapped(closed, 1, 2, 5);
    expect(tapped.fretPadOpen).toBe(true);
    expect(staffCursorIn(tapped, 1)).toEqual({ line: 2, column: 5 });
    const asText = editStaffAsText(tapped, 1);
    expect(asText.staffAsText).toBe(true);
    expect(asText.fretPadOpen).toBe(false);
  });

  it('deletes a staff', () => {
    const tabbed = insertTablature(documentEditorState('[tab]Words[/tab]'), STANDARD_TUNING);
    expect(contentToMarkup(deleteStaff(tabbed, 1).content)).toBe('[tab]Words[/tab]');
  });

  it('puts a deleted staff back where it was, keeping what was written since', () => {
    const before = documentEditorState('one\ne|--0--|\ntwo');
    const after = deleteStaff(before, 1);
    const deleted = deletedStaff(before, after, 1)!;
    const restored = (markup: string) => contentToMarkup(restoreStaff({ ...after, content: documentEditorState(markup).content }, deleted).content);
    expect(restored('one\ntwo')).toBe('one\ne|--0--|\ntwo');
    expect(restored('one\ntwo\nthree')).toBe('one\ne|--0--|\ntwo\nthree');
    expect(restored('zero\none\ntwo')).toBe('zero\none\ne|--0--|\ntwo');
    // the restored staff can be undone too
    expect(undo(restoreStaff(after, deleted)).markup).toBe(after.markup);
    expect(deletedStaff(before, after, 0)).toBeNull();
  });

  it('moves the cursor into the staff a typed line of tablature becomes', () => {
    const state = sectionTextChanged(documentEditorState(''), 0, 'Words\ne|--3--|', 14, 14);
    expect(state.content.sections.map((s) => s.kind)).toEqual(['text', 'staff', 'text']);
    expect(state.staffAsText).toBe(true);
    expect(state.focusRequest).toBe(1);
  });
});

describe('the clipboard', () => {
  it('replaces the selected text with what was copied, chords included', () => {
    let state = documentEditorState('[tab]{ch:C}one[/tab]\n[tab]{ch:G}two[/tab]');
    state = sectionTextChanged(textCopied(state, 0, 0, 3), 0, 'one\ntwo', 4, 7);
    state = sectionTextChanged(state, 0, 'one\none', 7, 7);
    expect(contentToMarkup(state.content)).toBe('[tab]{ch:C}one[/tab]\n[tab]{ch:C}one[/tab]');
  });
});

describe('copying between editors', () => {
  it('pastes the chords copied in another editor, where they were', () => {
    const song = '[Verse]\nIntro: {ch:C}\n[tab]{ch:G}one {ch:D}two[/tab]';
    const text = '[Verse]\nIntro: \none two';
    const from = textCopied(documentEditorState(song), 0, 0, text.length);
    const copied = parseCopied(JSON.parse(JSON.stringify(storableCopied(from.copied!))));
    const to = sectionTextChanged({ ...documentEditorState(''), copied }, 0, text, text.length, text.length);
    expect(contentToMarkup(to.content)).toBe(song);
  });

  it('ignores what isn’t copied text', () => {
    for (const value of [null, [], 'text', [{ text: 1 }], [{ text: 'a', chords: 'b' }]]) expect(parseCopied(value)).toBeNull();
  });
});

describe('tab drafts', () => {
  const draft: TabDraft = {
    fields: { content: '[tab]hi[/tab]', versionDescription: '', difficulty: 'novice', tuning: STANDARD_TUNING, capo: 0 },
    kind: 'ukuleleTabs',
    summary: '',
    picked: { kind: 'existing', songId: 's1', songName: 'Song', artistName: 'Artist' },
    keepPrivate: false,
  };

  it('are kept under what the page is open for', () => {
    expect(draftKey({})).toBe('new');
    expect(draftKey({ songId: 's1' })).toBe('new:s1');
    expect(draftKey({ songId: 's1', fromTabId: 't1' })).toBe('version:t1');
    expect(draftKey({ songId: 's1', fixTabId: 't1' })).toBe('fix:t1');
    expect(draftKey({ songId: 's1', editTabId: 't1' })).toBe('own:t1');
  });

  it('read back what was stored, and nothing that isn’t a draft', () => {
    expect(parseDraft(JSON.parse(JSON.stringify(draft)))).toEqual(draft);
    expect(parseDraft(null)).toBeNull();
    expect(parseDraft({ fields: { content: 1 } })).toBeNull();
    expect(parseDraft({ ...draft, fields: { ...draft.fields, difficulty: 'impossible' } })).toBeNull();
    // drafts saved before tabs had a kind are Chords
    expect(parseDraft({ fields: draft.fields })).toEqual({ ...draft, kind: 'chords', picked: { kind: 'none' }, keepPrivate: true });
    // drafts from when there was a markup editor open in the only one there is
    expect(parseDraft({ ...draft, editorMode: 'markup' })).toEqual(draft);
    expect(parseDraft({ ...draft, kind: 'ukulele' })?.kind).toBe('chords');
  });

  it('are the same whatever privacy they were left with', () => {
    expect(sameDraft(draft, { ...draft, keepPrivate: true })).toBe(true);
    expect(sameDraft(draft, { ...draft, summary: 'x' })).toBe(false);
    expect(sameDraft(draft, { ...draft, kind: 'guitarTabs' })).toBe(false);
    expect(sameDraft(draft, { ...draft, fields: { ...draft.fields, capo: 1 } })).toBe(false);
    expect(sameDraft(draft, { ...draft, picked: { kind: 'none' } })).toBe(false);
  });
});

describe('undo and redo', () => {
  const type = (state: DocumentEditorState, text: string) => sectionTextChanged(state, 0, text, text.length, text.length);

  it('undoes and redoes every kind of edit', () => {
    const edits: ((state: DocumentEditorState) => DocumentEditorState)[] = [
      (s) => sectionTextChanged(s, 0, 'Today is', 0, 0),
      (s) => addChordAtCursor(s, 'Em7'),
      (s) => editContent(s, (content) => moveChordBy(content, 0, 0, 3)),
      (s) => addSectionHeader(s, 'Chorus'),
      (s) => insertTablature(s, STANDARD_TUNING),
      (s) => fretPadKey(s, { kind: 'digit', digit: 3 }, 0),
      (s) => deleteStaff(s, s.content.sections.findIndex((section) => section.kind === 'staff')),
      (s) => replaceContent(s, '[tab]An imported file[/tab]'),
    ];
    const states = [documentEditorState('')];
    for (const edit of edits) states.push(edit(states.at(-1)!));
    const markups = states.map((s) => s.markup);
    markups.slice(1).forEach((markup, i) => expect(markup).not.toBe(markups[i]));

    let state = states.at(-1)!;
    for (const markup of markups.slice(0, -1).reverse()) {
      expect(canUndo(state)).toBe(true);
      state = undo(state);
      expect(state.markup).toBe(markup);
    }
    expect(canUndo(state)).toBe(false);
    expect(undo(state)).toBe(state);
    for (const markup of markups.slice(1)) {
      state = redo(state);
      expect(state.markup).toBe(markup);
    }
    expect(canRedo(state)).toBe(false);
  });

  it('gives back the markup the tab had, which the editor would write differently', () => {
    const markup = '[tab]{ch:Em7}Today is\ngonna be the day[/tab]';
    const edited = type(documentEditorState(markup), 'Today');
    expect(edited.markup).not.toBe(markup);
    expect(undo(edited).markup).toBe(markup);
  });

  it('puts the cursor back, and closes the fret pad when it leaves the staff', () => {
    const before = sectionTextChanged(documentEditorState(''), 0, 'Today', 2, 2);
    const withStaff = insertTablature(before, STANDARD_TUNING);
    const state = undo(withStaff);
    expect(state.selection).toEqual(before.selection);
    expect(state.fretPadOpen).toBe(false);
    // without focusing the text, which would open a phone's keyboard under the finger that tapped Undo
    expect(state.focusRequest).toBe(withStaff.focusRequest);
  });

  it('undoes a chord deleted with backspace, and spacing out a row of chords is not a step', () => {
    const markup = '[tab]{ch:Ab} {ch:Fm}[/tab]';
    const placed = cursorPlaced(sectionTextChanged(documentEditorState(markup), 0, ' ', 1, 1));
    expect(textOf(placed.content, placed.content.sections[0])).toHaveLength(8);
    expect(canUndo(placed)).toBe(false);
    expect(placed.markup).toBe(markup);

    const deleted = sectionTextChanged(placed, 0, ' '.repeat(7), 7, 7);
    expect(deleted.markup).not.toContain('Fm');
    const undone = undo(deleted);
    expect(undone.markup).toBe(markup);
    expect(contentToMarkup(undone.content)).toContain('{ch:Fm}');
    expect(canUndo(undone)).toBe(false);
  });

  it('undoes a two-digit fret at once, with the fret pad still open', () => {
    const empty = insertTablature(documentEditorState(''), STANDARD_TUNING);
    const one = fretPadKey(empty, { kind: 'digit', digit: 1 }, 0);
    const state = undo(fretPadKey(one, { kind: 'digit', digit: 2 }, 100));
    expect(state.markup).toBe(empty.markup);
    expect(state.fretPadOpen).toBe(true);
  });

  it('has nothing to undo once a tab is filled in, or when an edit changed nothing', () => {
    const typed = type(documentEditorState(''), 'Today');
    expect(canUndo(startEditing(typed, 'A tab'))).toBe(false);
    expect(canUndo(editContent(documentEditorState('A tab'), (content) => ({ ...content })))).toBe(false);
  });
});

describe('changing a staff’s strings', () => {
  const STANDARD = 'E A D G B E'.split(' ');
  const DROP_D = 'D A D G B E'.split(' ');
  const staff = 'e|-----|\nB|-----|\nG|--0--|\nD|-----|\nA|-----|\nE|--3--|';
  const tab = `[tab]${staff}[/tab]\nwords\n[tab]${staff}[/tab]`;

  it('changes every staff, and undoes it with what the tab was for', () => {
    const before = documentEditorState(tab);
    const was = { kind: 'guitarTabs', tuning: 'E A D G B E' } as const;
    const now = { kind: 'guitarTabs', tuning: 'D A D G B E' } as const;
    const changed = changeStaffStrings(before, null, STANDARD, DROP_D, was);
    expect(changed.markup.match(/D\|--3--\|/g)).toHaveLength(2);

    expect(instrumentAfter(changed, 'undo')).toEqual(was);
    const undone = undo(changed, now);
    expect(undone.markup).toBe(tab);
    expect(instrumentAfter(undone, 'redo')).toEqual(now);
    expect(redo(undone, was).markup).toBe(changed.markup);
  });

  it('can change one staff, leaving what the tab is for alone', () => {
    const before = documentEditorState(tab);
    const last = before.content.sections.map((section) => section.kind).lastIndexOf('staff');
    const changed = changeStaffStrings(before, last, STANDARD, DROP_D);
    expect(changed.markup).toContain('E|--3--|');
    expect(changed.markup).toContain('D|--3--|');
    expect(instrumentAfter(changed, 'undo')).toBeUndefined();
    expect(instrumentAfter(undo(changed, { kind: 'chords', tuning: 'D G D G B D' }), 'redo')).toBeUndefined();
  });
});
