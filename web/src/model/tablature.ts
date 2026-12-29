/**
 * Tablature transposition. Same results as the Android `TablatureTranspose`; keep them in step.
 *
 * - A tablature line is an optional string name (`e`, `D#`) followed only by tab characters (dashes,
 *   fret numbers, bars and techniques such as `h`, `p`, `/`, `x`), with at least two dashes.
 *   Consecutive tablature lines form a stave. A repeat count after the last bar (`| x4`) isn't a fret.
 *   Chord tags inside a line (`e|--{ch:G}3--|`) are kept next to the note they were above.
 * - The whole tab moves by one shift so the melody keeps its shape: `halfSteps` up, or for more than six
 *   half steps up, an octave lower than that when no fret would go below 0.
 * - Columns stay lined up across a stave: when a fret gets wider (9 to 11), the same column gets wider on
 *   every string, and frets that get narrower (10 to 8) are padded so the column keeps its width.
 */
import { TAB_END, TAB_START } from './markup';
import { mod12 } from './noteNames';

/** A string name at the start of a line, followed by a space, bar or colon */
const STRING_NAME = /^\s*[A-Ga-g][#b]?(?=[\s|:])/;
/** The characters a line of tablature is made of, after its string name */
const TAB_BODY = /^[-0-9|:hpbrstvxX/\\~()<>[\].*=^PHBRST ]*$/;
/** A repeat count after the last bar, e.g. `| x4`, `|(4x)` */
const REPEAT = /\|\s*\(?\s*(?:[xX]\s*\d+|\d+\s*[xX])\s*\)?\s*$/;
/**
 * A chord tag, which can sit inside a line of tablature to put the chord above a note. Unlike
 * markup.ts's, it may have no name: either way it takes no room in the line as it's drawn.
 */
const CHORD_TAG = /\{ch:[^}]*\}/g;
const FILLERS = '- ';

/** A fret number's position in a line: `start` inclusive, `end` exclusive. */
interface Span {
  start: number;
  end: number;
}

/**
 * One line of a stave: `text` is the line as it's rendered, which is what has to stay lined up, and
 * `chords` are the chord tags taken out of it, with the position in `text` each one goes back in at.
 */
interface TabLine {
  lead: string;
  text: string;
  trail: string;
  frets: Span[];
  chords: { at: number; tag: string }[];
}

/**
 * Whether `line` is one string of a stave: an optional string name, then only tab characters with at
 * least two dashes. The tab editor edits these lines as a grid. Stricter than `isTablatureLine`
 * (tabMarkup.ts), which only decides what's kept aligned.
 */
export function isStaffLine(line: string): boolean {
  return parseLine(line) !== null;
}

function parseLine(line: string): TabLine | null {
  let text = line;
  let lead = '';
  let trail = '';
  if (text.endsWith('\r')) {
    text = text.slice(0, -1);
    trail = '\r';
  }
  if (text.endsWith(TAB_END)) {
    text = text.slice(0, -TAB_END.length);
    trail = TAB_END + trail;
  }
  if (text.startsWith(TAB_START)) {
    text = text.slice(TAB_START.length);
    lead = TAB_START;
  }

  // take out chord tags so they don't count as columns; they're put back where they were afterwards
  const chords: TabLine['chords'] = [];
  let plain = '';
  let copied = 0;
  for (const tag of text.matchAll(CHORD_TAG)) {
    plain += text.slice(copied, tag.index);
    chords.push({ at: plain.length, tag: tag[0] });
    copied = tag.index! + tag[0].length;
  }
  text = plain + text.slice(copied);

  const name = STRING_NAME.exec(text);
  const from = name ? name[0].length : 0;
  const repeat = REPEAT.exec(text.slice(from));
  const to = repeat ? from + repeat.index + 1 : text.length;
  const body = text.slice(from, to);
  // a string with no notes (e|-----|) is still part of its stave and has to stay lined up with it
  if (!TAB_BODY.test(body) || (body.match(/-/g)?.length ?? 0) < 2) return null;

  // a run of more than two digits isn't a single fret (it's ambiguous), so it's left alone
  const frets: Span[] = [];
  for (const m of body.matchAll(/\d+/g)) {
    if (m[0].length <= 2) frets.push({ start: from + m.index!, end: from + m.index! + m[0].length });
  }
  return { lead, text, trail, frets, chords };
}

