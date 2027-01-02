/**
 * Parses stored tab content into renderable blocks. Port of the Android `TabContent.kt`.
 *
 * Content is plain text with two kinds of markup:
 * - `[tab]...[/tab]` wraps lyric lines. In these, a `{ch:X}` tag takes no width: its chord is
 *   attached to the next character and drawn above the line.
 * - `{ch:X}` outside `[tab]` blocks is an inline chord, drawn in place (intros, interludes).
 */
import { BLANK_LINE, nextChord, TAB_BLOCK, trimTabBlock } from './markup';

/** A piece of an inline line: plain text, a link or a chord drawn in place. */
export type InlinePart =
  | { kind: 'text'; text: string }
  | { kind: 'link'; text: string; href: string }
  /** `event` is as in `PositionedChord` */
  | { kind: 'chord'; chord: string; original?: string; event?: number };

/** A chord drawn above a lyric line, starting at `column` (in characters). */
export interface PositionedChord {
  column: number;
  chord: string;
  /** The chord the tab has here, if `chord` is a simpler one shown in its place */
  original?: string;
  /** Its index in the song's `ChordSequence`, once `withEvents` has set it; missing for one that can't be followed */
  event?: number;
}

/** A lyric line from a `[tab]` block with the chords that sit above it. */
export interface TabLine {
  text: string;
  chords: PositionedChord[];
}

/**
 * A block of content. `spaceBefore` is set when a blank line came before it, so it starts a new
 * paragraph (usually a verse in a song without `[Verse]` headings) and is shown with a gap above it. `tight` is set for
 * lyrics without the chords over them, which are as close to the block before as to each other. A block without lines
 * has nothing to show in the view mode picked (`tabViewMode.ts`), and only keeps its place.
 */
export type ContentBlock = ({ tab: false; lines: InlinePart[][] } | { tab: true; lines: TabLine[] }) & { spaceBefore: boolean; tight?: boolean };

export interface ParsedTab {
  blocks: ContentBlock[];
  /** Distinct chords, in order of first appearance. */
  chords: string[];
}

