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
  it('splits a line into words and spaces, keeping each chord in its word', () => {
    // "By now y{ch:G}ou should" → G sits on the "o" in the middle of "you"
    expect(toLyricUnits({ text: 'By now you should', chords: [{ column: 8, chord: 'G' }] })).toEqual([
      { text: 'By' },
      { text: ' ' },
      { text: 'now' },
      { text: ' ' },
      { text: 'you', chords: [{ offset: 1, chord: 'G' }] },
      { text: ' ' },
      { text: 'should' },
    ]);
  });

  it('never splits a word, however close its chords are', () => {
    // "wonderwa{ch:Em}l{ch:G}l": the chords move apart above the word instead
    expect(
      toLyricUnits({
        text: 'my wonderwall',
        chords: [
          { column: 11, chord: 'Em' },
          { column: 12, chord: 'G' },
        ],
      }),
    ).toEqual([
      { text: 'my' },
      { text: ' ' },
      {
        text: 'wonderwall',
        chords: [
          { offset: 8, chord: 'Em' },
          { offset: 9, chord: 'G' },
        ],
      },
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
    ).toEqual([
      { text: '  ', chords: [{ offset: 0, chord: 'Em7' }] },
      { text: '  ', chords: [{ offset: 0, chord: 'G' }] },
    ]);
  });

  it('keeps the spaces before a chord over spaces as plain text', () => {
    expect(toLyricUnits({ text: 'a   b', chords: [{ column: 3, chord: 'C' }] })).toEqual([
      { text: 'a' },
      { text: '  ' },
      { text: ' b', chords: [{ offset: 0, chord: 'C' }] },
    ]);
  });

  it('keeps chords on the spaces after a word apart from it', () => {
    // "wonderwal{ch:Cadd9}l{ch:Em7}{ch:G}": each chord after the word gets a space to sit on
    expect(
      toLyricUnits({
        text: 'wonderwall  ',
        chords: [
          { column: 9, chord: 'Cadd9' },
          { column: 10, chord: 'Em7' },
          { column: 11, chord: 'G' },
        ],
      }),
    ).toEqual([
      { text: 'wonderwall', chords: [{ offset: 9, chord: 'Cadd9' }] },
      { text: ' ', chords: [{ offset: 0, chord: 'Em7' }] },
      { text: ' ', chords: [{ offset: 0, chord: 'G' }] },
    ]);
  });

  it('hangs a chord wider than its word over the words after it (WEB-H)', () => {
    // "{ch:D/F#}Up from the {ch:G}grave"
    expect(
      toLyricUnits({
        text: 'Up from the grave',
        chords: [
          { column: 0, chord: 'D/F#' },
          { column: 12, chord: 'G' },
        ],
      }),
    ).toEqual([
      { text: 'Up from', chords: [{ offset: 0, chord: 'D/F#' }] },
      { text: ' ' },
      { text: 'the' },
      { text: ' ' },
      { text: 'grave', chords: [{ offset: 0, chord: 'G' }] },
    ]);
  });

  it('keeps a chord clear of the next one, even over a short word', () => {
    // "{ch:D/F#}in {ch:A}victory": there's no word between them to hang over
    const chords = [
      { column: 0, chord: 'D/F#' },
      { column: 3, chord: 'A' },
    ];
    expect(toLyricUnits({ text: 'in victory', chords })).toEqual([
      { text: 'in', chords: [{ offset: 0, chord: 'D/F#' }] },
      { text: ' ' },
      { text: 'victory', chords: [{ offset: 0, chord: 'A' }] },
    ]);
  });

  it('puts chords past the end of the text on the last unit', () => {
    expect(toLyricUnits({ text: 'me', chords: [{ column: 2, chord: 'D' }] })).toEqual([
      { text: 'me', chords: [{ offset: 2, chord: 'D' }] },
    ]);
    expect(toLyricUnits({ text: '', chords: [{ column: 0, chord: 'D' }] })).toEqual([
      { text: '', chords: [{ offset: 0, chord: 'D' }] },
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

  it('ends a link before the punctuation around it', () => {
    const links = (text: string) => linkify(text).filter((part) => part.kind === 'link').map((part) => part.text);
    expect(links('Watch https://example.com/a.')).toEqual(['https://example.com/a']);
    expect(links('Lesson (www.example.com/a), then play')).toEqual(['www.example.com/a']);
    expect(links('[https://example.com/a]!')).toEqual(['https://example.com/a']);
    expect(linkify('Watch www.example.com/a.').at(-1)).toEqual({ kind: 'text', text: '.' });
  });

  it('keeps punctuation and brackets of its own', () => {
    const links = (text: string) => linkify(text).filter((part) => part.kind === 'link').map((part) => part.text);
    const wiki = 'https://en.wikipedia.org/wiki/Creep_(song)';
    expect(links(`See ${wiki}`)).toEqual([wiki]);
    expect(links(`(see ${wiki}).`)).toEqual([wiki]);
    expect(links('https://example.com/watch?v=a.b&t=1')).toEqual(['https://example.com/watch?v=a.b&t=1']);
  });
});
