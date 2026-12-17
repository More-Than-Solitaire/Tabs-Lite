import { describe, expect, it } from 'vitest';
import evenIfFullTab from '../../app/src/main/assets/EvenIfFullTab.json?raw';
import { chordLine, emptyDocument, isSectionHeader, rawLine, type TabDocument } from '../src/model/tabDocument';
import { insertChordTag, isTablatureLine, parseMarkup, serializeMarkup } from '../src/model/tabMarkup';
import { parseTabContent, type ContentBlock } from '../src/model/tabContent';

// Ported from the app's TabMarkupTest.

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

/** A line the tab page shows: its text, whether it's in a `[tab]` block, its chords and whether there's a gap above it */
interface RenderedLine {
  text: string;
  tab: boolean;
  chords: [string, number][];
  gapBefore: boolean;
}

/**
 * What the tab page actually shows for some content, line by line, with chord columns relative to the
 * line (inline chords marked `{il}`). Lines rather than blocks, since `serializeMarkup` gives each lyric
 * line its own `[tab]` block.
 */
function rendered(content: string): RenderedLine[] {
  return parseTabContent(content.replace(/\r\n/g, '\n')).blocks.flatMap((block): RenderedLine[] => {
    if (block.tab) {
      return block.lines.map((line, i) => ({
        text: line.text,
        tab: true,
        chords: line.chords.map((c): [string, number] => [c.chord, c.column]),
        gapBefore: block.spaceBefore && i === 0,
      }));
    }
    return block.lines.map((parts, i) => {
      let text = '';
      const chords: [string, number][] = [];
      for (const part of parts) {
        if (part.kind === 'chord') chords.push(['{il}' + part.chord, text.length]);
        else text += part.text;
      }
      return { text, tab: false, chords, gapBefore: block.spaceBefore && i === 0 };
    });
  });
}

/**
 * A lyric line that shared a block loses its indent when it gets its own, as there's nothing left to
 * line it up with. Tablature keeps it.
 */
function withoutLyricIndent(line: RenderedLine): RenderedLine {
  if (isTablatureLine(line.text)) return line;
  const indent = line.text.length - line.text.trimStart().length;
  return { ...line, text: line.text.substring(indent), chords: line.chords.map(([name, start]) => [name, start - indent]) };
}

/** The text and monospace flag of each block the tab page shows: several lines in one `[tab]` block are monospace */
function monospaceBlocks(content: string): [string, boolean][] {
  return parseTabContent(content).blocks.map((block: ContentBlock): [string, boolean] =>
    block.tab
      ? [block.lines.map((line) => line.text).join('\n'), block.lines.length > 1]
      : [block.lines.map((parts) => parts.map((part) => (part.kind === 'chord' ? '' : part.text)).join('')).join('\n'), false],
  );
}

function expectRoundTripRendersSame(content: string) {
  const serialized = serializeMarkup(parseMarkup(content));
  expect(rendered(serialized).map(withoutLyricIndent)).toEqual(rendered(content).map(withoutLyricIndent));
  // serializing again is stable
  expect(serializeMarkup(parseMarkup(serialized))).toBe(serialized);
}

function findContent(value: unknown): string | null {
  if (Array.isArray(value)) {
    for (const child of value) {
      const found = findContent(child);
      if (found !== null) return found;
    }
  } else if (value && typeof value === 'object') {
    for (const [key, child] of Object.entries(value)) {
      if (key === 'content' && typeof child === 'string') return child;
      const found = findContent(child);
      if (found !== null) return found;
    }
  }
  return null;
}

