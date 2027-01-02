/**
 * Lays a tab out on the pages of a PDF, to read from a music stand. Port of the app's `TabPdf.kt`, with the paper of iOS's
 * `TabPdfRenderer.swift`: test/tabPdf.test.ts has the same cases as `TabPdfTest`. pdfFile.ts writes the pages to a file.
 */
import { displayChord, type ChordNotation } from './chord';
import type { ContentBlock } from './tabContent';

/** The font size of the tab's text and chords, in points */
const CONTENT_FONT_SIZE = 12;
/** The font size of the title, in points */
const TITLE_FONT_SIZE = 18;
/** The smallest a monospace block shrinks to to fit the page, in points; wider ones are cut into pieces, since a PDF can't scroll */
const MIN_MONOSPACE_FONT_SIZE = 7;
/** From one line to the next, in font sizes: what Android's font has */
const LINE_HEIGHT = 1.172;
/** How wide each character of the monospace font, Courier, is in font sizes */
export const MONOSPACE_WIDTH = 0.6;
/** The margins at the sides, and above the first baseline and below the last one, in points */
const SIDE_MARGIN = 40;
const END_MARGIN = 50;

/** A page's size in points */
export interface Paper {
  width: number;
  height: number;
}

/** A4 paper */
export const A4: Paper = { width: 595, height: 842 };
/** US Letter paper */
export const LETTER: Paper = { width: 612, height: 792 };
/** The countries whose printers have US Letter, as on iOS */
const LETTER_REGIONS = ['US', 'CA', 'MX', 'BZ', 'CL', 'CO', 'CR', 'GT', 'NI', 'PA', 'PH', 'PR', 'SV', 'VE'];

/** The paper printers have in `region`, a two-letter code if it's known */
export function paperFor(region: string | undefined): Paper {
  return region !== undefined && LETTER_REGIONS.includes(region) ? LETTER : A4;
}

/** The fonts a PDF is written in */
export type PdfFont = 'regular' | 'bold' | 'mono' | 'monoBold';

/** Text drawn in one go, from `x` with its baseline at `y`, both in points from the page's top left corner */
export interface PdfText {
  text: string;
  x: number;
  y: number;
  font: PdfFont;
  size: number;
}

/** How wide `text` is, in points */
export type MeasureText = (text: string, font: PdfFont, size: number) => number;

/** A chord on a line, over (or, if `inline`, in place of) its text from `start` to `end` */
export interface PdfChord {
  start: number;
  end: number;
  chord: string;
  inline: boolean;
}

/** One line of a block: its text and its chords */
export interface PdfLine {
  text: string;
  chords: PdfChord[];
}

/** A block's lines, each with its chords */
export function pdfLines(block: ContentBlock): PdfLine[] {
  if (block.tab) {
    return block.lines.map(({ text, chords }) => ({
      text,
      chords: chords.map(({ column, chord }) => ({ start: column, end: Math.min(column + 1, text.length), chord, inline: false })),
    }));
  }
  return block.lines.map((parts) => {
    const line: PdfLine = { text: '', chords: [] };
    for (const part of parts) {
      const start = line.text.length;
      line.text += part.kind === 'chord' ? part.chord : part.text;
      if (part.kind === 'chord') line.chords.push({ start, end: line.text.length, chord: part.chord, inline: true });
    }
    return line;
  });
}

/**
 * The column each of a line's chords is drawn at in a monospace block: above its character, or right of the chord before
 * it, then moved left as little as needed to end by `maxColumns`. The text never moves.
 */
export function monospaceChordColumns(line: PdfLine, notation: ChordNotation, maxColumns = Infinity): number[] {
  const lengths = line.chords.map(({ chord }) => displayChord(chord, notation).length);
  let nextFree = 0;
  const columns = line.chords.map(({ start }, i) => {
    const column = Math.max(start, nextFree);
    nextFree = column + lengths[i] + 1;
    return column;
  });
  // from the right, pull back the chords that don't fit, keeping a space between them
  let limit = maxColumns;
  for (let i = columns.length - 1; i >= 0; i--) {
    if (columns[i] + lengths[i] > limit) columns[i] = Math.max(0, limit - lengths[i]);
    limit = columns[i] - 1;
  }
  return columns;
}

/** How many columns a monospace block needs: its longest line or the furthest a chord reaches, whichever is wider */
export function monospaceColumns(lines: PdfLine[], notation: ChordNotation): number {
  return lines.reduce((widest, line) => {
    const last = line.chords.length - 1;
    const chordsEnd = last < 0 ? 0 : monospaceChordColumns(line, notation)[last] + displayChord(line.chords[last].chord, notation).length;
    return Math.max(widest, line.text.trimEnd().length, chordsEnd);
  }, 0);
}

