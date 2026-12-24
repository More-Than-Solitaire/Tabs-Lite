import { describe, expect, it } from 'vitest';
import {
  addChordAt,
  addChordAtCursorOf,
  backspaceChord,
  contentChords,
  contentFromMarkup,
  contentToMarkup,
  copyText,
  editSection,
  insertSectionHeader,
  insertStaff,
  moveChordBy,
  moveChordTo,
  offsetIn,
  positionIn,
  removeChordAt,
  renameChordAt,
  spreadChordRow,
  textOf,
  type DocPosition,
  type EditorContent,
} from '../src/model/editorContent';
import { parseTabContent } from '../src/model/tabContent';
import { chordLine, type PlacedChord } from '../src/model/tabDocument';
import { parseMarkup, serializeMarkup } from '../src/model/tabMarkup';
import { emptyStaff, stringNames } from '../src/model/tabStaff';

// Ported from the app's EditorContentTest.

const sample = [
  'Intro: {ch:Bb}-{ch:F}-{ch:Gm}-{ch:F}',
  '',
  '[Chorus]',
  '[tab]      {ch:Bb}Even if the {ch:F}sun refused to shine',
  'Even if we {ch:Gm}lived in different {ch:F}times[/tab]',
  '[tab]{ch:C}{ch:G}Two chords at once and one at the end{ch:Am}[/tab]',
  '[tab]e|-----0-----|',
  'B|---1---1---|[/tab]',
  'Outro: {ch:C}',
].join('\n');

/** Content in one `[tab]` block, from lines written with chords as markup */
const content = (...lines: string[]) => contentFromMarkup('[tab]' + lines.join('\n') + '[/tab]');

/** The chords of a line, which must be a line of text */
function chordsOf(c: EditorContent, index: number): PlacedChord[] {
  const line = c.lines[index].line;
  if (line.kind !== 'chord') throw new Error(`line ${index} is not a chord line`);
  return line.chords;
}

const chord = (offset: number, name: string): PlacedChord => ({ offset, name });

const kinds = (c: EditorContent) => c.sections.map((s) => s.kind);

const texts = (c: EditorContent) => c.lines.map(({ line }) => line.text);

