/**
 * Converts between stored tab markup and a `TabDocument`. Port of the app's `TabMarkup.kt`.
 *
 * Markup format (as read by `parseTabContent`):
 * - `{ch:NAME}` marks a chord. Inside a `[tab]...[/tab]` block it is drawn above the character
 *   that follows it; outside one it is drawn inline.
 * - Text between blocks is trimmed before rendering, as is the text inside each `[tab]` block (one
 *   of several lines keeps the spaces its first line starts with). A
 *   blank line between two blocks is shown as a gap, which the editor keeps as an empty line.
 *
 * `serializeMarkup` of a parsed document renders the same as the original content (line endings
 * are normalized to `\n`).
 */
import { BLANK_LINE, CHORD_START, chordTag, nextChord, TAB_BLOCK, TAB_END, TAB_START, trimTabBlock } from './markup';
import { chordLine, emptyDocument, isBlankLine, rawLine, type EditorBlock, type EditorLine, type PlacedChord, type TabDocument } from './tabDocument';

/** Lines that look like guitar tablature, e.g. `e|-----0---|` or `|--3--5--|`. */
const TABLATURE = /\|.*-{2,}|-{2,}.*\|/;

export function parseMarkup(content: string): TabDocument {
  const normalized = content.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
  const blocks: EditorBlock[] = [];

  // A blank line between two blocks starts a new paragraph (a verse, in songs without [Verse]
  // headings); it's kept as an empty line at the start of the next block.
  let blankLineBefore = false;
  const addSegment = (segment: string, inTab: boolean) => {
    const trimmed = inTab ? trimTabBlock(segment) : segment.trim();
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
 * Converts a document to markup (the app's `TabMarkup.serialize`). Inside `[tab]` each lyric line gets
 * its own wrapper, while consecutive raw lines (tablature) share one: the tab view shows a multi-line
 * `[tab]` block in a monospace font to keep it aligned, which lyrics don't need. Blank lines between
 * blocks become one blank line between them, which the tab view shows as a gap (`ContentBlock.spaceBefore`).
 */
export function serializeMarkup(document: TabDocument): string {
  const pieces: string[] = [];
  let blankLineBefore = false;
  const emit = (piece: string, blankBefore: boolean) => {
    // no gap before the first piece: the tab view doesn't show one there
    if ((blankLineBefore || blankBefore) && pieces.length > 0) pieces.push('');
    pieces.push(piece);
    blankLineBefore = false;
  };

  for (const block of document.blocks) {
    if (block.inTab) {
      const { groups, blankAfter } = groupTabLines(block.lines);
      for (const group of groups) {
        const lines = group.lines.map((line) => serializeLine(line)).join('\n');
        // a line on its own is shown without its indent, as there's nothing to line it up with
        emit(TAB_START + (group.lines.length === 1 ? lines.trimStart() : lines) + TAB_END, group.blankBefore);
      }
      blankLineBefore ||= blankAfter;
    } else {
      // the tab view trims the text between blocks, so blank lines at either end only matter as a gap
      const first = block.lines.findIndex((line) => !isBlankLine(line));
      if (first === -1) {
        blankLineBefore = true;
        continue;
      }
      let last = block.lines.length - 1;
      while (isBlankLine(block.lines[last])) last--;
      emit(block.lines.slice(first, last + 1).map((line) => serializeLine(line)).join('\n'), first > 0);
      blankLineBefore = last < block.lines.length - 1;
    }
  }
  return pieces.join('\n');
}

/** Lines that get one `[tab]` wrapper, and whether a blank line comes before them */
interface TabLineGroup {
  blankBefore: boolean;
  lines: EditorLine[];
}

const isChordsOnly = (line: EditorLine) => line.kind === 'chord' && !/\S/.test(line.text) && line.chords.length > 0;

/**
 * Splits the lines of a `[tab]` block into the groups that get their own wrapper:
 * - each lyric line on its own
 * - a line of only chords together with the lyric line right below it, since chords positioned with
 *   spaces only line up with the lyrics in a monospace font
 * - each run of raw lines together, including blank lines between them (the gap between two staves)
 *
 * Other blank lines become a gap before the next group; `blankAfter` says whether blank lines are left
 * over after the last group.
 */
function groupTabLines(lines: EditorLine[]): { groups: TabLineGroup[]; blankAfter: boolean } {
  const groups: TabLineGroup[] = [];
  let rawRun: TabLineGroup | null = null;
  let chordsOnlyGroup: TabLineGroup | null = null;
  let blankLineBefore = false;

  const newGroup = (line: EditorLine): TabLineGroup => {
    const group = { blankBefore: blankLineBefore, lines: [line] };
    groups.push(group);
    blankLineBefore = false;
    return group;
  };

  lines.forEach((line, index) => {
    const pendingChordsOnly: TabLineGroup | null = chordsOnlyGroup;
    chordsOnlyGroup = null;
    if (isBlankLine(line)) {
      const nextLine = lines.slice(index + 1).find((l) => !isBlankLine(l));
      if (rawRun && nextLine?.kind === 'raw') {
        rawRun.lines.push(line);
      } else {
        rawRun = null;
        blankLineBefore = true;
      }
    } else if (line.kind === 'raw') {
      if (rawRun) rawRun.lines.push(line);
      else rawRun = newGroup(line);
    } else if (pendingChordsOnly && !isChordsOnly(line)) {
      rawRun = null;
      pendingChordsOnly.lines.push(line);
    } else {
      rawRun = null;
      const group = newGroup(line);
      if (isChordsOnly(line)) chordsOnlyGroup = group;
    }
  });
  return { groups, blankAfter: blankLineBefore };
}

/**
 * Whether `line` looks like guitar tablature. Such lines are kept as they are and written in a `[tab]`
 * block with the lines around them, which the tab view shows in a monospace font so they stay aligned.
 * Looser than what the staff editor can edit (`isStaffLine`, tablature.ts): a line with words after
 * its staff (`|--3--| play twice`) is still kept aligned.
 */
export function isTablatureLine(line: string): boolean {
  return TABLATURE.test(line);
}

export function parseLine(line: string): EditorLine {
  if (isTablatureLine(line)) return rawLine(line);

  let text = '';
  const chords: PlacedChord[] = [];
  let index = 0;
  for (let tag = nextChord(line, index); tag; tag = nextChord(line, index)) {
    text += line.substring(index, tag.start);
    chords.push({ offset: text.length, name: tag.chord });
    index = tag.end;
  }
  // a tag that never closes can't be placed, so the line stays as it was typed
  if (line.includes(CHORD_START, index)) return rawLine(line);

  return chordLine(text + line.substring(index), chords);
}

export function serializeLine(line: EditorLine): string {
  if (line.kind === 'raw') return line.text;
  const maxOffset = line.chords.reduce((max, c) => Math.max(max, c.offset), 0);
  let result = line.text.padEnd(maxOffset);
  // insert from the right so earlier offsets stay valid; reversed so same-offset chords keep their order
  const sorted = [...line.chords].sort((a, b) => a.offset - b.offset).reverse();
  for (const chord of sorted) {
    result = result.substring(0, chord.offset) + chordTag(chord.name) + result.substring(chord.offset);
  }
  return result;
}

/**
 * Replaces the selection in raw markup with a `{ch:NAME}` tag and returns the new text and the
 * cursor position after the tag (`CreateTabViewModel.insertChord`). An empty chord is a no-op.
 */
export function insertChordTag(text: string, selectionStart: number, selectionEnd: number, chord: string): { text: string; cursor: number } {
  if (!chord) return { text, cursor: selectionEnd };
  const tag = chordTag(chord);
  return { text: text.substring(0, selectionStart) + tag + text.substring(selectionEnd), cursor: selectionStart + tag.length };
}