/** How a monospace block is drawn: at `fontSize`, as `chunks` stacked one under another, each the same columns of every line */
export interface MonospaceLayout {
  fontSize: number;
  chunks: PdfLine[][];
}

/**
 * Lays out a monospace block to fit `availableWidth`: at `maxFontSize` or smaller, but where that would be below
 * `minFontSize`, at `minFontSize` and cut into chunks of the columns that fit.
 */
export function layoutMonospaceBlock(
  lines: PdfLine[],
  notation: ChordNotation,
  availableWidth: number,
  maxFontSize = CONTENT_FONT_SIZE,
  minFontSize = MIN_MONOSPACE_FONT_SIZE,
): MonospaceLayout {
  const widthAtMax = monospaceColumns(lines, notation) * MONOSPACE_WIDTH * maxFontSize;
  if (widthAtMax <= availableWidth) return { fontSize: maxFontSize, chunks: [lines] };
  const fitted = (maxFontSize * availableWidth) / widthAtMax;
  if (fitted >= minFontSize) return { fontSize: fitted, chunks: [lines] };
  return { fontSize: minFontSize, chunks: monospaceChunks(lines, Math.max(1, Math.floor(availableWidth / (MONOSPACE_WIDTH * minFontSize)))) };
}

/**
 * Cuts every line of a block at the same columns, `columnsPerChunk` at a time, so each chunk keeps the block's
 * alignment; each chord goes with the chunk its start is in.
 */
export function monospaceChunks(lines: PdfLine[], columnsPerChunk: number): PdfLine[][] {
  // a chord at the end of a line starts just past its text, so it may need a chunk of its own
  const columns = lines.reduce((widest, { text, chords }) => Math.max(widest, text.trimEnd().length, ...chords.map(({ start }) => start + 1)), 0);
  const chunks: PdfLine[][] = [];
  for (let from = 0; from === 0 || from < columns; from += columnsPerChunk) {
    const to = from + columnsPerChunk;
    chunks.push(
      lines.map(({ text, chords }) => ({
        text: text.substring(from, to),
        chords: chords.filter(({ start }) => start >= from && start < to).map((chord) => ({ ...chord, start: chord.start - from, end: chord.end - from })),
      })),
    );
  }
  return chunks;
}

/** A character drawn on the one before it, or the second half of one: a line isn't cut before it */
const JOINS_PREVIOUS = /^[\p{M}\u200d\ufe0f\udc00-\udfff]/u;

/**
 * Splits a line of lyrics wider than `availableWidth` (as `widthOf` measures a piece with its chords) into pieces that
 * fit, between words where it can; each chord goes with its character.
 */
export function wrapLine(line: PdfLine, availableWidth: number, widthOf: (piece: PdfLine) => number): PdfLine[] {
  const { text, chords } = line;
  const pieces: PdfLine[] = [];
  let from = 0;
  const piece = (to: number): PdfLine => ({
    text: text.substring(from, to),
    // the last piece also has the chords past the end of the text
    chords: chords
      .filter(({ start }) => start >= from && (start < to || to === text.length))
      .map((chord) => ({ ...chord, start: chord.start - from, end: chord.end - from })),
  });
  const splitsCharacter = (at: number) => JOINS_PREVIOUS.test(text.substring(at, at + 2));
  while (widthOf(piece(text.length)) > availableWidth) {
    let fitting: number | null = null;
    let betweenWords: number | null = null;
    for (let to = from + 1; to < text.length; to++) {
      if (chords.some(({ start, end }) => start < to && to < end) || splitsCharacter(to)) continue;
      if (widthOf(piece(to)) > availableWidth) break;
      fitting = to;
      if (/\s/.test(text[to - 1]) && !/\s/.test(text[to])) betweenWords = to;
    }
    const to = betweenWords ?? fitting;
    if (to === null) break;
    pieces.push(piece(to));
    from = to;
  }
  return [...pieces, piece(text.length)];
}

/** Part of a line of lyrics: text `x` from the line's start */
interface LineRun {
  text: string;
  x: number;
  chord: boolean;
  /** Whether it's a chord above the line, rather than on it */
  above: boolean;
}

/**
 * Places a line's text and chords: each chord above its character, or in place of its name if it's inline. Where chords
 * would overlap, the later one and the rest of the line move right. `width` includes the chords.
 */