describe('editorContent', () => {
  describe('converting', () => {
    it('gives the same markup converting to the editor and back', () => {
      for (const markup of [sample, '', 'no chords at all', '[tab]unclosed {ch:C chord[/tab]', '[tab]a[/tab]\n\n[tab]b[/tab]']) {
        expect(contentToMarkup(contentFromMarkup(markup)), markup).toBe(serializeMarkup(parseMarkup(markup)));
      }
    });

    it('makes tablature its own section', () => {
      expect(kinds(contentFromMarkup(sample))).toEqual(['text', 'staff', 'text']);
    });

    it('puts empty lines between staves in the staff', () => {
      const c = content('e|--0--|', 'B|--1--|', '', 'e|--3--|', 'B|--3--|');
      expect(kinds(c)).toEqual(['staff', 'text']);
      expect(c.sections[0]).toEqual({ kind: 'staff', start: 0, end: 5 });
    });

    it('leaves an empty section to type in after a staff at the end', () => {
      const c = content('lyrics', 'e|--0--|', 'B|--1--|');
      expect(c.sections[c.sections.length - 1]).toEqual({ kind: 'text', start: 3, end: 3 });

      const typed = editSection(c, 2, 'and more');
      expect(typed.lines[typed.lines.length - 1].line.text).toBe('and more');
      expect(kinds(typed)).toEqual(['text', 'staff', 'text']);
    });

    it('converts positions and offsets', () => {
      const c = content('one', 'two', 'three');
      expect(c.sections).toHaveLength(1);
      const section = c.sections[0];
      const text = textOf(c, section);
      expect(positionIn(text, section.start, 6)).toEqual({ line: 1, column: 2 });
      expect(offsetIn(c, section, { line: 1, column: 2 })).toBe(6);
      expect(offsetIn(c, section, positionIn(text, section.start, 100))).toBe(text.length);
    });
  });

  describe('editing text', () => {
    it('moves a chord when typing before it', () => {
      const edited = editSection(content('hello {ch:G}world'), 0, 'hello big world');
      expect(chordsOf(edited, 0)).toEqual([chord(10, 'G')]);
    });

    it('keeps a chord when typing after it', () => {
      const edited = editSection(content('{ch:C}hello world'), 0, 'hello world!');
      expect(chordsOf(edited, 0)).toEqual([chord(0, 'C')]);
    });

    it('puts text typed at the end under a trailing chord', () => {
      const edited = editSection(content('Even if the {ch:F}'), 0, 'Even if the s');
      expect(chordsOf(edited, 0)).toEqual([chord(12, 'F')]);
    });

    it('moves chords to the edit start when deleting the letter under them', () => {
      const edited = editSection(content('abc{ch:G}de{ch:D}f'), 0, 'abf');
      expect(chordsOf(edited, 0)).toEqual([chord(2, 'G'), chord(2, 'D')]);
    });

    it('takes the chords after it on return in the middle of a line', () => {
      const edited = editSection(content('{ch:C}Today is {ch:G}gonna be'), 0, 'Today is \ngonna be');
      expect(chordsOf(edited, 0)).toEqual([chord(0, 'C')]);
      expect(chordsOf(edited, 1)).toEqual([chord(0, 'G')]);
      expect(contentToMarkup(edited)).toBe('[tab]{ch:C}Today is [/tab]\n[tab]{ch:G}gonna be[/tab]');
    });

    it('keeps the chords of a line on return at its end', () => {
      const edited = editSection(content('{ch:C}Today{ch:G}'), 0, 'Today\n');
      expect(chordsOf(edited, 0)).toEqual([chord(0, 'C'), chord(5, 'G')]);
      expect(edited.lines[1].line).toEqual(chordLine(''));
    });

    it('pushes the chords of a line down on return at its start', () => {
      const edited = editSection(content('{ch:C}Today'), 0, '\nToday');
      expect(edited.lines[0].line).toEqual(chordLine(''));
      expect(chordsOf(edited, 1)).toEqual([chord(0, 'C')]);
    });

    it('keeps the chords around several pasted lines', () => {
      const edited = editSection(content('{ch:C}one {ch:G}two'), 0, 'one pasted\nlines\nhere two');
      expect(texts(edited)).toEqual(['one pasted', 'lines', 'here two']);
      expect(chordsOf(edited, 0)).toEqual([chord(0, 'C')]);
      expect(chordsOf(edited, 2)).toEqual([chord(5, 'G')]);
    });

    it('drops the chords in between when deleting across lines', () => {
      const edited = editSection(content('{ch:C}one {ch:D}x', '{ch:E}middle', 'y {ch:G}two'), 0, 'one two');
      expect(texts(edited)).toEqual(['one two']);
      expect(chordsOf(edited, 0)).toEqual([chord(0, 'C'), chord(4, 'G')]);
    });

    it('joins a line to the line above on backspace at its start', () => {
      const edited = editSection(content('{ch:C}one ', '{ch:G}two'), 0, 'one two');
      expect(chordsOf(edited, 0)).toEqual([chord(0, 'C'), chord(4, 'G')]);
    });

    it('keeps the chords of a chord-only line when joining it', () => {
      const edited = editSection(content('{ch:C}  {ch:G}', 'lyrics'), 0, '  lyrics');
      expect(chordsOf(edited, 0)).toEqual([chord(0, 'C'), chord(2, 'G')]);
    });

    it('puts new lines in the block of the line they were typed on', () => {
      const c = contentFromMarkup('Intro: {ch:C}\n[tab]{ch:G}lyrics[/tab]');
      const edited = editSection(c, 0, 'Intro: \nnotes\nlyrics');
      expect(contentToMarkup(edited)).toBe('Intro: {ch:C}\n[tab]notes[/tab]\n[tab]{ch:G}lyrics[/tab]');
    });
  });

  describe('a row of chords', () => {
    const at = (line: number, column: number): DocPosition => ({ line, column });
    const chords = (c: EditorContent, line: number) => {
      const { line: l } = c.lines[line];
      return l.kind === 'chord' ? l.chords.map(({ offset, name }) => `${name}@${offset}`) : [];
    };
    const texts = (c: EditorContent) => c.lines.map(({ line }) => line.text);
    const addAll = (start: EditorContent, cursor: DocPosition, ...names: string[]) =>
      names.reduce<[EditorContent, DocPosition]>(([c, position], name) => addChordAtCursorOf(c, position, name), [start, cursor]);
    /** Backspace at `cursor`, as the text field reports it */
    const backspace = (c: EditorContent, cursor: DocPosition): [EditorContent, DocPosition] => {
      const offset = offsetIn(c, c.sections[0], cursor);
      const before = textOf(c, c.sections[0]);
      const text = before.substring(0, offset - 1) + before.substring(offset);
      return backspaceChord(c, 0, text, { start: cursor, end: cursor }, offset - 1) ?? [editSection(c, 0, text, undefined, offset - 1), positionIn(text, 0, offset - 1)];
    };

    it('leaves the cursor under the first chord on a line, for lyrics', () => {
      const [c, cursor] = addAll(content(''), at(0, 0), 'Ab');
      expect(cursor).toEqual(at(0, 0));
      expect(chords(editSection(c, 0, 'Today', undefined, 5), 0)).toEqual(['Ab@0']);
    });

    it('puts the cursor past each chord added to it', () => {
      const [c, cursor] = addAll(content(''), at(0, 0), 'Ab', 'A#m', 'Fm');
      expect(chords(c, 0)).toEqual(['Ab@0', 'A#m@4', 'Fm@9']);
      expect(cursor).toEqual(at(0, 13));
      const typed = editSection(c, 0, `${texts(c)[0]}x12`, undefined, 16);
      expect(contentToMarkup(typed)).toBe('[tab]{ch:Ab}    {ch:A#m}     {ch:Fm}    x12[/tab]');
    });

    it('pushes the chords after one added inside it', () => {
      const [c, cursor] = addAll(content('{ch:Ab}    {ch:Eb}    '), at(0, 2), 'Fm');
      expect(chords(c, 0)).toEqual(['Ab@0', 'Fm@4', 'Eb@8']);
      expect(cursor).toEqual(at(0, 8));
    });

    it('has no words between its chords', () => {
      const [c, cursor] = addAll(content('{ch:C}Hello '), at(0, 6), 'G');
      expect(cursor).toEqual(at(0, 6));
      expect(contentToMarkup(c)).toBe('[tab]{ch:C}Hello {ch:G}[/tab]');
      expect(spreadChordRow(c, at(0, 6))[0]).toBe(c);
    });

    it('gets room for its chords when the cursor is put in it', () => {
      const crowded = content('{ch:Ab} {ch:A#m} {ch:Fm}', 'lyrics');
      const [spaced, end] = spreadChordRow(crowded, at(0, 2));
      expect(chords(spaced, 0)).toEqual(['Ab@0', 'A#m@4', 'Fm@9']);
      expect(end).toEqual(at(0, 13));
      expect(spreadChordRow(crowded, at(0, 1))[1]).toEqual(at(0, 4));
      expect(spreadChordRow(spaced, end)[0]).toBe(spaced);
      expect(spreadChordRow(crowded, at(1, 3))[0]).toBe(crowded);
    });

    it('can follow words', () => {
      const [c, end] = spreadChordRow(content('when we come{ch:Ab}{ch:Fm}'), at(0, 12));
      expect(chords(c, 0)).toEqual(['Ab@12', 'Fm@16']);
      expect(end).toEqual(at(0, 20));
    });

    it('is deleted chord by chord with backspace, and then its line', () => {
      const [row, cursor] = addAll(content('when we come', '', '[Verse 2]'), at(1, 0), 'Ab', 'Fm');
      const [one, afterOne] = backspace(row, cursor);
      expect(chords(one, 1)).toEqual(['Ab@0']);
      const [none, afterNone] = backspace(one, afterOne);
      expect(chords(none, 1)).toEqual([]);
      expect(afterNone).toEqual(at(1, 0));
      expect(texts(none)).toEqual(['when we come', '', '[Verse 2]']);
      const [joined, end] = backspace(none, afterNone);
      expect(texts(joined)).toEqual(['when we come', '[Verse 2]']);
      expect(end).toEqual(at(0, 12));
    });

    it('loses the chord the cursor is just after with backspace', () => {
      const [c, cursor] = backspace(content('{ch:Ab}    {ch:Fm}    {ch:Eb}    '), at(0, 8));
      expect(chords(c, 0)).toEqual(['Ab@0', 'Eb@4']);
      expect(cursor).toEqual(at(0, 4));
    });

    it('loses its only chord with backspace, on a line without words', () => {
      const [c, cursor] = backspace(content('lyrics', '{ch:Ab}', 'more'), at(1, 0));
      expect(texts(c)).toEqual(['lyrics', '', 'more']);
      expect(chords(c, 1)).toEqual([]);
      expect(cursor).toEqual(at(1, 0));
    });

    it('leaves backspace alone anywhere but just after a chord', () => {
      expect(contentToMarkup(backspace(content('{ch:C}Hello'), at(0, 5))[0])).toBe('[tab]{ch:C}Hell[/tab]');
      expect(contentToMarkup(backspace(editSection(content('come{ch:Ab}'), 0, 'come  ', undefined, 6), at(0, 6))[0])).toBe('[tab]come{ch:Ab} [/tab]');
      expect(contentToMarkup(backspace(editSection(content('{ch:Ab}'), 0, ' '.repeat(6), undefined, 6), at(0, 6))[0])).toBe('[tab]{ch:Ab}     [/tab]');
    });

    it('knows from the cursor which line break was deleted', () => {
      const c = content('above', '{ch:G}', '', 'below');
      const text = 'above\n\nbelow';
      expect(chords(editSection(c, 0, text, undefined, 5), 0)).toEqual(['G@5']);
      expect(chords(editSection(c, 0, text, undefined, 6), 1)).toEqual(['G@0']);
    });

    it('knows from the cursor which space was typed', () => {
      const [c] = addAll(content(''), at(0, 0), 'Ab', 'Fm');
      expect(chords(editSection(c, 0, ' '.repeat(9), undefined, 3), 0)).toEqual(['Ab@0', 'Fm@5']);
      expect(chords(editSection(c, 0, ' '.repeat(9), undefined, 9), 0)).toEqual(['Ab@0', 'Fm@4']);
    });

    it('keeps the chords after a word corrected before the cursor', () => {
      expect(chords(editSection(content('teh {ch:G}cat'), 0, 'the cat', undefined, 7), 0)).toEqual(['G@4']);
    });
  });

  describe('the block of an edited line', () => {
    const song = '[tab]{ch:C}one[/tab]\n\n[Verse 2]\n[tab]{ch:G}two[/tab]';
    const edit = (c: EditorContent, from: string, to: string) => editSection(c, 0, textOf(c, c.sections[0]).replace(from, to));
    const withChord = (c: EditorContent, text: string) => contentToMarkup(addChordAt(c, texts(c).indexOf(text), 4, 'Am'));

    it('keeps chords above a lyric whose heading is deleted', () => {
      const saved = '[tab]{ch:C}one[/tab]\n\n[tab]{ch:G}two[/tab]';
      expect(contentToMarkup(edit(contentFromMarkup(song), '[Verse 2]\n', ''))).toBe(saved);
      const cleared = edit(contentFromMarkup(song), '[Verse 2]', '');
      expect(contentToMarkup(edit(cleared, '\n\ntwo', '\ntwo'))).toBe(saved);
    });

    it('keeps chords above a lyric joined to a heading and split again', () => {
      const joined = edit(contentFromMarkup(song), '[Verse 2]\ntwo', '[Verse 2]two');
      expect(contentToMarkup(edit(joined, ']two', ']\ntwo'))).toBe('[tab]{ch:C}one[/tab]\n\n[tab][Verse 2][/tab]\n[tab]{ch:G}two[/tab]');
    });

    it('puts a line typed at the end of a verse in a tab block', () => {
      const typed = edit(edit(contentFromMarkup(song), 'one\n', 'one\n\n'), 'one\n', 'one\nnew words');
      expect(withChord(typed, 'new words')).toBe('[tab]{ch:C}one[/tab]\n[tab]new {ch:Am}words[/tab]\n\n[Verse 2]\n[tab]{ch:G}two[/tab]');
    });

    it('puts a line typed under an inserted heading in a tab block', () => {
      const [inserted, cursor] = insertSectionHeader(contentFromMarkup(song), 1, 'Chorus');
      const lines = texts(inserted);
      lines[cursor.line] = 'new words';
      expect(withChord(editSection(inserted, 0, lines.join('\n')), 'new words')).toContain('[Chorus]\n[tab]new {ch:Am}words[/tab]\n');
    });

    it('draws the first chord added to a line above it, and leaves chords between words there', () => {
      expect(contentToMarkup(addChordAt(contentFromMarkup('plain words'), 0, 6, 'G'))).toBe('[tab]plain {ch:G}words[/tab]');
      expect(contentToMarkup(addChordAt(contentFromMarkup('Intro: {ch:C} '), 0, 8, 'G'))).toBe('Intro: {ch:C} {ch:G}');
      expect(contentToMarkup(edit(contentFromMarkup('Intro: {ch:C}'), 'Intro', 'Outro'))).toBe('Outro: {ch:C}');
    });
  });

  describe('cutting, copying and pasting', () => {
    /** Selects `text` in the first section and copies it; `cut` removes it too. Pastes with `paste`. */
    const select = (c: EditorContent, text: string) => {
      const start = textOf(c, c.sections[0]).indexOf(text);
      return { start: positionIn(textOf(c, c.sections[0]), 0, start), end: positionIn(textOf(c, c.sections[0]), 0, start + text.length) };
    };
    const copy = (c: EditorContent, text: string) => {
      const { start, end } = select(c, text);
      return copyText(c, start, end)!;
    };
    const cut = (c: EditorContent, text: string) => {
      const old = textOf(c, c.sections[0]);
      return editSection(c, 0, old.replace(text, ''), { copied: copy(c, text), selection: select(c, text), cursor: old.indexOf(text) });
    };
    const paste = (c: EditorContent, copied: ReturnType<typeof copy>, at: number) => {
      const old = textOf(c, c.sections[0]);
      const text = copied.lines.map(({ line }) => line.text).join('\n');
      const cursor = positionIn(old, 0, at);
      return editSection(c, 0, old.slice(0, at) + text + old.slice(at), { copied, selection: { start: cursor, end: cursor }, cursor: at + text.length });
    };

    it('puts back what was cut, chords and all', () => {
      const c = contentFromMarkup('[tab]a{ch:Eb}b[/tab]\n\n[Outro]\n[tab]{ch:Ab}Come, they {ch:Bbm}told me{ch:Fm}[/tab]\n[tab]{ch:Ab}Our newborn King[/tab]');
      const text = '[Outro]\nCome, they told me';
      const at = textOf(c, c.sections[0]).indexOf(text);
      const without = cut(c, text);
      expect(contentToMarkup(without)).toBe('[tab]a{ch:Eb}b[/tab]\n\n[tab]{ch:Ab}Our newborn King[/tab]');
      expect(contentToMarkup(paste(without, copy(c, text), at))).toBe(contentToMarkup(c));
    });

    it('takes the chords of words cut from a line along, and leaves the others', () => {
      const c = content('{ch:C}one {ch:G}two {ch:D}three');
      const without = cut(c, 'two ');
      expect(contentToMarkup(without)).toBe('[tab]{ch:C}one {ch:D}three[/tab]');
      expect(contentToMarkup(paste(without, copy(c, 'two '), 9))).toBe('[tab]{ch:C}one {ch:D}three{ch:G}two [/tab]');
      expect(contentToMarkup(paste(without, copy(c, 'two '), 4))).toBe(contentToMarkup(c));
    });

    it('pastes a verse again with its chords, next to one with the same words', () => {
      const c = content('{ch:C}la la', '{ch:G}la {ch:D}la', 'end');
      expect(contentToMarkup(paste(c, copy(c, 'la la\nla la\n'), 0))).toBe(
        ['{ch:C}la la', '{ch:G}la {ch:D}la', '{ch:C}la la', '{ch:G}la {ch:D}la', 'end'].map((l) => `[tab]${l}[/tab]`).join('\n'),
      );
    });

    it('keeps chords between words there', () => {
      const c = contentFromMarkup('Intro: {ch:C} {ch:G}\n[tab]{ch:D}lyrics[/tab]\n[tab]end[/tab]');
      const pasted = paste(c, copy(c, 'Intro:  \n'), textOf(c, c.sections[0]).indexOf('end'));
      expect(contentToMarkup(pasted)).toBe('Intro: {ch:C} {ch:G}\n[tab]{ch:D}lyrics[/tab]\nIntro: {ch:C} {ch:G}\n[tab]end[/tab]');
    });

    it('replaces the chords of the text it’s pasted over, one at the end of the line too', () => {
      const c = content('{ch:C}one {ch:G}two{ch:D}', '{ch:Am}three');
      const over = { start: { line: 1, column: 0 }, end: { line: 1, column: 5 } };
      const first = { start: { line: 0, column: 0 }, end: { line: 0, column: 7 } };
      const pasteOver = (copied: ReturnType<typeof copy>, selection: typeof over, text: string, cursor: number) =>
        contentToMarkup(editSection(c, 0, text, { copied, selection, cursor }));
      expect(pasteOver(copy(c, 'one two'), over, 'one two\none two', 15)).toBe('[tab]{ch:C}one {ch:G}two{ch:D}[/tab]\n[tab]{ch:C}one {ch:G}two{ch:D}[/tab]');
      expect(pasteOver(copy(c, 'three'), first, 'three\nthree', 5)).toBe('[tab]{ch:Am}three[/tab]\n[tab]{ch:Am}three[/tab]');
    });

    it('adds no chords when the same word is typed, or other text is pasted', () => {
      const c = content('{ch:C}the th');
      const copied = copy(c, 'the');
      const end = { line: 0, column: 6 };
      const type = (text: string) => contentToMarkup(editSection(c, 0, text, { copied, selection: { start: end, end }, cursor: text.length }));
      expect(type('the the')).toBe('[tab]{ch:C}the the[/tab]');
      expect(type('the thxyz')).toBe('[tab]{ch:C}the thxyz[/tab]');
    });

    it('has nothing to remember for text without chords', () => {
      expect(copyText(content('{ch:C}one two'), { line: 0, column: 4 }, { line: 0, column: 7 })).toBeNull();
    });
  });

  describe('tablature', () => {
    it('starts a staff when pasting tablature', () => {
      const edited = editSection(content('lyrics'), 0, 'lyrics\ne|--0--3--|\nB|--1--0--|\nmore lyrics');
      expect(kinds(edited)).toEqual(['text', 'staff', 'text']);
      expect(edited.lines[1].line.kind).toBe('raw');
      // the tab page shows the staff in one monospace block
      const blocks = parseTabContent(contentToMarkup(edited)).blocks;
      expect(blocks.map((b) => b.tab && b.lines.length > 1)).toEqual([false, true, false]);
    });

    it('moves tablature typed outside a tab block into one', () => {
      const edited = editSection(contentFromMarkup('Intro notes'), 0, 'Intro notes\ne|--0--|');
      expect(contentToMarkup(edited)).toBe('Intro notes\n[tab]e|--0--|[/tab]');
    });

    it('turns a staff line edited into text back into text', () => {
      const c = content('e|--0--|', 'lyrics');
      const edited = editSection(c, 0, 'e is a letter');
      expect(kinds(edited)).toEqual(['text']);
      expect(edited.lines[0].line).toEqual(chordLine('e is a letter'));
    });

    it('puts an inserted staff below the line', () => {
      const [inserted, cursor] = insertStaff(content('one', 'two'), 0, emptyStaff(stringNames(['E', 'A', 'D', 'G', 'B', 'E'])));
      expect(kinds(inserted)).toEqual(['text', 'staff', 'text']);
      expect(cursor).toEqual({ line: 1, column: 0 });
      expect(inserted.lines[inserted.lines.length - 1].line.text).toBe('two');
    });
  });

  describe('inserting from inside a staff', () => {
    const staff = ['e|---|', 'B|---|'];

    it('puts a new staff below the whole staff, with an empty line between them', () => {
      const [inserted, cursor] = insertStaff(content('e|--0--|', 'B|--1--|', 'two'), 0, staff);
      expect(texts(inserted)).toEqual(['e|--0--|', 'B|--1--|', '', 'e|---|', 'B|---|', 'two']);
      expect(cursor).toEqual({ line: 3, column: 0 });
    });

    it('leaves an empty line before a staff that follows', () => {
      const [inserted, cursor] = insertStaff(content('one', 'e|--0--|'), 0, staff);
      expect(texts(inserted)).toEqual(['one', 'e|---|', 'B|---|', '', 'e|--0--|']);
      expect(cursor).toEqual({ line: 1, column: 0 });
    });

    it('puts a heading below the whole staff', () => {
      const [edited] = insertSectionHeader(content('e|--0--|', 'B|--1--|'), 0, 'Chorus');
      expect(texts(edited)).toEqual(['e|--0--|', 'B|--1--|', '[Chorus]', '']);
    });
  });

  describe('chords and headings', () => {
    it('never puts a chord inside an emoji', () => {
      const line = content('a🎸b');
      expect(contentToMarkup(addChordAt(line, 0, 2, 'G'))).toBe('[tab]a{ch:G}🎸b[/tab]');
      // it moves past the whole emoji, and back
      const right = moveChordBy(addChordAt(line, 0, 1, 'G'), 0, 0, 1);
      expect(chordsOf(right, 0)).toEqual([chord(3, 'G')]);
      expect(chordsOf(moveChordBy(right, 0, 0, -1), 0)).toEqual([chord(1, 'G')]);
      expect(chordsOf(moveChordTo(right, 0, 0, { line: 0, column: 2 }), 0)).toEqual([chord(1, 'G')]);
    });

    it('adds, moves, renames and removes a chord', () => {
      let c = content('abc');
      c = addChordAt(c, 0, 1, ' {G} ');
      expect(chordsOf(c, 0)).toEqual([chord(1, 'G')]);
      c = moveChordBy(c, 0, 0, -5);
      expect(chordsOf(c, 0)).toEqual([chord(0, 'G')]);
      c = renameChordAt(c, 0, 0, 'Am');
      expect(chordsOf(c, 0)).toEqual([chord(0, 'Am')]);
      expect(contentChords(c)).toEqual(['Am']);
      c = removeChordAt(c, 0, 0);
      expect(chordsOf(c, 0)).toEqual([]);
    });

    it('pushes a chord along when another is moved onto it', () => {
      let c = content('abcdefg');
      for (const [column, name] of [[1, 'A'], [2, 'B'], [3, 'C'], [6, 'D']] as const) c = addChordAt(c, 0, column, name);
      c = moveChordBy(c, 0, 0, 1);
      expect(chordsOf(c, 0)).toEqual([chord(2, 'A'), chord(3, 'B'), chord(4, 'C'), chord(6, 'D')]);
    });

    it('pushes a chord left when another is moved left onto it', () => {
      let c = content('abcdefg');
      for (const [column, name] of [[1, 'A'], [2, 'B'], [3, 'C']] as const) c = addChordAt(c, 0, column, name);
      c = moveChordBy(c, 0, 2, -1);
      expect(chordsOf(c, 0)).toEqual([chord(0, 'A'), chord(1, 'B'), chord(2, 'C')]);
    });

    it('does not let a chord push another past the start of the line', () => {
      let c = content('abcdefg');
      for (const [column, name] of [[0, 'A'], [1, 'B']] as const) c = addChordAt(c, 0, column, name);
      const before = chordsOf(c, 0);
      c = moveChordBy(c, 0, 1, -1);
      expect(chordsOf(c, 0)).toEqual(before);
    });

    it('pushes a chord along when another is dragged onto it', () => {
      let c = content('abcdefg', 'hijk');
      for (const [column, name] of [[1, 'A'], [2, 'B'], [3, 'C'], [6, 'D']] as const) c = addChordAt(c, 0, column, name);
      // back along its line
      c = moveChordTo(c, 0, 3, { line: 0, column: 1 });
      expect(chordsOf(c, 0)).toEqual([chord(1, 'D'), chord(2, 'A'), chord(3, 'B'), chord(4, 'C')]);
      // and to another line, past the end of its text
      c = moveChordTo(c, 0, 0, { line: 1, column: 9 });
      expect(chordsOf(c, 0)).toEqual([chord(2, 'A'), chord(3, 'B'), chord(4, 'C')]);
      expect(chordsOf(c, 1)).toEqual([chord(9, 'D')]);
      expect(texts(c)).toEqual(['abcdefg', 'hijk']);
    });

    it('leaves a chord dragged nowhere where it is', () => {
      const c = addChordAt(content('abc'), 0, 1, 'G');
      expect(moveChordTo(c, 0, 0, { line: 0, column: 1 })).toEqual(c);
      expect(moveChordTo(c, 0, 0, { line: 5, column: 0 })).toEqual(c);
      expect(moveChordTo(c, 0, 3, { line: 0, column: 0 })).toEqual(c);
    });

    it('replaces an empty line with a heading', () => {
      const [edited, cursor] = insertSectionHeader(content('one', '', 'two'), 1, 'Chorus');
      expect(texts(edited)).toEqual(['one', '[Chorus]', '', 'two']);
      expect(cursor).toEqual({ line: 2, column: 0 });
    });

    it('puts a heading below a line with text', () => {
      const [edited, cursor] = insertSectionHeader(content('one'), 0, 'Verse');
      expect(texts(edited)).toEqual(['one', '[Verse]', '']);
      expect(cursor).toEqual({ line: 2, column: 0 });
    });
  });
});
