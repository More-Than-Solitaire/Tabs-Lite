/**
 * Parses stored tab content into renderable blocks. Port of the Android `TabContent.kt`.
 *
 * Content is plain text with two kinds of markup:
 * - `[tab]...[/tab]` wraps lyric lines. In these, a `{ch:X}` tag takes no width: its chord is
 *   attached to the next character and drawn above the line.
 * - `{ch:X}` outside `[tab]` blocks is an inline chord, drawn in place (intros, interludes).
 */

/** A piece of an inline line: plain text, a link or a chord drawn in place. */
export type InlinePart =
  | { kind: 'text'; text: string }
  | { kind: 'link'; text: string; href: string }
  | { kind: 'chord'; chord: string };

/** A chord drawn above a lyric line, starting at `column` (in characters). */
export interface PositionedChord {
  column: number;
  chord: string;
}

/** A lyric line from a `[tab]` block with the chords that sit above it. */
export interface TabLine {
  text: string;
  chords: PositionedChord[];
}

export type ContentBlock = { tab: false; lines: InlinePart[][] } | { tab: true; lines: TabLine[] };

export interface ParsedTab {
  blocks: ContentBlock[];
  /** Distinct chords, in order of first appearance. */
  chords: string[];
}

const TAB_BLOCK = /\[tab\]([\s\S]*?)\[\/tab\]/g;
const CHORD_START = '{ch:';
const CHORD_END = '}';

// Same pattern as TabContent.URL_PATTERN; group 1 is the link without the leading non-word char.
const URL_PATTERN =
  /(?:^|\W)(((ht|f)tp(s?):\/\/|www\.)(([\w-]+\.)+([\w\-.~]+\/?)*[\p{L}\p{N}.,%_=?&#\-+()[\]*$~@!:/{};']*))/giu;
const SCHEME_PATTERN = /^[a-z][a-z0-9+.-]*:\/\//i;

export function parseTabContent(content: string): ParsedTab {
  const chords = new Set<string>();
  const blocks: ContentBlock[] = [];

  let lastIndex = 0;
  for (const match of content.matchAll(TAB_BLOCK)) {
    const before = content.substring(lastIndex, match.index).trim();
    if (before) blocks.push(inlineBlock(before, chords));

    const inside = match[1].trim();
    if (inside) blocks.push(tabBlock(inside, chords));

    lastIndex = match.index + match[0].length;
  }
  const rest = content.substring(lastIndex).trim();
  if (rest) blocks.push(inlineBlock(rest, chords));

  return { blocks, chords: [...chords] };
}

/** Finds the next well-formed `{ch:X}` tag at or after `from`. */
function nextChord(line: string, from: number): { start: number; end: number; chord: string } | null {
  const start = line.indexOf(CHORD_START, from);
  if (start === -1) return null;
  const close = line.indexOf(CHORD_END, start + CHORD_START.length);
  if (close === -1) return null; // malformed tag: leave the rest of the line as text
  return { start, end: close + CHORD_END.length, chord: line.substring(start + CHORD_START.length, close) };
}

function tabBlock(content: string, chords: Set<string>): ContentBlock {
  const lines = content.split(/\r?\n/).map((line): TabLine => {
    let text = '';
    const positioned: PositionedChord[] = [];
    let i = 0;
    for (let m = nextChord(line, i); m; m = nextChord(line, i)) {
      text += line.substring(i, m.start);
      i = m.end;
      chords.add(m.chord);
      positioned.push({ column: text.length, chord: m.chord });
      // The chord belongs to the next character. If there isn't one (end of line, or another
      // chord straight after), give it a space to sit on, like the app does.
      const next = line[i];
      if (next === undefined || next === '{') {
        text += ' ';
      } else {
        text += next;
        i++;
      }
    }
    text += line.substring(i);
    return { text, chords: positioned };
  });
  return { tab: true, lines };
}

function inlineBlock(content: string, chords: Set<string>): ContentBlock {
  const lines = content.split(/\r?\n/).map((line) => {
    const parts: InlinePart[] = [];
    let i = 0;
    for (let m = nextChord(line, i); m; m = nextChord(line, i)) {
      parts.push(...linkify(line.substring(i, m.start)));
      parts.push({ kind: 'chord', chord: m.chord });
      chords.add(m.chord);
      i = m.end;
    }
    parts.push(...linkify(line.substring(i)));
    return parts;
  });
  return { tab: false, lines };
}

/** Splits text into text and link parts. */
export function linkify(text: string): InlinePart[] {
  if (!text) return [];
  const parts: InlinePart[] = [];
  let i = 0;
  for (const match of text.matchAll(URL_PATTERN)) {
    const link = match[1];
    const start = match.index + match[0].length - link.length;
    if (start > i) parts.push({ kind: 'text', text: text.substring(i, start) });
    parts.push({ kind: 'link', text: link, href: normalizeUrl(link) });
    i = start + link.length;
  }
  if (i < text.length) parts.push({ kind: 'text', text: text.substring(i) });
  return parts;
}

/** Trims a link and adds https:// if it has no scheme (e.g. www.example.com). */
export function normalizeUrl(url: string): string {
  const trimmed = url.trim();
  return SCHEME_PATTERN.test(trimmed) ? trimmed : `https://${trimmed}`;
}

/** Text with an optional chord drawn above its start. */
export interface LyricPiece {
  chord?: string;
  text: string;
  /**
   * Extra space (in characters) to add after the text so the next chord doesn't overlap this one.
   * Only set when the chords are closer together than this chord is wide.
   */
  pad?: number;
}

/**
 * A unit the browser may wrap between. Plain text wraps normally. Pieces are kept together on one
 * line (a word with chords inside it, or a chord over a run of spaces).
 */
export type LyricUnit = { text: string } | { pieces: LyricPiece[] };

/**
 * Splits a lyric line into wrappable units so that long lines can wrap on narrow screens while
 * each chord stays above the character it belongs to.
 */
export function toLyricUnits(line: TabLine): LyricUnit[] {
  // Space each chord needs before the next one starts: its name plus one blank.
  const pads = line.chords.map(({ column, chord }, i) => {
    const next = line.chords[i + 1];
    return next ? Math.max(0, chord.length + 1 - (next.column - column)) : 0;
  });

  const units: LyricUnit[] = [];
  let c = 0; // index of the next chord to place
  for (const run of line.text.matchAll(/\s+|\S+/g)) {
    const start = run.index;
    const end = start + run[0].length;
    const first = c;
    while (c < line.chords.length && line.chords[c].column < end) c++;
    const chordsInRun = line.chords.slice(first, c);

    if (chordsInRun.length === 0) {
      units.push({ text: run[0] });
      continue;
    }

    const pieces: LyricPiece[] = [];
    if (chordsInRun[0].column > start) pieces.push({ text: line.text.substring(start, chordsInRun[0].column) });
    chordsInRun.forEach(({ column, chord }, i) => {
      const next = i + 1 < chordsInRun.length ? chordsInRun[i + 1].column : end;
      const pad = pads[first + i];
      pieces.push(pad ? { chord, text: line.text.substring(column, next), pad } : { chord, text: line.text.substring(column, next) });
    });

    if (/\S/.test(run[0])) {
      // A word: keep it whole so a chord in the middle of it can't be split off.
      units.push({ pieces });
    } else {
      // Spaces: each chord is its own unit, so the line can still wrap between chords.
      for (const piece of pieces) units.push(piece.chord ? { pieces: [piece] } : { text: piece.text });
    }
  }
  return units;
}
