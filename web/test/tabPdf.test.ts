import { describe, expect, it } from 'vitest';
import { pdfMeasure, winAnsi, writePdf, type TextPainter } from '../src/model/pdfFile';
import { parseTabContent } from '../src/model/tabContent';
import {
  A4,
  LETTER,
  layoutMonospaceBlock,
  layOutLine,
  layOutTabPdf,
  monospaceChordColumns,
  monospaceChunks,
  monospaceColumns,
  paperFor,
  pdfLines,
  wrapLine,
  type PdfLine,
} from '../src/model/tabPdf';

// The layout's cases are ported from the app's TabPdfTest. A chord with no character after it is on a space here, which is part of
// the line's text.

/** The lines of `content`'s single block */
const linesOf = (content: string) => {
  const { blocks } = parseTabContent(content);
  expect(blocks).toHaveLength(1);
  return pdfLines(blocks[0]);
};
const names = (line: PdfLine) => line.chords.map(({ chord }) => chord);
const starts = (line: PdfLine) => line.chords.map(({ start }) => start);

/** Pretends each character is half as wide as the font's size, and draws a 9 by 1 picture */
const painter: TextPainter = {
  width: (text, _, size) => (text.length * size) / 2,
  picture: () => ({ bits: new Uint8Array([0, 127]), columns: 9, rows: 1, width: 9, height: 1, left: 0, below: 0 }),
};
const measure = pdfMeasure(painter);

describe('pdfLines', () => {
  it('keeps a chord at the end of a line on that line', () => {
    const lines = linesOf('[tab]{ch:C}Lyrics here{ch:G}\n{ch:Am}next line[/tab]');
    expect(lines.map(({ text }) => text.trimEnd())).toEqual(['Lyrics here', 'next line']);
    expect(lines.map(names)).toEqual([['C', 'G'], ['Am']]);
    expect(lines.map(starts)).toEqual([[0, 'Lyrics here'.length], [0]]);
  });

  it('puts a chord on tablature at its column', () => {
    const lines = linesOf('[tab]e|-{ch:Am}--0--{ch:G}3--|\nB|---1--0--|[/tab]');
    expect(lines[0].text).toBe('e|---0--3--|');
    expect(starts(lines[0])).toEqual([3, 8]);
    expect(lines[1].chords).toEqual([]);
  });

  it('keeps the place of chords between words', () => {
    expect(linesOf('Intro: {ch:Bb} {ch:F}')).toEqual([
      {
        text: 'Intro: Bb F',
        chords: [
          { start: 7, end: 9, chord: 'Bb', inline: true },
          { start: 10, end: 11, chord: 'F', inline: true },
        ],
      },
    ]);
  });
});

describe('monospace blocks', () => {
  it('count chords past the end of the line', () => {
    expect(monospaceColumns(linesOf('[tab]ab{ch:Cmaj7}\ne|---|[/tab]'), 'english')).toBe(7);
  });

  it('count chords where they are drawn', () => {
    const lines = linesOf('[tab]{ch:Cmaj7}a{ch:G}b\ne|---|[/tab]');
    expect(monospaceChordColumns(lines[0], 'english')).toEqual([0, 6]);
    expect(monospaceColumns(lines, 'english')).toBe(7);
  });

  it('move chords left that would run past the edge', () => {
    const [line] = linesOf('[tab]-----{ch:Am}-{ch:G}-|\ne|-------|[/tab]');
    expect(monospaceChordColumns(line, 'english')).toEqual([5, 8]);
    expect(monospaceChordColumns(line, 'english', 8)).toEqual([4, 7]);
  });

  it('keep their font size if they fit', () => {
    const lines = linesOf(`[tab]${'-'.repeat(40)}\n${'-'.repeat(40)}[/tab]`);
    expect(layoutMonospaceBlock(lines, 'english', 515)).toEqual({ fontSize: 12, chunks: [lines] });
  });

  it('shrink to fit the page', () => {
    const { fontSize, chunks } = layoutMonospaceBlock(linesOf(`[tab]${'-'.repeat(100)}\n${'-'.repeat(100)}[/tab]`), 'english', 515);
    expect(100 * 0.6 * fontSize).toBeCloseTo(515);
    expect(chunks).toHaveLength(1);
  });

  it('are cut at the same columns if they are too wide to shrink', () => {
    // 7 points at 0.6 per point fits 122 columns of 515 points, so 250 columns make three pieces
    const e = 'e|' + '-0--'.repeat(62);
    const b = 'B|' + '--1-'.repeat(62);
    const { fontSize, chunks } = layoutMonospaceBlock(linesOf(`[tab]${e.substring(0, 130)}{ch:Am}${e.substring(130)}\n${b}[/tab]`), 'english', 515);
    expect(fontSize).toBe(7);
    expect(chunks.map(([line]) => line.text)).toEqual([e.substring(0, 122), e.substring(122, 244), e.substring(244)]);
    expect(chunks.map(([, line]) => line.text)).toEqual([b.substring(0, 122), b.substring(122, 244), b.substring(244)]);
    expect(chunks.map(([line]) => names(line))).toEqual([[], ['Am'], []]);
    expect(starts(chunks[1][0])).toEqual([130 - 122]);
  });

  it('keep a chord at the end of a cut line', () => {
    const chunks = monospaceChunks(linesOf(`[tab]${'-'.repeat(10)}{ch:G}\n${'-'.repeat(10)}[/tab]`), 5);
    expect(chunks).toHaveLength(3);
    expect(names(chunks[2][0])).toEqual(['G']);
    expect(starts(chunks[2][0])).toEqual([0]);
  });
});

