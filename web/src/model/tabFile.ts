/**
 * Reading a tab from a file, ported from the import half of the app's `TabFile.kt` (the other is in tabFileExport.ts). Keep the two in
 * step: test/tabFile.test.ts has the same cases as `TabFileTest`.
 *
 * The formats, told apart by their content:
 * - **The app's markup**: `{ch:NAME}` chords, taken as it is.
 * - **ChordPro**: chords in square brackets inside the lyrics (`[Am]Even if`), with `{directive}`
 *   lines for the title, capo, sections and tablature.
 * - **Ultimate Guitar markup**: a line of `[ch]NAME[/ch]` tags above each line of lyrics, placed
 *   by column (the tags don't count towards it), inside `[tab]...[/tab]` blocks.
 * - **Plain text**: Ultimate Guitar markup without its tags, chords above lyrics.
 */
import { parseChord } from './chordSimplify';
import { CHORD_START, CHORD_TAG, chordTag, TAB_BLOCK, TAB_END, TAB_START } from './markup';
import { chordLine, rawLine, type EditorBlock, type EditorLine, type PlacedChord } from './tabDocument';
import { isTablatureLine, serializeLine, serializeMarkup } from './tabMarkup';

/** A tab read from a file: its content as app markup, and its capo if the file says. */
export interface ImportedTab {
  content: string;
  capo: number | null;
}

/** The song a tab file names: a ChordPro file's title, and its artist if it has one. */
export interface TabFileSong {
  title: string;
  artist: string | null;
}

/** The file has nothing in it that could be a tab. */
export class EmptyTabFileError extends Error {
  constructor() {
    super('The file has no tab in it');
    this.name = 'EmptyTabFileError';
  }
}

/** Bigger than any tab: a file this size is something else. */
export const MAX_TAB_FILE_BYTES = 1_000_000;

/** The file endings the file picker offers, though any text file can be picked. */
export const TAB_FILE_ACCEPT = '.cho,.chordpro,.chopro,.crd,.pro,.txt,text/plain';

/**
 * Why a picked file can't be a tab, before reading it as one, or null if it may be: too big, or not
 * text (a PDF, an image, a Guitar Pro file).
 */
export function tabFileProblem(size: number, text: string): string | null {
  if (size > MAX_TAB_FILE_BYTES) return 'That file is too big to be a tab.';
  if (text.startsWith('%PDF') || text.includes('\0')) return 'That file isn’t text. PDFs, images and Guitar Pro files can’t be imported.';
  return null;
}

/** Starts a chord tag in Ultimate Guitar markup */
export const UG_CHORD_START = '[ch]';
/** Ends a chord tag in Ultimate Guitar markup */
export const UG_CHORD_END = '[/ch]';
const BYTE_ORDER_MARK = '﻿';

const UG_CHORD = /\[ch\](.*?)\[\/ch\]/g;
const CHORDPRO_DIRECTIVE = /^\s*\{\s*([A-Za-z_-]+)\s*(?::\s*(.*?))?\s*\}\s*$/;
const CHORDPRO_CHORD = /\[([^[\]]*)\]/g;
const SECTION_HEADER = /^\s*\[([^[\]]+)\]\s*$/;

/**
 * Three lowercase letters in a row: in brackets, a word like `[Chorus]` rather than a chord, unless
 * it's a chord name `parseChord` understands (`[Cmaj7]`, `[Asus4]`)
 */
const WORD_IN_BRACKETS = /[a-z]{3,}/;

/** Tokens a line of chords can have besides chords: bar lines, repeats (`x2`), "no chord" */
const CHORD_LINE_FILLER = /^(?:[|/\\%.()\-x0-9:]+|N\.?C\.?)$/i;

/**
 * Read a tab file in any of the text formats (or the app's own markup).
 *
 * @throws EmptyTabFileError if the file has no content
 */
export function readTabFile(text: string): ImportedTab {
  const normalized = withoutByteOrderMark(normalize(text));
  let imported: ImportedTab;
  if (normalized.includes(CHORD_START)) imported = { content: normalized, capo: null };
  else if (normalized.includes(UG_CHORD_START) || normalized.includes(TAB_START)) imported = { content: fromUgMarkup(normalized), capo: null };
  else if (isChordPro(normalized)) imported = fromChordPro(normalized);
  else imported = { content: fromUgMarkup(fromPlainText(normalized)), capo: null };
  if (!/\S/.test(imported.content)) throw new EmptyTabFileError();
  return { ...imported, content: imported.content.replace(/^\n+|\n+$/g, '') };
}

