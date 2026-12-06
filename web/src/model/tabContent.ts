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

/**
 * Lays out the chord row for a lyric line as alternating gaps and chords. A chord that would
 * overlap the previous one is pushed right, keeping one space between them.
 */
export function layoutChordRow(chords: PositionedChord[]): { gap: number; chord: string }[] {
  const row: { gap: number; chord: string }[] = [];
  let width = 0;
  for (const { column, chord } of chords) {
    const start = Math.max(column, width === 0 ? 0 : width + 1);
    row.push({ gap: start - width, chord });
    width = start + chord.length;
  }
  return row;
}
