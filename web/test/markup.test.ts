import { describe, expect, it } from 'vitest';
import { BLANK_LINE, CHORD_TAG, chordTag, nextChord, TAB_BLOCK, TAB_END, TAB_START } from '../src/model/markup';
import { parseTabContent } from '../src/model/tabContent';
import { parseLine, parseMarkup, serializeMarkup } from '../src/model/tabMarkup';

describe('markup tokens', () => {
  it('keeps the indent of the first of several lines in a tab block', () => {
    const content = '[tab]   PM---|\ne|--0---|[/tab]';
    const [block] = parseTabContent(content).blocks;
    expect(block.tab && block.lines.map((line) => line.text)).toEqual(['   PM---|', 'e|--0---|']);
    expect(serializeMarkup(parseMarkup(content))).toBe(content);
    // a line on its own has nothing to line up with
    expect(serializeMarkup(parseMarkup('[tab]\n   one \n[/tab]'))).toBe('[tab]one[/tab]');
  });

  it('finds chord tags one after another', () => {
    const line = '{ch:Am}la {ch:G/B}la';
    expect(nextChord(line, 0)).toEqual({ start: 0, end: 7, chord: 'Am' });
    expect(nextChord(line, 7)).toEqual({ start: 10, end: 18, chord: 'G/B' });
    expect(nextChord(line, 18)).toBeNull();
  });

  it("doesn't take a tag that never closes for a chord", () => {
    expect(nextChord('la {ch:Am la', 0)).toBeNull();
  });

  it('writes the tag it reads', () => {
    expect(nextChord(chordTag('F#m7'), 0)?.chord).toBe('F#m7');
    expect([...`x${chordTag('C')}y${chordTag('D')}`.matchAll(CHORD_TAG)].map((m) => m[1])).toEqual(['C', 'D']);
  });

  it('finds tab blocks and blank lines', () => {
    const content = `Intro\n\n${TAB_START}one\ntwo${TAB_END}\n${TAB_START}three${TAB_END}`;
    expect([...content.matchAll(TAB_BLOCK)].map((m) => m[1])).toEqual(['one\ntwo', 'three']);
    expect(BLANK_LINE.test('a\n \t\r\nb')).toBe(true);
    expect(BLANK_LINE.test('a\nb')).toBe(false);
  });
});

describe('the tab view and the editor read the same markup', () => {
  const content = '{ch:C}Intro {ch:G}\n\n[tab]{ch:Am}la la {ch:F}la[/tab]\n[tab]more[/tab]\n\n[tab]{ch:C}end[/tab]';

  it('agree on the chords and where the gaps are', () => {
    const viewed = parseTabContent(content);
    const edited = parseMarkup(content);
    expect(edited.blocks.map((b) => b.inTab)).toEqual(viewed.blocks.map((b) => b.tab));
    // the editor keeps a gap as an empty first line of the block after it
    const gapBefore = edited.blocks.map((b) => b.lines[0].kind === 'chord' && b.lines[0].text === '' && b.lines[0].chords.length === 0);
    expect(gapBefore).toEqual(viewed.blocks.map((b) => b.spaceBefore));
    expect(parseTabContent(serializeMarkup(edited))).toEqual(viewed);
  });

  it('keep a line with an unclosed tag as text', () => {
    expect(parseLine('la {ch:Am}la {ch:G la')).toEqual({ kind: 'raw', text: 'la {ch:Am}la {ch:G la' });
    expect(parseTabContent('[tab]la {ch:G la[/tab]').blocks[0].lines).toEqual([{ text: 'la {ch:G la', chords: [] }]);
  });
});
