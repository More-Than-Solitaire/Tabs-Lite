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

/**
 * A block of content. `spaceBefore` is set when a blank line came before it, so it starts a new
 * paragraph (usually a verse in a song without `[Verse]` headings) and is shown with a gap above it.
 */
export type ContentBlock = ({ tab: false; lines: InlinePart[][] } | { tab: true; lines: TabLine[] }) & { spaceBefore: boolean };

export interface ParsedTab {
  blocks: ContentBlock[];
  /** Distinct chords, in order of first appearance. */
  chords: string[];
}

const TAB_BLOCK = /\[tab\]([\s\S]*?)\[\/tab\]/g;
/** Two line breaks with only spaces between them. */
const BLANK_LINE = /\n[ \t\r]*\n/;
const CHORD_START = '{ch:';
const CHORD_END = '}';

// Same pattern as TabContent.URL_PATTERN; group 1 is the link without the leading non-word char.
const URL_PATTERN =
  /(?:^|\W)(((ht|f)tp(s?):\/\/|www\.)(([\w-]+\.)+([\w\-.~]+\/?)*[\p{L}\p{N}.,%_=?&#\-+()[\]*$~@!:/{};']*))/giu;
const SCHEME_PATTERN = /^[a-z][a-z0-9+.-]*:\/\//i;

export function parseTabContent(content: string): ParsedTab {
  const chords = new Set<string>();
  const blocks: ContentBlock[] = [];

  // Whether a blank line has been skipped since the last block: songs without [Verse] headings
  // only mark where one verse ends with a blank line between their [tab] lines.
  let blankLineBefore = false;
  const addOutsideText = (raw: string) => {
    const text = raw.trim();
    if (!text) {
      blankLineBefore ||= BLANK_LINE.test(raw);
      return;
    }
    blankLineBefore ||= BLANK_LINE.test(raw.substring(0, raw.indexOf(text)));
    blocks.push(inlineBlock(text, chords, blankLineBefore && blocks.length > 0));
    blankLineBefore = BLANK_LINE.test(raw.substring(raw.lastIndexOf(text) + text.length));
  };

  let lastIndex = 0;
  for (const match of content.matchAll(TAB_BLOCK)) {
    addOutsideText(content.substring(lastIndex, match.index));

    const inside = match[1].trim();
    if (inside) {
      blocks.push(tabBlock(inside, chords, blankLineBefore && blocks.length > 0));
      blankLineBefore = false;
    } else {
      blankLineBefore ||= BLANK_LINE.test(match[1]);
    }

    lastIndex = match.index + match[0].length;
  }
  addOutsideText(content.substring(lastIndex));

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

function tabBlock(content: string, chords: Set<string>, spaceBefore: boolean): ContentBlock {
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
  return { tab: true, lines, spaceBefore };
}

function inlineBlock(content: string, chords: Set<string>, spaceBefore: boolean): ContentBlock {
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
  return { tab: false, lines, spaceBefore };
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
   * The next chord starts right after this text and might overlap this one, so the text must take up
   * at least this chord's width plus a space. The view measures it, since in a proportional font the
   * lyrics can be much narrower than the (bold) chord names above them.
   */
  reserve?: boolean;
  /**
   * The text ends inside a word that the next chord's piece continues. When the reserved room is
   * wider than the text, the view draws a dash in the gap so the word doesn't read as two.
   */
  splitsWord?: boolean;
}

/**
 * Chords closer than this many times their own length (plus a space) to the next chord get room
 * reserved. Generous, because narrow letters in a proportional font can be a third of a chord letter.
 */
const CLOSE_CHORD_FACTOR = 3;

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
  const { text } = line;
  const chords = line.chords.filter(({ column }) => column < text.length);
  const close = chords.map(({ column, chord }, i) => {
    const next = chords[i + 1];
    return next !== undefined && next.column - column <= CLOSE_CHORD_FACTOR * (chord.length + 1);
  });

  // Where the line may wrap: between words and spaces, and at a chord over spaces. Never inside a
  // word, and never between a chord and a close next chord (the text between them reserves room).
  const breaks = new Set<number>([text.length]);
  for (const run of text.matchAll(/\s+|\S+/g)) breaks.add(run.index);
  for (const { column } of chords) if (/\s/.test(text[column])) breaks.add(column);
  chords.forEach(({ column }, i) => {
    if (!close[i]) return;
    for (const b of breaks) if (b > column && b < chords[i + 1].column) breaks.delete(b);
  });

  const units: LyricUnit[] = [];
  let c = 0; // index of the next chord to place
  let start = 0;
  for (const end of [...breaks].sort((a, b) => a - b)) {
    if (end <= start) continue;
    const first = c;
    while (c < chords.length && chords[c].column < end) c++;
    if (first === c) {
      units.push({ text: text.substring(start, end) });
    } else {
      const pieces: LyricPiece[] = [];
      if (chords[first].column > start) pieces.push({ text: text.substring(start, chords[first].column) });
      for (let i = first; i < c; i++) {
        const { column, chord } = chords[i];
        const pieceEnd = i + 1 < c ? chords[i + 1].column : end;
        const piece: LyricPiece = { chord, text: text.substring(column, pieceEnd) };
        if (close[i]) {
          piece.reserve = true;
          if (/\S/.test(text[pieceEnd - 1] ?? ' ') && /\S/.test(text[pieceEnd] ?? ' ')) piece.splitsWord = true;
        }
        pieces.push(piece);
      }
      units.push({ pieces });
    }
    start = end;
  }
  return units;
}