export function layOutLine(line: PdfLine, notation: ChordNotation, measure: MeasureText): { runs: LineRun[]; width: number } {
  const textWidth = (text: string) => measure(text, 'regular', CONTENT_FONT_SIZE);
  const chordWidth = (text: string) => measure(text, 'bold', CONTENT_FONT_SIZE);
  const runs: LineRun[] = [];
  let x = 0;
  let chordsEnd = 0;
  /** Where the next chord above the line may start */
  let nextChord = 0;
  /** The run that text right after it is added to, so the line is drawn in as few as it can be */
  let open: LineRun | null = null;
  const add = (text: string) => {
    if (!text) return;
    if (open) open.text += text;
    else runs.push((open = { text, x, chord: false, above: false }));
    x = open.x + textWidth(open.text);
  };

  let done = 0;
  for (const { start, end, chord, inline } of line.chords) {
    add(line.text.substring(done, start));
    const name = displayChord(chord, notation);
    if (inline) {
      runs.push({ text: name, x, chord: true, above: false });
      // text right after it is kept a little apart, as on the page
      x += chordWidth(/^\s/.test(line.text.substring(end)) ? name : `${name} `);
      open = null;
    } else {
      if (x < nextChord) {
        x = nextChord;
        open = null;
      }
      runs.push({ text: name, x, chord: true, above: true });
      chordsEnd = x + chordWidth(name);
      nextChord = x + chordWidth(`${name} `);
      add(line.text.substring(start, end));
    }
    done = end;
  }
  add(line.text.substring(done));

  const last = runs.at(-1);
  const textEnd = runs.reduce((furthest, run) => Math.max(furthest, run.above ? 0 : run.x + (run.chord ? chordWidth(run.text) : textWidth(run.text.trimEnd()))), 0);
  return { runs, width: last ? Math.max(textEnd, chordsEnd) : 0 };
}

/** The pages of a tab: `title` centred at the top, then `blocks` with each chord above its character, double spaced. */
export function layOutTabPdf(title: string, blocks: ContentBlock[], notation: ChordNotation, paper: Paper, measure: MeasureText): PdfText[][] {
  const availableWidth = paper.width - 2 * SIDE_MARGIN;
  const lineHeight = CONTENT_FONT_SIZE * LINE_HEIGHT;
  let page: PdfText[] = [];
  const pages = [page];
  const draw = (text: string, x: number, y: number, font: PdfFont, size: number) => {
    if (text.trim()) page.push({ text: text.trimEnd(), x, y, font, size });
  };

  /** The baseline of the last line drawn */
  let y = END_MARGIN;
  const titleWidth = (text: string) => measure(text.trimEnd(), 'bold', TITLE_FONT_SIZE);
  wrapLine({ text: title, chords: [] }, availableWidth, ({ text }) => titleWidth(text)).forEach(({ text }, i) => {
    if (i > 0) y += TITLE_FONT_SIZE * LINE_HEIGHT;
    draw(text, (paper.width - titleWidth(text)) / 2, y, 'bold', TITLE_FONT_SIZE);
  });
  // the first line goes where it would after a line of chords and lyrics, with some room after the title
  y += 2 * TITLE_FONT_SIZE * LINE_HEIGHT - 2 * lineHeight;

  const nextLine = (advance: number) => {
    y += advance;
    if (y <= paper.height - END_MARGIN) return;
    pages.push((page = []));
    y = END_MARGIN;
  };

  blocks.forEach((block, index) => {
    // a block that starts a new paragraph has a blank line before it
    if (index > 0 && block.spaceBefore) y += 2 * lineHeight;
    const lines = pdfLines(block);
    // several lines in one [tab] block (tablature, chord charts) only line up in a monospace font
    if (block.tab && lines.length > 1) {
      const { fontSize, chunks } = layoutMonospaceBlock(lines, notation, availableWidth);
      const charWidth = MONOSPACE_WIDTH * fontSize;
      // the font size may have been chosen to fit exactly, and rounding mustn't lose that column
      const maxColumns = Math.floor(availableWidth / charWidth + 0.001);
      // single spaced unless there are chords to fit between the lines
      const advance = fontSize * LINE_HEIGHT * (lines.some(({ chords }) => chords.length > 0) ? 2 : 1);
      chunks.forEach((chunk, i) => {
        // a blank line between the pieces of a block too wide for the page
        if (i > 0) y += fontSize * LINE_HEIGHT;
        for (const line of chunk) {
          nextLine(advance);
          draw(line.text, SIDE_MARGIN, y, 'mono', fontSize);
          monospaceChordColumns(line, notation, maxColumns).forEach((column, c) =>
            draw(displayChord(line.chords[c].chord, notation), SIDE_MARGIN + column * charWidth, y - fontSize, 'monoBold', fontSize),
          );
        }
      });
    } else {
      for (const line of lines.flatMap((whole) => wrapLine(whole, availableWidth, (piece) => layOutLine(piece, notation, measure).width))) {
        // double spaced, with room for chords above the text
        nextLine(2 * lineHeight);
        for (const run of layOutLine(line, notation, measure).runs) {
          draw(run.text, SIDE_MARGIN + run.x, run.above ? y - CONTENT_FONT_SIZE : y, run.chord ? 'bold' : 'regular', CONTENT_FONT_SIZE);
        }
      }
    }
  });
  return pages;
}