describe('tabMarkup', () => {
  it('round-trips the sample so it renders the same', () => {
    expectRoundTripRendersSame(sample);
  });

  it('round-trips a full tab so it renders the same', () => {
    const content = findContent(JSON.parse(evenIfFullTab));
    expect(content).not.toBeNull();
    // the asset uses the legacy [ch] syntax; convert it to the syntax the app stores and renders
    const converted = content!.replace(/\[ch\](.*?)\[\/ch\]/g, '{ch:$1}');
    expect(converted).toContain('{ch:');
    expectRoundTripRendersSame(converted);
  });

  it('round-trips edge cases', () => {
    expectRoundTripRendersSame('');
    expectRoundTripRendersSame('no chords at all');
    expectRoundTripRendersSame('[tab][/tab]');
    expectRoundTripRendersSame('[tab]unclosed {ch:C chord[/tab]');
    expectRoundTripRendersSame('[tab]a[/tab]\r\n\r\n[tab]b[/tab]');
    expectRoundTripRendersSame('[tab]unterminated tab block');
  });

  it('extracts chord offsets', () => {
    const doc = parseMarkup('[tab]{ch:C}Hello {ch:G}world{ch:Am}[/tab]');
    expect(doc.blocks).toHaveLength(1);
    expect(doc.blocks[0].inTab).toBe(true);
    expect(doc.blocks[0].lines[0]).toEqual(
      chordLine('Hello world', [
        { offset: 0, name: 'C' },
        { offset: 6, name: 'G' },
        { offset: 11, name: 'Am' },
      ]),
    );
  });

  it('keeps tablature and malformed lines raw', () => {
    const lines = parseMarkup('[tab]e|--0--|\n{ch:C oops\nlyrics[/tab]').blocks[0].lines;
    expect(lines[0]).toEqual(rawLine('e|--0--|'));
    expect(lines[1]).toEqual(rawLine('{ch:C oops'));
    expect(lines[2]).toEqual(chordLine('lyrics'));
  });

  it('pads chords past the end of the text', () => {
    const doc: TabDocument = { blocks: [{ inTab: true, lines: [chordLine('ab', [{ offset: 5, name: 'G' }])] }] };
    expect(serializeMarkup(doc)).toBe('[tab]ab   {ch:G}[/tab]');
  });

  it('keeps the order of chords at the same offset', () => {
    const doc: TabDocument = {
      blocks: [
        {
          inTab: true,
          lines: [
            chordLine('x', [
              { offset: 0, name: 'C' },
              { offset: 0, name: 'G' },
            ]),
          ],
        },
      ],
    };
    expect(serializeMarkup(doc)).toBe('[tab]{ch:C}{ch:G}x[/tab]');
  });

  it('still shows chords above the letter they were typed before after editing', () => {
    const serialized = serializeMarkup(parseMarkup('[tab]{ch:C}Hello {ch:G}world{ch:Am}[/tab]'));
    // compare the visible text: the page pads a space so the last chord has a letter to sit over
    const shown = rendered(serialized).map((line) => [line.text.trimEnd(), line.tab, line.chords]);
    expect(shown).toEqual([
      [
        'Hello world',
        true,
        [
          ['C', 0],
          ['G', 6],
          ['Am', 11],
        ],
      ],
    ]);
  });

  it('keeps tablature and broken chord markup exactly as typed after editing', () => {
    const lines = rendered(serializeMarkup(parseMarkup('[tab]e|--0--|\n{ch:C oops\nlyrics[/tab]')));
    expect(lines.map((line) => line.text).filter((text) => text !== '')).toEqual(['e|--0--|', '{ch:C oops', 'lyrics']);
    expect(lines.every((line) => line.chords.length === 0)).toBe(true);
  });

  it('gives each lyric line its own tab block', () => {
    const doc = parseMarkup('[tab]{ch:Bb}Even if the {ch:F}sun refused to shine\nEven if we {ch:Gm}lived[/tab]');
    expect(serializeMarkup(doc)).toBe('[tab]{ch:Bb}Even if the {ch:F}sun refused to shine[/tab]\n[tab]Even if we {ch:Gm}lived[/tab]');
  });

  it('keeps a blank line between lyric lines as a gap', () => {
    const doc = parseMarkup('[tab]{ch:Bb}Even if the {ch:F}sun refused to shine\n\n\nEven if we {ch:Gm}lived[/tab]');
    expect(serializeMarkup(doc)).toBe('[tab]{ch:Bb}Even if the {ch:F}sun refused to shine[/tab]\n\n[tab]Even if we {ch:Gm}lived[/tab]');
  });

  it('keeps the blank lines between verses when editing (issue #181)', () => {
    const content =
      'Words by someone\r\n\r\n[tab]{ch:A}Rock of Ages,[/tab]\r\n[tab]let me {ch:E}hide[/tab]\r\n\r\n[tab]{ch:A}Not the labors[/tab]\r\n\r\nOutro';
    expect(serializeMarkup(parseMarkup(content))).toBe(
      'Words by someone\n\n[tab]{ch:A}Rock of Ages,[/tab]\n[tab]let me {ch:E}hide[/tab]\n\n[tab]{ch:A}Not the labors[/tab]\n\nOutro',
    );
    expectRoundTripRendersSame(content);
  });

  it('drops blank lines at the start and end of the document', () => {
    expect(serializeMarkup(parseMarkup('\n\n[tab]a[/tab]\n\n'))).toBe('[tab]a[/tab]');
    const doc: TabDocument = { blocks: [{ inTab: true, lines: [chordLine(''), chordLine('a'), chordLine('')] }] };
    expect(serializeMarkup(doc)).toBe('[tab]a[/tab]');
  });

  it('keeps a chord line with the lyrics below it', () => {
    const content = '[tab]{ch:Bb}       {ch:F}\nEven if the sun refused to shine\nEven if we lived[/tab]';
    const serialized = serializeMarkup(parseMarkup(content));
    expect(serialized).toBe('[tab]{ch:Bb}       {ch:F}\nEven if the sun refused to shine[/tab]\n[tab]Even if we lived[/tab]');
    expect(monospaceBlocks(serialized).map(([, monospace]) => monospace)).toEqual([true, false]);
  });

  it('keeps tablature in one monospace block', () => {
    const content = '[tab][Solo]\ne|-----0-----|\nB|---1---1---|\n\ne|-----3-----|\nB|-----3-----|\nlyrics {ch:C}after[/tab]';
    const serialized = serializeMarkup(parseMarkup(content));
    expect(serialized).toBe(
      '[tab][Solo][/tab]\n[tab]e|-----0-----|\nB|---1---1---|\n\ne|-----3-----|\nB|-----3-----|[/tab]\n[tab]lyrics {ch:C}after[/tab]',
    );
    expect(monospaceBlocks(serialized)).toEqual([
      ['[Solo]', false],
      ['e|-----0-----|\nB|---1---1---|\n\ne|-----3-----|\nB|-----3-----|', true],
      ['lyrics after', false],
    ]);
  });

  it('serializes an empty document to an empty string', () => {
    expect(serializeMarkup(emptyDocument())).toBe('');
    expect(parseMarkup('   ')).toEqual(emptyDocument());
  });

  it('detects section headers', () => {
    expect(isSectionHeader(chordLine('[Chorus]'))).toBe(true);
    expect(isSectionHeader(chordLine('Chorus'))).toBe(false);
    expect(isSectionHeader(chordLine('[Chorus]', [{ offset: 0, name: 'C' }]))).toBe(false);
  });
});

describe('insertChordTag', () => {
  it('replaces the selection and puts the cursor after the tag', () => {
    expect(insertChordTag('hello world', 6, 6, 'G')).toEqual({ text: 'hello {ch:G}world', cursor: 12 });
    expect(insertChordTag('hello world', 0, 5, 'Am')).toEqual({ text: '{ch:Am} world', cursor: 7 });
  });

  it('does nothing for an empty chord', () => {
    expect(insertChordTag('abc', 1, 2, '')).toEqual({ text: 'abc', cursor: 2 });
  });
});