describe('wrapLine', () => {
  /** The pieces of `content`'s single line, each character but trailing spaces being 1 wide */
  const wrapped = (content: string, width: number) => wrapLine(linesOf(content)[0], width, ({ text }) => text.trimEnd().length);

  it('wraps a long line between words with its chords', () => {
    const pieces = wrapped('[tab]{ch:C}Hello darkness my {ch:G}old friend{ch:Am}[/tab]', 12);
    expect(pieces.map(({ text }) => text)).toEqual(['Hello ', 'darkness my ', 'old friend ']);
    expect(pieces.map(names)).toEqual([['C'], [], ['G', 'Am']]);
    expect(pieces.map(starts)).toEqual([[0], [], [0, 10]]);
  });

  it('cuts a word too long for a line, but not a character', () => {
    expect(wrapped('[tab]aaaaaaaaaa[/tab]', 4).map(({ text }) => text)).toEqual(['aaaa', 'aaaa', 'aa']);
    expect(wrapped('[tab]🎸🎸🎸[/tab]', 3).map(({ text }) => text)).toEqual(['🎸', '🎸', '🎸']);
  });

  it('leaves a line that fits', () => {
    expect(wrapped('[tab]Hello darkness[/tab]', 14)).toHaveLength(1);
  });
});

describe('layOutLine', () => {
  it('moves a chord that would overlap, and its lyrics, right', () => {
    const { runs } = layOutLine(linesOf('[tab]{ch:Cmaj7}a{ch:G}b[/tab]')[0], 'english', measure);
    const [first, a, second, b] = runs;
    expect([first.text, a.text, second.text, b.text]).toEqual(['Cmaj7', 'a', 'G', 'b']);
    expect(second.x).toBeCloseTo(measure('Cmaj7 ', 'bold', 12));
    expect(b.x).toBe(second.x);
  });

  it('draws text without a gap in one go', () => {
    const { runs } = layOutLine(linesOf('[tab]{ch:C}Hello {ch:G}darkness[/tab]')[0], 'english', measure);
    expect(runs.filter(({ chord }) => !chord).map(({ text }) => text)).toEqual(['Hello darkness']);
  });
});

it('starts a new page when one is full, inside the margins', () => {
  const pages = layOutTabPdf('Song - Artist', parseTabContent('[tab]{ch:C}Some words[/tab]\n'.repeat(60)).blocks, 'english', A4, measure);
  expect(pages.length).toBeGreaterThan(1);
  expect(pages.flat().filter(({ text }) => text === 'Some words')).toHaveLength(60);
  for (const { y } of pages.flat()) expect(y).toBeLessThanOrEqual(A4.height - 50);
});

it('uses US Letter where printers have it', () => {
  expect(paperFor('US')).toBe(LETTER);
  expect(paperFor('DE')).toBe(A4);
  expect(paperFor(undefined)).toBe(A4);
});

describe('writePdf', () => {
  it('knows the characters every reader has', () => {
    expect(winAnsi('Aé’')).toEqual([65, 233, 146]);
    expect(winAnsi('Привет')).toBeNull();
    expect(measure('AV', 'regular', 10)).toBeCloseTo(13.34);
  });

  it('lists every object where it is', async () => {
    const pages = [[{ text: 'Hi', x: 40, y: 50, font: 'regular' as const, size: 12 }], [{ text: 'Привет', x: 40, y: 50, font: 'bold' as const, size: 12 }]];
    const file = new TextDecoder('latin1').decode(await writePdf('Привет', pages, A4, painter));
    expect(file.startsWith('%PDF-1.4\n')).toBe(true);
    const table = Number(/startxref\n(\d+)/.exec(file)![1]);
    expect(file.substring(table, table + 4)).toBe('xref');
    const offsets = [...file.substring(table).matchAll(/^(\d{10}) 00000 n /gm)].map(([, offset]) => Number(offset));
    offsets.forEach((offset, i) => expect(file.substring(offset).startsWith(`${i + 1} 0 obj\n`)).toBe(true));
    expect(file).toContain('/Count 2');
    expect(file.match(/\/ImageMask true/g)).toHaveLength(1);
    expect(file).toContain('/Title <feff041f0440');
  });
});
