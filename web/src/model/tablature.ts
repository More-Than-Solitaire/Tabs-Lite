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
 * - A chord chart row (`Cm   8-10-10-8-8-8`, `Am  x02210`) is a chord name followed by one fret or `x`
 *   for each of 4 to 7 strings. Each row is a chord shape of its own: its frets move (an octave lower
 *   for large shifts when they can) and its chord is renamed with the `renameChord` passed to
 *   `transposeTablature`, so the chart keeps matching the song's chords. The space after the name
 *   changes to keep the frets where they were. A row next to a tablature line is part of that stave
 *   instead.
 */

const TAB_OPEN = '[tab]';
const TAB_CLOSE = '[/tab]';
/** A string name at the start of a line, followed by a space, bar or colon */
const STRING_NAME = /^\s*[A-Ga-g][#b]?(?=[\s|:])/;
/** The characters a line of tablature is made of, after its string name */
const TAB_BODY = /^[-0-9|:hpbrstvxX/\\~()<>[\].*=^PHBRST ]*$/;
/** A repeat count after the last bar, e.g. `| x4`, `|(4x)` */
const REPEAT = /\|\s*\(?\s*(?:[xX]\s*\d+|\d+\s*[xX])\s*\)?\s*$/;
/** A chord tag, which can sit inside a line of tablature to put the chord above a note */
const CHORD_TAG = /\{ch:[^}]*\}/g;
const FILLERS = '- ';
/**
 * A chord chart row: indent, chord name (or chord tag), the space after it, and the frets, either
 * separated (`8-10-10-8-8-8`, `x 3 2 0 1 0`) or one character each (`x32010`)
 */
const CHORD_CHART_ROW =
  /^(\s*)(\{ch:[^}]*\}|[A-G][#b]?(?:maj|min|dim|aug|sus|add|m|M|\d|[#b+()°ø])*(?:\/[A-G][#b]?)?)(\s+)((?:\d{1,2}|[xX])(?:(?:-| +)(?:\d{1,2}|[xX])){3,6}|[0-9xX]{4,7})(\s*)$/;
/** A fret in a chord chart row with separators between its frets */
const CHART_FRET = /\d{1,2}|[xX]/g;

/** A chord chart row, split up so its frets and chord name can be changed */
interface ChartRow {
  lead: string;
  indent: string;
  name: string;
  gap: string;
  frets: string;
  end: string;
  trail: string;
}

/** For more than six half steps up, go an octave lower than that instead when no fret would go below 0 */
const largeShiftDown = (semitones: number, lowestFret: number) =>
  semitones > 6 && lowestFret >= 12 - semitones ? semitones - 12 : semitones;

/** Splits a line into the `[tab]` tag before it, the rendered text, and the `[/tab]` tag and `\r` after it */
function splitTags(line: string): { lead: string; text: string; trail: string } {
  let text = line;
  let lead = '';
  let trail = '';
  if (text.endsWith('\r')) {
    text = text.slice(0, -1);
    trail = '\r';
  }
  if (text.endsWith(TAB_CLOSE)) {
    text = text.slice(0, -TAB_CLOSE.length);
    trail = TAB_CLOSE + trail;
  }
  if (text.startsWith(TAB_OPEN)) {
    text = text.slice(TAB_OPEN.length);
    lead = TAB_OPEN;
  }
  return { lead, text, trail };
}

function parseChartRow(line: string): ChartRow | null {
  const { lead, text, trail } = splitTags(line);
  const m = CHORD_CHART_ROW.exec(text);
  if (!m) return null;
  return { lead, indent: m[1], name: m[2], gap: m[3], frets: m[4], end: m[5], trail };
}

/** Moves a chord chart row's frets and renames its chord, keeping its frets where they were */
function transposeChartRow(row: ChartRow, semitones: number, renameChord: (chord: string) => string): string {
  const separated = /[- ]/.test(row.frets);
  const tokens = separated ? [...row.frets.matchAll(CHART_FRET)] : null;
  const values = tokens ? tokens.map((t) => t[0]) : [...row.frets];
  const numbers = values.filter((v) => /\d/.test(v)).map(Number);
  const shift = largeShiftDown(semitones, numbers.length ? Math.min(...numbers) : 0);
  const moved = values.map((v) => (/\d/.test(v) ? String(Number(v) + shift) : v));

  let frets: string;
  if (tokens) {
    // keep the separators between the frets
    frets = '';
    let position = 0;
    tokens.forEach((t, i) => {
      frets += row.frets.slice(position, t.index) + moved[i];
      position = t.index! + t[0].length;
    });
    frets += row.frets.slice(position);
  } else if (moved.every((v) => v.length === 1)) {
    frets = moved.join('');
  } else {
    // a fret of 10 or more can't be written one character per string
    frets = moved.join('-');
  }

  // a chord tag is renamed by the chord transposer afterwards, to the same name renameChord gives
  const tagged = row.name.startsWith('{ch:') ? row.name.slice(4, -1) : null;
  const shownBefore = tagged ?? row.name;
  const shownAfter = renameChord(shownBefore);
  const name = tagged !== null ? row.name : shownAfter;
  const gap = /^ +$/.test(row.gap) ? ' '.repeat(Math.max(1, row.gap.length + shownBefore.length - shownAfter.length)) : row.gap;
  return row.lead + row.indent + name + gap + frets + row.end + row.trail;
}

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

function parseLine(line: string): TabLine | null {
  const split = splitTags(line);
  const { lead, trail } = split;
  let text = split.text;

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

/**
 * Moves the fret numbers in every stave of tablature and every chord chart row in `content` by
 * `halfSteps`. `renameChord` gives a chord chart row's chord name after transposing; chord tags
 * (`{ch:G}`) are never renamed here.
 */
export function transposeTablature(
  content: string,
  halfSteps: number,
  renameChord: (chord: string) => string = (chord) => chord,
): string {
  const semitones = ((halfSteps % 12) + 12) % 12;
  if (semitones === 0) return content;

  const lines = content.split('\n');
  const chartRows = lines.map(parseChartRow);
  const tabLines = lines.map((line, i) => (chartRows[i] ? null : parseLine(line)));
  // a chord-shape-looking row next to tablature is one of its strings (`B 7-9-9-8-7-7` under `e|--7--|`)
  for (let i = 0; i < lines.length; i++) {
    if (chartRows[i] && (tabLines[i - 1] || tabLines[i + 1])) {
      chartRows[i] = null;
      tabLines[i] = parseLine(lines[i]);
    }
  }

  const frets = tabLines.flatMap((l) => (l ? l.frets.map((f) => fretValue(l, f)) : []));
  const shift = largeShiftDown(semitones, frets.length ? Math.min(...frets) : 0);

  const result: string[] = [];
  let i = 0;
  while (i < lines.length) {
    const chartRow = chartRows[i];
    if (chartRow) {
      result.push(transposeChartRow(chartRow, semitones, renameChord));
      i++;
      continue;
    }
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
