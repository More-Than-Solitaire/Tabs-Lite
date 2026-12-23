import { describe, expect, it } from 'vitest';
import {
  addChordAt,
  clickAddsChord,
  contentChords,
  contentFromMarkup,
  contentToMarkup,
  editSection,
  insertSectionHeader,
  insertStaff,
  moveChordBy,
  moveChordTo,
  offsetIn,
  positionIn,
  removeChordAt,
  renameChordAt,
  textOf,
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
  it('adds chords with clicks above words and chords only', () => {
    const c = content('[Verse 2]', '', '  ', 'lyrics', '{ch:Am}', '[Riff] {ch:G}');
    expect(c.lines.map((_, line) => clickAddsChord(c, line))).toEqual([false, false, false, true, true, true]);
    expect(clickAddsChord(c, c.lines.length)).toBe(false);
  });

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
