/**
 * Converts between stored tab markup and a `TabDocument`. Port of the app's `TabMarkup.kt`.
 *
 * Markup format (as read by `parseTabContent`):
 * - `{ch:NAME}` marks a chord. Inside a `[tab]...[/tab]` block it is drawn above the character
 *   that follows it; outside one it is drawn inline.
 * - Text between blocks is trimmed before rendering, as is the text inside each `[tab]` block. A
 *   blank line between two blocks is shown as a gap, which the editor keeps as an empty line.
 *
 * `serializeMarkup` of a parsed document renders the same as the original content (line endings
 * are normalized to `\n`).
 */
import { chordLine, emptyDocument, isBlankLine, rawLine, type EditorBlock, type EditorLine, type PlacedChord, type TabDocument } from './tabDocument';

const CHORD_START = '{ch:';
const CHORD_END = '}';
const TAB_START = '[tab]';
const TAB_END = '[/tab]';

const TAB_BLOCK = /\[tab\]([\s\S]*?)\[\/tab\]/g;
/** Two line breaks with only spaces between them (content is normalized to `\n` first). */
const BLANK_LINE = /\n[ \t]*\n/;

/** Lines that look like guitar tablature, e.g. `e|-----0---|` or `|--3--5--|`. */
const TABLATURE = /\|.*-{2,}|-{2,}.*\|/;

export function parseMarkup(content: string): TabDocument {
  const normalized = content.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
  const blocks: EditorBlock[] = [];

  // A blank line between two blocks starts a new paragraph (a verse, in songs without [Verse]
  // headings); it's kept as an empty line at the start of the next block.
  let blankLineBefore = false;
  const addSegment = (segment: string, inTab: boolean) => {
    const trimmed = segment.trim();
    if (!trimmed) {
      blankLineBefore ||= BLANK_LINE.test(segment);
      return;
    }
    blankLineBefore ||= BLANK_LINE.test(segment.substring(0, segment.indexOf(trimmed)));
    const lines = trimmed.split('\n').map(parseLine);
    blocks.push({ inTab, lines: blankLineBefore && blocks.length > 0 ? [chordLine(''), ...lines] : lines });
    blankLineBefore = BLANK_LINE.test(segment.substring(segment.lastIndexOf(trimmed) + trimmed.length));
  };

  let lastIndex = 0;
  for (const match of normalized.matchAll(TAB_BLOCK)) {
    addSegment(normalized.substring(lastIndex, match.index), false);
    addSegment(match[1], true);
    lastIndex = match.index + match[0].length;
  }
  addSegment(normalized.substring(lastIndex), false);

  return blocks.length === 0 ? emptyDocument() : { blocks };
}

/**
 * Converts a document to markup. Blank lines at the start or end of a block become one blank line
 * between it and its neighbour, which the tab view shows as a gap (`ContentBlock.spaceBefore`).
 */
export function serializeMarkup(document: TabDocument): string {
  const pieces: string[] = [];
  let blankLineBefore = false;
  for (const block of document.blocks) {
    const first = block.lines.findIndex((line) => !isBlankLine(line));
    if (first === -1) {
      blankLineBefore = true;
      continue;
    }
    let last = block.lines.length - 1;
    while (isBlankLine(block.lines[last])) last--;
    // no gap before the first piece: the tab view doesn't show one there
    if ((blankLineBefore || first > 0) && pieces.length > 0) pieces.push('');
    const body = block.lines.slice(first, last + 1).map(serializeLine).join('\n');
    pieces.push(block.inTab ? TAB_START + body + TAB_END : body);
    blankLineBefore = last < block.lines.length - 1;
  }
  return pieces.join('\n');
}

export function parseLine(line: string): EditorLine {
  if (TABLATURE.test(line) || hasUnclosedChordTag(line)) return rawLine(line);

  let text = '';
  const chords: PlacedChord[] = [];
  let index = 0;
  for (;;) {
    const start = line.indexOf(CHORD_START, index);
    if (start === -1) break;
    const end = line.indexOf(CHORD_END, start + CHORD_START.length);
    text += line.substring(index, start);
    chords.push({ offset: text.length, name: line.substring(start + CHORD_START.length, end) });
    index = end + CHORD_END.length;
  }
  text += line.substring(index);

  return chordLine(text, chords);
}

export function serializeLine(line: EditorLine): string {
  if (line.kind === 'raw') return line.text;
  const maxOffset = line.chords.reduce((max, c) => Math.max(max, c.offset), 0);
  let result = line.text.padEnd(maxOffset);
  // insert from the right so earlier offsets stay valid; reversed so same-offset chords keep their order
  const sorted = [...line.chords].sort((a, b) => a.offset - b.offset).reverse();
  for (const chord of sorted) {
    result = result.substring(0, chord.offset) + CHORD_START + chord.name + CHORD_END + result.substring(chord.offset);
  }
  return result;
}

/**
 * Replaces the selection in raw markup with a `{ch:NAME}` tag and returns the new text and the
 * cursor position after the tag (`CreateTabViewModel.insertChord`). An empty chord is a no-op.
 */
export function insertChordTag(text: string, selectionStart: number, selectionEnd: number, chord: string): { text: string; cursor: number } {
  if (!chord) return { text, cursor: selectionEnd };
  const tag = CHORD_START + chord + CHORD_END;
  return { text: text.substring(0, selectionStart) + tag + text.substring(selectionEnd), cursor: selectionStart + tag.length };
}

function hasUnclosedChordTag(line: string): boolean {
  let index = 0;
  for (;;) {
    const start = line.indexOf(CHORD_START, index);
    if (start === -1) return false;
    const end = line.indexOf(CHORD_END, start + CHORD_START.length);
    if (end === -1) return true;
    index = end + CHORD_END.length;
  }
}