// Same pattern as TabContent.URL_PATTERN; group 1 is the link without the leading non-word char.
const URL_PATTERN =
  /(?:^|\W)(((ht|f)tp(s?):\/\/|www\.)(([\w-]+\.)+([\w\-.~]+\/?)*[\p{L}\p{N}.,%_=?&#\-+()[\]*$~@!:/{};']*))/giu;
const SCHEME_PATTERN = /^[a-z][a-z0-9+.-]*:\/\//i;

/** Parses content into blocks. `originals` are from `simplifyContent`, for content it simplified. */
export function parseTabContent(content: string, originals: readonly (string | null)[] = []): ParsedTab {
  const nextOriginal = originals.values();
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
    blocks.push(inlineBlock(text, chords, nextOriginal, blankLineBefore && blocks.length > 0));
    blankLineBefore = BLANK_LINE.test(raw.substring(raw.lastIndexOf(text) + text.length));
  };

  let lastIndex = 0;
  for (const match of content.matchAll(TAB_BLOCK)) {
    addOutsideText(content.substring(lastIndex, match.index));

    const inside = trimTabBlock(match[1]);
    if (inside) {
      blocks.push(tabBlock(inside, chords, nextOriginal, blankLineBefore && blocks.length > 0));
      blankLineBefore = false;
    } else {
      blankLineBefore ||= BLANK_LINE.test(match[1]);
    }

    lastIndex = match.index + match[0].length;
  }
  addOutsideText(content.substring(lastIndex));

  return { blocks, chords: [...chords] };
}

/** The next chord's original as a property, or none if the chord is as written */
function takeOriginal(originals: Iterator<string | null>): { original?: string } {
  const original = originals.next().value;
  return original ? { original } : {};
}

function tabBlock(content: string, chords: Set<string>, originals: Iterator<string | null>, spaceBefore: boolean): ContentBlock {
  const lines = content.split(/\r?\n/).map((line): TabLine => {
    let text = '';
    const positioned: PositionedChord[] = [];
    let i = 0;
    for (let m = nextChord(line, i); m; m = nextChord(line, i)) {
      text += line.substring(i, m.start);
      i = m.end;
      chords.add(m.chord);
      positioned.push({ column: text.length, chord: m.chord, ...takeOriginal(originals) });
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

function inlineBlock(content: string, chords: Set<string>, originals: Iterator<string | null>, spaceBefore: boolean): ContentBlock {
  const lines = content.split(/\r?\n/).map((line) => {
    const parts: InlinePart[] = [];
    let i = 0;
    for (let m = nextChord(line, i); m; m = nextChord(line, i)) {
      parts.push(...linkify(line.substring(i, m.start)));
      parts.push({ kind: 'chord', chord: m.chord, ...takeOriginal(originals) });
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
    const start = match.index + match[0].length - match[1].length;
    const link = trimUrlEnd(match[1]);
    if (start > i) parts.push({ kind: 'text', text: text.substring(i, start) });
    parts.push({ kind: 'link', text: link, href: normalizeUrl(link) });
    i = start + link.length;
  }
  if (i < text.length) parts.push({ kind: 'text', text: text.substring(i) });
  return parts;
}

/** Punctuation that ends the sentence a link is in, rather than the link. */
const SENTENCE_PUNCTUATION = ".,:;!?'*";
/** The brackets that can be around a link or in it, each closing one with its opening one. */
const BRACKETS: Record<string, string> = { ')': '(', ']': '[', '}': '{' };

/** `url` without the punctuation after it, or a closing bracket that was opened before it. */
export function trimUrlEnd(url: string): string {
  let shown = url;
  while (shown) {
    const last = shown[shown.length - 1];
    const opening = BRACKETS[last];
    const unbalanced = opening !== undefined && shown.split(last).length > shown.split(opening).length;
    if (!SENTENCE_PUNCTUATION.includes(last) && !unbalanced) break;
    shown = shown.slice(0, -1);
  }
  return shown;
}

/** Trims a link and adds https:// if it has no scheme (e.g. www.example.com). */
export function normalizeUrl(url: string): string {
  const trimmed = url.trim();
  return SCHEME_PATTERN.test(trimmed) ? trimmed : `https://${trimmed}`;
}

/** A chord in a [LyricUnit], at `offset` characters from the unit's start. */
export interface UnitChord {
  offset: number;
  chord: string;
  /** As in `PositionedChord` */
  original?: string;
  /** As in `PositionedChord` */
  event?: number;
}

/**
 * A piece of a lyric line the browser may wrap between: a word, or a run of spaces. A unit with
 * chords is drawn as one box, with its chords above it in order, each over its letter unless the
 * chord before it is in the way, in which case it moves right. The box is at least as wide as its
 * chords plus a space, so a word's chords never run into the next word's: the room goes between
 * words, and words are never split. A word shorter than its chords also takes the words after it that
 * have none, so the chords hang over those instead of leaving a gap in the lyrics.
 */
export type LyricUnit = { text: string } | { text: string; chords: UnitChord[] };

/**
 * Splits a lyric line into words and runs of spaces, with each chord in the unit of the character
 * it's on. A run of spaces is also split where a chord sits on it, so chords over spaces (as on a
 * line of only chords) each get their own room.
 */
export function toLyricUnits(line: TabLine): LyricUnit[] {
  const { text } = line;
  const chords = [...line.chords].sort((a, b) => a.column - b.column);
  const chordAt = new Set(chords.map(({ column }) => column));
  const isSpace = (i: number) => /\s/.test(text[i]);

  const starts = [0];
  for (let i = 1; i < text.length; i++) {
    if (isSpace(i) !== isSpace(i - 1) || (isSpace(i) && chordAt.has(i))) starts.push(i);
  }

  const units: LyricUnit[] = [];
  let c = 0; // index of the next chord to place
  starts.forEach((start, n) => {
    // the last unit also takes any chord past the end of the text
    const end = n + 1 < starts.length ? starts[n + 1] : Infinity;
    const unitText = text.substring(start, end);
    const unitChords: UnitChord[] = [];
    for (; c < chords.length && chords[c].column < end; c++) {
      const { column, ...chord } = chords[c];
      unitChords.push({ ...chord, offset: Math.min(column, text.length) - start });
    }
    if (unitText === '' && unitChords.length === 0) return;
    units.push(unitChords.length ? { text: unitText, chords: unitChords } : { text: unitText });
  });
  return hangChords(units);
}

/** About how wide a bold character of a chord's name is, in characters of lyrics: a guess on the wide side, as too few words leave a gap */
const CHORD_CHARACTER_WIDTH = 1.4;

/** About how wide a space is, in characters of lyrics */
const SPACE_WIDTH = 0.5;

/** About how many characters of lyrics a unit's chords reach over, with the space after each */
function chordsReach(chords: UnitChord[]): number {
  return chords.reduce((end, { offset, chord }) => Math.max(offset, end) + chord.length * CHORD_CHARACTER_WIDTH + SPACE_WIDTH, 0);
}

/** Joins each word its chords are wider than with the words after it, up to the next chord, until there's text under all of them. */
function hangChords(units: LyricUnit[]): LyricUnit[] {
  const joined: LyricUnit[] = [];
  for (let i = 0; i < units.length; i++) {
    const unit = units[i];
    if (!('chords' in unit)) {
      joined.push(unit);
      continue;
    }
    let { text } = unit;
    const reach = chordsReach(unit.chords);
    while (text.length < reach) {
      // only whole words: a space at the end wouldn't be under the chord, but in the way of wrapping
      const isSpace = units[i + 1]?.text.trim() === '';
      const word = units[i + (isSpace ? 2 : 1)];
      if (!word || 'chords' in word || 'chords' in units[i + 1]) break;
      text += (isSpace ? units[i + 1].text : '') + word.text;
      i += isSpace ? 2 : 1;
    }
    joined.push({ text, chords: unit.chords });
  }
  return joined;
}
