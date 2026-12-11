import { describe, expect, it } from 'vitest';
import { linkify, parseTabContent, toLyricUnits } from '../src/model/tabContent';

describe('parseTabContent', () => {
  it('splits [tab] blocks from inline text and collects chords in order', () => {
    const parsed = parseTabContent(
      'Capo on 2\n\n{ch:Em7}  {ch:G}\n[tab]{ch:Em7}  Today {ch:G}is gonna be[/tab]\nOutro {ch:D}',
    );

    expect(parsed.chords).toEqual(['Em7', 'G', 'D']);
    expect(parsed.blocks.map((b) => b.tab)).toEqual([false, true, false]);

    const intro = parsed.blocks[0];
    expect(intro.tab).toBe(false);
    if (!intro.tab) {
      expect(intro.lines[2]).toEqual([
        { kind: 'chord', chord: 'Em7' },
        { kind: 'text', text: '  ' },
        { kind: 'chord', chord: 'G' },
      ]);
    }
  });

  it('attaches tab-block chords to the next character without taking width', () => {
    const block = parseTabContent('[tab]{ch:Em7}  Today {ch:G}is gonna[/tab]').blocks[0];
    expect(block).toEqual({
      tab: true,
      lines: [
        {
          text: '  Today is gonna',
          chords: [
            { column: 0, chord: 'Em7' },
            { column: 8, chord: 'G' },
          ],
        },
      ],
      spaceBefore: false,
    });
  });

  it('gives a chord a space when nothing follows it or another chord comes next', () => {
    const block = parseTabContent('[tab]a{ch:C}{ch:D}[/tab]').blocks[0];
    expect(block).toEqual({
      tab: true,
      lines: [
        {
          text: 'a  ',
          chords: [
            { column: 1, chord: 'C' },
            { column: 2, chord: 'D' },
          ],
        },
      ],
      spaceBefore: false,
    });
  });

  it('leaves a malformed chord tag as text', () => {
    const block = parseTabContent('[tab]x {ch:Am[/tab]').blocks[0];
    expect(block).toEqual({ tab: true, lines: [{ text: 'x {ch:Am', chords: [] }], spaceBefore: false });
  });

  it('starts a new verse after a blank line between [tab] lines (issue #181)', () => {
    const content = '[tab]{ch:A}Rock of Ages,[/tab]\r\n[tab]let me hide my{ch:E}self[/tab]\r\n\r\n[tab]{ch:A}Not the labors[/tab]\r\n[tab]can fulfill[/tab]';
    expect(parseTabContent(content).blocks.map((b) => b.spaceBefore)).toEqual([false, false, true, false]);
  });

  it('keeps the blank lines around text between [tab] blocks', () => {
    const blocks = parseTabContent('[tab]last line[/tab]\n\nOutro text\n\n[tab]next line[/tab]\n[tab]another[/tab]').blocks;
    expect(blocks.map((b) => [b.tab, b.spaceBefore])).toEqual([
      [true, false],
      [false, true],
      [true, true],
      [true, false],
    ]);
  });

  it('adds no gap at the top, and keeps the gap around an empty [tab] block', () => {
    expect(parseTabContent('\n\n  \n[tab]first[/tab]').blocks[0].spaceBefore).toBe(false);
    expect(parseTabContent('[tab]one[/tab]\n\n[tab][/tab]\n[tab]two[/tab]').blocks.map((b) => b.spaceBefore)).toEqual([false, true]);
  });
});

describe('toLyricUnits', () => {
  it('splits a line into wrappable words, keeping chords on their words', () => {
    // "By now y{ch:G}ou should" → G sits on the "o" in the middle of "you"
    expect(toLyricUnits({ text: 'By now you should', chords: [{ column: 8, chord: 'G' }] })).toEqual([
      { text: 'By' },
      { text: ' ' },
      { text: 'now' },
      { text: ' ' },
      { pieces: [{ text: 'y' }, { chord: 'G', text: 'ou' }] },
      { text: ' ' },
      { text: 'should' },
    ]);
  });

  it('gives each chord over spaces its own unit', () => {
    // a chords-only line: "{ch:Em7}  {ch:G}" in a [tab] block
    expect(
      toLyricUnits({
        text: '    ',
        chords: [
          { column: 0, chord: 'Em7' },
          { column: 2, chord: 'G' },
        ],
      }),
    ).toEqual([{ pieces: [{ chord: 'Em7', text: '  ', reserve: true }] }, { pieces: [{ chord: 'G', text: '  ' }] }]);
  });

  it('gives each far-apart chord over spaces its own unit', () => {
    expect(
      toLyricUnits({
        text: ' '.repeat(16),
        chords: [
          { column: 0, chord: 'C' },
          { column: 8, chord: 'G' },
        ],
      }),
    ).toEqual([{ pieces: [{ chord: 'C', text: ' '.repeat(8) }] }, { pieces: [{ chord: 'G', text: ' '.repeat(8) }] }]);
  });

  it('reserves room for a chord up to a close next chord, keeping the text between together', () => {
    // "...j  a h" with Am on "j", C on "a" and Am on "h": narrow in a proportional font
    const units = toLyricUnits({
      text: 'lelu-j  a h',
      chords: [
        { column: 5, chord: 'Am' },
        { column: 8, chord: 'C' },
        { column: 10, chord: 'Am' },
      ],
    });
    expect(units).toEqual([
      { pieces: [{ text: 'lelu-' }, { chord: 'Am', text: 'j  ', reserve: true }] },
      { pieces: [{ chord: 'C', text: 'a ', reserve: true }] },
      { pieces: [{ chord: 'Am', text: 'h' }] },
    ]);
  });

  it('marks reserved text that ends inside a word, so the gap gets a dash', () => {
    // "wonderwall" with Em on "a" and G on the first "l"
    const units = toLyricUnits({
      text: 'my wonderwall',
      chords: [
        { column: 10, chord: 'Em' },
        { column: 11, chord: 'G' },
      ],
    });
    expect(units).toEqual([
      { text: 'my' },
      { text: ' ' },
      {
        pieces: [
          { text: 'wonderw' },
          { chord: 'Em', text: 'a', reserve: true, splitsWord: true },
          { chord: 'G', text: 'll' },
        ],
      },
    ]);
  });

  it('leaves chords far from the next one unreserved', () => {
    // G is 10 columns before D: more than 3 × ("G" + a space)
    const units = toLyricUnits({
      text: 'one two three four',
      chords: [
        { column: 4, chord: 'G' },
        { column: 14, chord: 'D' },
      ],
    });
    expect(units).toEqual([
      { text: 'one' },
      { text: ' ' },
      { pieces: [{ chord: 'G', text: 'two' }] },
      { text: ' ' },
      { text: 'three' },
      { text: ' ' },
      { pieces: [{ chord: 'D', text: 'four' }] },
    ]);
  });

  it('keeps leading text before the first chord in a space run as plain text', () => {
    expect(toLyricUnits({ text: 'a   b', chords: [{ column: 3, chord: 'C' }] })).toEqual([
      { text: 'a' },
      { text: '  ' },
      { pieces: [{ chord: 'C', text: ' ' }] },
      { text: 'b' },
    ]);
  });
});

describe('linkify', () => {
  it('finds links and adds a scheme when missing', () => {
    expect(linkify('see www.example.com/tab now')).toEqual([
      { kind: 'text', text: 'see ' },
      { kind: 'link', text: 'www.example.com/tab', href: 'https://www.example.com/tab' },
      { kind: 'text', text: ' now' },
    ]);
  });
});
