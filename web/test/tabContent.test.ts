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
    });
  });

  it('leaves a malformed chord tag as text', () => {
    const block = parseTabContent('[tab]x {ch:Am[/tab]').blocks[0];
    expect(block).toEqual({ tab: true, lines: [{ text: 'x {ch:Am', chords: [] }] });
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
    ).toEqual([{ pieces: [{ chord: 'Em7', text: '  ', pad: 2 }] }, { pieces: [{ chord: 'G', text: '  ' }] }]);
  });

  it('pads only where the next chord would overlap', () => {
    // Dsus4 needs 6 columns but A7 starts 4 later (pad 2). G is far enough from A7 (no pad).
    const units = toLyricUnits({
      text: 'one two three four',
      chords: [
        { column: 0, chord: 'Dsus4' },
        { column: 4, chord: 'A7' },
        { column: 8, chord: 'G' },
      ],
    });
    expect(units).toEqual([
      { pieces: [{ chord: 'Dsus4', text: 'one', pad: 2 }] },
      { text: ' ' },
      { pieces: [{ chord: 'A7', text: 'two' }] },
      { text: ' ' },
      { pieces: [{ chord: 'G', text: 'three' }] },
      { text: ' ' },
      { text: 'four' },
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
