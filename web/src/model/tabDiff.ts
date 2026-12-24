/** The lines of a tab, or its description, that a suggested fix changes, for moderators to judge. */

/** A piece of a changed line: a chord, or text, and whether the other version of the line has it too */
export interface DiffPart {
  text: string;
  isChord: boolean;
  changed: boolean;
}

export type DiffRow =
  | { kind: 'same' | 'removed' | 'added'; parts: DiffPart[] }
  /** Unchanged lines left out between changes */
  | { kind: 'gap'; lines: number };

/** Unchanged lines shown above and below a change */
const CONTEXT = 3;
/** Lines or parts compared at once, before × after. Beyond it (thousands of lines rewritten) all count as changed, so the page doesn't hang. */
const MAX_COMPARED = 4_000_000;

/** A chord, a `[tab]` wrapper, a run of spaces (which moves the chords after it), or a word */
const PART = /\{ch:[^}]*\}|\[ch\].*?\[\/ch\]|\[\/?tab\]|\s+|[^\s{[]+|./gu;
const CHORD = /^(?:\{ch:([^}]*)\}|\[ch\](.*?)\[\/ch\])$/u;

/** Which items of `before` and `after` are in both, in order: the longest common subsequence. */
function kept(before: readonly string[], after: readonly string[]): { before: boolean[]; after: boolean[] } {
  const result = { before: before.map(() => false), after: after.map(() => false) };
  let start = 0;
  while (start < before.length && start < after.length && before[start] === after[start]) {
    result.before[start] = result.after[start] = true;
    start++;
  }
  let endA = before.length;
  let endB = after.length;
  while (endA > start && endB > start && before[endA - 1] === after[endB - 1]) result.before[--endA] = result.after[--endB] = true;

  const rows = endA - start;
  const columns = endB - start;
  if (rows * columns === 0 || rows * columns > MAX_COMPARED) return result;
  // lengths[i][j]: how much of before from i and after from j is in both
  const lengths = Array.from({ length: rows + 1 }, () => new Uint32Array(columns + 1));
  for (let i = rows - 1; i >= 0; i--) {
    for (let j = columns - 1; j >= 0; j--) {
      lengths[i][j] = before[start + i] === after[start + j] ? lengths[i + 1][j + 1] + 1 : Math.max(lengths[i + 1][j], lengths[i][j + 1]);
    }
  }
  for (let i = 0, j = 0; i < rows && j < columns; ) {
    if (before[start + i] === after[start + j]) result.before[start + i++] = result.after[start + j++] = true;
    else if (lengths[i + 1][j] >= lengths[i][j + 1]) i++;
    else j++;
  }
  return result;
}

const split = (line: string): string[] => line.match(PART) ?? [];

/** Parts to show, with neighbors that look the same joined, and without the `[tab]` wrappers, which aren't seen in the tab */
function toParts(tokens: string[], unchanged: boolean[]): DiffPart[] {
  const parts: DiffPart[] = [];
  tokens.forEach((token, i) => {
    if (token === '[tab]' || token === '[/tab]') return;
    const chord = token.match(CHORD);
    const part = { text: chord ? (chord[1] ?? chord[2]) : token, isChord: !!chord, changed: !unchanged[i] };
    const last = parts[parts.length - 1];
    if (last && !last.isChord && !part.isChord && last.changed === part.changed) last.text += part.text;
    else parts.push(part);
  });
  return parts;
}

/** Two versions of a line. Highlights what differs, unless hardly anything is the same, when it's simply another line. */
function changedPair(before: string, after: string): [DiffPart[], DiffPart[]] {
  const [a, b] = [split(before), split(after)];
  const same = kept(a, b);
  const words = (tokens: string[], unchanged: boolean[]) => tokens.filter((t, i) => unchanged[i] && t.trim()).length;
  const total = Math.max(a.filter((t) => t.trim()).length, b.filter((t) => t.trim()).length);
  if (words(a, same.before) * 3 < total) return [toParts(a, a.map(() => false)), toParts(b, b.map(() => false))];
  return [toParts(a, same.before), toParts(b, same.after)];
}

const toLines = (text: string): string[] => (text.trim() ? text.replace(/\r\n?/g, '\n').trimEnd().split('\n').map((line) => line.trimEnd()) : []);

/**
 * The changes from `before` to `after`, line by line, with a few unchanged lines around each. Each changed line's old
 * version comes before its new one. Empty if nothing changed but spaces at line ends.
 */
export function diffLines(before: string, after: string): DiffRow[] {
  const [a, b] = [toLines(before), toLines(after)];
  const same = kept(a, b);
  const rows: DiffRow[] = [];
  for (let i = 0, j = 0; i < a.length || j < b.length; ) {
    if (same.before[i] && same.after[j]) {
      rows.push({ kind: 'same', parts: toParts(split(a[i]), split(a[i]).map(() => true)) });
      i++;
      j++;
      continue;
    }
    const [firstA, firstB] = [i, j];
    while (i < a.length && !same.before[i]) i++;
    while (j < b.length && !same.after[j]) j++;
    const removed = a.slice(firstA, i);
    const added = b.slice(firstB, j);
    const pairs = removed.map((line, n) => (n < added.length ? changedPair(line, added[n]) : null));
    const whole = (line: string) => toParts(split(line), split(line).map(() => false));
    removed.forEach((line, n) => rows.push({ kind: 'removed', parts: pairs[n]?.[0] ?? whole(line) }));
    added.forEach((line, n) => rows.push({ kind: 'added', parts: pairs[n]?.[1] ?? whole(line) }));
  }
  return withoutDistantLines(rows);
}

/** `rows` with the unchanged lines far from any change replaced by gaps; empty if there's no change at all. */
function withoutDistantLines(rows: DiffRow[]): DiffRow[] {
  const near = rows.map(() => false);
  rows.forEach((row, i) => {
    if (row.kind !== 'same') near.fill(true, Math.max(0, i - CONTEXT), i + CONTEXT + 1);
  });
  if (!near.includes(true)) return [];
  const shown: DiffRow[] = [];
  rows.forEach((row, i) => {
    const last = shown[shown.length - 1];
    if (near[i]) shown.push(row);
    else if (last?.kind === 'gap') last.lines++;
    else shown.push({ kind: 'gap', lines: 1 });
  });
  return shown;
}