/** The song a tab file names, or null if it doesn't name one, as formats other than ChordPro don't. */
export function songOfTabFile(text: string): TabFileSong | null {
  let title: string | null = null;
  let artist: string | null = null;
  for (const line of withoutByteOrderMark(normalize(text)).split('\n')) {
    const directive = CHORDPRO_DIRECTIVE.exec(line.trimEnd());
    if (!directive) continue;
    const value = (directive[2] ?? '').trim();
    if (!value) continue;
    const name = directive[1].toLowerCase();
    if ((name === 'title' || name === 't') && title === null) title = value;
    else if (name === 'artist' && artist === null) artist = value;
  }
  return title === null ? null : { title, artist };
}

/**
 * The form of a new tab with this content (app markup): Tabs if it has more lines of tablature than lines with chords, otherwise
 * Chords; null if it has neither, so it may not be a tab at all (`TabFile.formOf`)
 */
export function formOfTab(content: string): 'Chords' | 'Tabs' | null {
  const lines = content.split('\n');
  const tablature = lines.filter(isTablatureLine).length;
  const chords = lines.filter((line) => line.search(CHORD_TAG) >= 0).length;
  return tablature > chords ? 'Tabs' : chords > 0 ? 'Chords' : null;
}

function isChordPro(text: string): boolean {
  return text.split('\n').some(
    (line) =>
      CHORDPRO_DIRECTIVE.test(line) ||
      (sectionName(line) === null && [...line.matchAll(CHORDPRO_CHORD)].some((match) => parseChord(match[1]) !== null)),
  );
}

/**
 * Ultimate Guitar markup as app markup: inside `[tab]` blocks, a line of `[ch]` tags is merged
 * into the line below it by column; elsewhere `[ch]` tags become chords where they are.
 */
export function fromUgMarkup(content: string): string {
  const normalized = normalize(content);
  let out = '';
  let lastIndex = 0;
  for (const match of normalized.matchAll(TAB_BLOCK)) {
    out += fromUgChords(normalized.substring(lastIndex, match.index));
    out += TAB_START + fromUgTabBlock(match[1]) + TAB_END;
    lastIndex = match.index + match[0].length;
  }
  return out + fromUgChords(normalized.substring(lastIndex));
}

function fromUgChords(text: string): string {
  return text.replace(UG_CHORD, (_, name: string) => chordTag(name));
}

/** Whether `line` has `[ch]` tags and nothing else but spaces */
function isUgChordLine(line: string): boolean {
  return line.includes(UG_CHORD_START) && !/\S/.test(line.replace(UG_CHORD, ''));
}

function fromUgTabBlock(block: string): string {
  const lines = block.split('\n');
  const out: string[] = [];
  let i = 0;
  while (i < lines.length) {
    const line = lines[i];
    if (!isUgChordLine(line)) {
      out.push(fromUgChords(line));
      i++;
      continue;
    }
    const chords = ugChordPositions(line);
    const next = lines[i + 1];
    if (next !== undefined && /\S/.test(next) && !isUgChordLine(next)) {
      // the chords are played on the line below them
      out.push(serializeLine(chordLine(fromUgChords(next), chords)));
      i += 2;
    } else {
      out.push(serializeLine(chordLine('', chords)));
      i++;
    }
  }
  return out.join('\n');
}

/** The chords in a line of `[ch]` tags, at the columns they show at: the tags take up no room, but the chord names do. */
function ugChordPositions(line: string): PlacedChord[] {
  const chords: PlacedChord[] = [];
  let column = 0;
  let lastEnd = 0;
  for (const match of line.matchAll(UG_CHORD)) {
    column += match.index - lastEnd;
    const name = match[1];
    chords.push({ offset: column, name });
    column += name.length;
    lastEnd = match.index + match[0].length;
  }
  return chords;
}

/**
 * Plain chords-above-lyrics text as Ultimate Guitar markup: each line of only chords gets its
 * chords tagged, and goes in a `[tab]` block with the line of lyrics below it
 */
function fromPlainText(text: string): string {
  const lines = text.split('\n');
  const out: string[] = [];
  let i = 0;
  while (i < lines.length) {
    const line = lines[i];
    if (!isPlainChordLine(line)) {
      out.push(line);
      i++;
      continue;
    }
    const tagged = tagPlainChords(line);
    const next = lines[i + 1];
    if (next !== undefined && /\S/.test(next) && !isPlainChordLine(next)) {
      out.push(`${TAB_START}${tagged}\n${next}${TAB_END}`);
      i += 2;
    } else {
      out.push(`${TAB_START}${tagged}${TAB_END}`);
      i++;
    }
  }
  return out.join('\n');
}

function isPlainChordLine(line: string): boolean {
  const tokens = line
    .trim()
    .split(/\s+/)
    .filter((token) => token !== '');
  return tokens.some(isChord) && tokens.every((token) => isChord(token) || CHORD_LINE_FILLER.test(token));
}

function tagPlainChords(line: string): string {
  return line.trimEnd().replace(/\S+/g, (word) => (isChord(word) ? UG_CHORD_START + word + UG_CHORD_END : word));
}

