import { describe, expect, it } from 'vitest';
import evenIfFullTab from '../../app/src/main/assets/EvenIfFullTab.json?raw';
import { chordLine, emptyDocument, isSectionHeader, rawLine, type TabDocument } from '../src/model/tabDocument';
import { insertChordTag, parseMarkup, serializeMarkup } from '../src/model/tabMarkup';
import { parseTabContent } from '../src/model/tabContent';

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

/** What the tab page actually shows for some content. */
function rendered(content: string) {
  return parseTabContent(content.replace(/\r\n/g, '\n'));
}

function expectRoundTripRendersSame(content: string) {
  const serialized = serializeMarkup(parseMarkup(content));
  expect(rendered(serialized)).toEqual(rendered(content));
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