const fretValue = (line: TabLine, fret: Span) => Number(line.text.slice(fret.start, fret.end));

/** The part of a line in a column, with its fret numbers moved by `shift`. */
function transposeSegment(line: TabLine, start: number, end: number, shift: number): string {
  let segment = '';
  let position = start;
  for (const fret of line.frets) {
    if (fret.start < start || fret.end > end) continue;
    segment += line.text.slice(position, fret.start) + String(fretValue(line, fret) + shift);
    position = fret.end;
  }
  return segment + line.text.slice(position, end);
}

/** What to pad a column with: the dash or space next to it, or a dash. */
function filler(text: string, column: Span): string {
  const after = text.charAt(column.end);
  if (after && FILLERS.includes(after)) return after;
  const before = column.start > 0 ? text.charAt(column.start - 1) : '';
  if (before && FILLERS.includes(before)) return before;
  return '-';
}

function transposeStave(stave: TabLine[], shift: number): string[] {
  // columns that hold a fret number on any string, merged where they overlap
  const columns: Span[] = [];
  for (const fret of stave.flatMap((l) => l.frets).sort((a, b) => a.start - b.start)) {
    const previous = columns[columns.length - 1];
    if (previous && fret.start < previous.end) previous.end = Math.max(previous.end, fret.end);
    else columns.push({ ...fret });
  }

  const output = stave.map(() => '');
  const position = stave.map(() => 0);
  // for each line, how far the text from a column onwards moved
  const moves: { column: number; added: number }[][] = stave.map(() => []);
  const added = stave.map(() => 0);
  for (const column of columns) {
    const segments = stave.map((line) =>
      line.text.length <= column.start
        ? null
        : transposeSegment(line, column.start, Math.min(column.end, line.text.length), shift),
    );
    const width = Math.max(column.end - column.start, ...segments.map((s) => s?.length ?? 0));

    stave.forEach((line, i) => {
      const segment = segments[i];
      if (segment === null) return;
      output[i] += line.text.slice(position[i], column.start) + segment;
      // pad the column if there's more of the line after it to keep lined up
      const padding = line.text.length > column.end ? width - segment.length : 0;
      output[i] += filler(line.text, column).repeat(padding);
      position[i] = Math.min(column.end, line.text.length);
      added[i] += segment.length + padding - (position[i] - column.start);
      moves[i].push({ column: column.end, added: added[i] });
    });
  }

  return stave.map((line, i) => {
    let text = output[i] + line.text.slice(position[i]);
    // put the chord tags back, last first so the ones before them keep their positions
    for (const { at, tag } of [...line.chords].reverse()) {
      const moved = at + (moves[i].filter((m) => m.column <= at).pop()?.added ?? 0);
      text = text.slice(0, moved) + tag + text.slice(moved);
    }
    return line.lead + text + line.trail;
  });
}

/** How many frets `transposeTablature` moves `lines` by, or null if they have no fret numbers. */
function shiftOf(lines: (TabLine | null)[], halfSteps: number): number | null {
  const semitones = mod12(halfSteps);
  const frets = lines.flatMap((l) => (l ? l.frets.map((f) => fretValue(l, f)) : []));
  if (frets.length === 0) return null;
  return semitones > 6 && Math.min(...frets) >= 12 - semitones ? semitones - 12 : semitones;
}

/** How many frets `transposeTablature` moves the tablature in `content` by; `halfSteps` itself if it has none. */
export function tablatureShift(content: string, halfSteps: number): number {
  return shiftOf(content.split('\n').map(parseLine), halfSteps) ?? halfSteps;
}

/** Moves the fret numbers in every stave of tablature in `content` by `halfSteps`. */
export function transposeTablature(content: string, halfSteps: number): string {
  if (mod12(halfSteps) === 0) return content;

  const lines = content.split('\n');
  const tabLines = lines.map(parseLine);
  const shift = shiftOf(tabLines, halfSteps);
  if (shift === null) return content;

  const result: string[] = [];
  let i = 0;
  while (i < lines.length) {
    if (!tabLines[i]) {
      result.push(lines[i]);
      i++;
      continue;
    }
    const stave: TabLine[] = [];
    while (i < lines.length && tabLines[i]) stave.push(tabLines[i++]!);
    result.push(...transposeStave(stave, shift));
  }
  return result.join('\n');
}