function isChord(token: string): boolean {
  return parseChord(token) !== null;
}

/**
 * A ChordPro file as app markup. Lines with chords go in `[tab]` blocks with each chord before the
 * character it's played on; section directives and comments become headings like `[Chorus]`;
 * `{start_of_tab}` sections are kept as they are. The title, artist and other directives are left
 * out: the tab belongs to a song already.
 */
export function fromChordPro(text: string): ImportedTab {
  const blocks: EditorBlock[] = [];
  let capo: number | null = null;
  let inTabEnvironment = false;

  const add = (line: EditorLine, inTab: boolean) => {
    const last = blocks[blocks.length - 1];
    if (last && last.inTab === inTab) blocks[blocks.length - 1] = { ...last, lines: [...last.lines, line] };
    else blocks.push({ inTab, lines: [line] });
  };

  // a blank line belongs to whichever block came before it; the markup shows it as a gap either way
  const addBlank = () => {
    const last = blocks[blocks.length - 1];
    if (!last) return;
    blocks[blocks.length - 1] = { ...last, lines: [...last.lines, last.inTab && inTabEnvironment ? rawLine('') : chordLine('')] };
  };

  const heading = (name: string) => add(chordLine(`[${name.trim()}]`), false);

  for (const rawText of text.split('\n')) {
    const line = rawText.trimEnd();
    const directive = CHORDPRO_DIRECTIVE.exec(line);
    if (directive) {
      const name = directive[1].toLowerCase();
      const value = (directive[2] ?? '').trim();
      switch (name) {
        case 'capo':
          capo = /^[+-]?\d+$/.test(value) ? parseInt(value, 10) : null;
          break;
        case 'comment':
        case 'c':
        case 'comment_italic':
        case 'ci':
        case 'comment_box':
        case 'cb':
        case 'highlight':
          if (value) heading(value);
          break;
        case 'chorus':
        case 'soc':
          heading(value || 'Chorus');
          break;
        case 'start_of_tab':
        case 'sot':
          inTabEnvironment = true;
          break;
        case 'end_of_tab':
        case 'eot':
          inTabEnvironment = false;
          break;
        case 'sov':
          heading(value || 'Verse');
          break;
        case 'sob':
          heading(value || 'Bridge');
          break;
        default:
          if (name.startsWith('start_of_') && name !== 'start_of_grid') {
            const section = name.substring('start_of_'.length);
            heading(value || section.charAt(0).toUpperCase() + section.substring(1));
          }
      }
    } else if (inTabEnvironment) {
      if (/\S/.test(line)) add(rawLine(line), true);
      else addBlank();
    } else if (line.trimStart().startsWith('#')) {
      // a comment in the file
    } else if (!/\S/.test(line)) {
      addBlank();
    } else if (isSectionHeader(line)) {
      add(chordLine(line.trim()), false);
    } else {
      const parsed = chordProLyricLine(line);
      // chords above lyrics go in a [tab] block; a line of only chords shows them inline, without an
      // empty line under them
      add(parsed, parsed.kind === 'chord' && parsed.chords.length > 0 && /\S/.test(parsed.text));
    }
  }

  return { content: blocks.length === 0 ? '' : serializeMarkup({ blocks }), capo };
}

/** What's between the brackets if `line` is a section header such as `[Chorus]`, otherwise null */
export function sectionName(line: string): string | null {
  return SECTION_HEADER.exec(line)?.[1] ?? null;
}

/** Whether `line` is a heading like `[Chorus]`, and not a chord by itself in brackets (`[Am]`) */
function isSectionHeader(line: string): boolean {
  const name = sectionName(line);
  return name !== null && parseChord(name) === null;
}

function chordProLyricLine(line: string): EditorLine {
  let text = '';
  const chords: PlacedChord[] = [];
  let lastEnd = 0;
  for (const match of line.matchAll(CHORDPRO_CHORD)) {
    text += line.substring(lastEnd, match.index);
    // [*text] is an annotation rather than a chord, but it's shown the same way
    const name = match[1].replace(/^\*/, '').trim();
    if (parseChord(name) === null && WORD_IN_BRACKETS.test(name)) {
      // a heading in a line of text, like "[Chorus] (play loud)", rather than a chord
      text += match[0];
    } else if (name) {
      chords.push({ offset: text.length, name });
    }
    lastEnd = match.index + match[0].length;
  }
  return chordLine(text + line.substring(lastEnd), chords);
}

/** `text` with every line break as `\n` */
export function normalize(text: string): string {
  return text.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
}

function withoutByteOrderMark(text: string): string {
  return text.startsWith(BYTE_ORDER_MARK) ? text.substring(BYTE_ORDER_MARK.length) : text;
}
