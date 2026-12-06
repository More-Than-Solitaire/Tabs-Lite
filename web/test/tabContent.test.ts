import { describe, expect, it } from 'vitest';
import { layoutChordRow, linkify, parseTabContent } from '../src/model/tabContent';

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

describe('layoutChordRow', () => {
  it('places chords at their columns and pushes overlapping ones right', () => {
    expect(
      layoutChordRow([
        { column: 0, chord: 'Dsus4' },
        { column: 3, chord: 'A7' },
        { column: 12, chord: 'G' },
      ]),
    ).toEqual([
      { gap: 0, chord: 'Dsus4' },
      { gap: 1, chord: 'A7' },
      { gap: 4, chord: 'G' },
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
